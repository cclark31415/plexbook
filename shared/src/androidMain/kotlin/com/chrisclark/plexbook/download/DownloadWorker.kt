package com.chrisclark.plexbook.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.util.PlexTrackDeduplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.FileOutputStream

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params), KoinComponent {

    companion object {
        const val KEY_BOOK_ID = "book_id"
        const val KEY_TRACK_ID = "track_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_COMPLETED_TRACKS = "completed_tracks"
        const val KEY_TOTAL_TRACKS = "total_tracks"
        const val KEY_ERROR = "error"
        const val WORK_TAG = "plexbook_downloads"
        private const val CHANNEL_ID = "plexbook_downloads_channel"
    }

    private val libraryRepository: LibraryRepository by inject()
    private val bookDao: BookDao by inject()
    private val trackDao: TrackDao by inject()

    private val okHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val bookId = inputData.getString(KEY_BOOK_ID) ?: return@withContext Result.failure(
            workDataOf(KEY_ERROR to "Missing bookId")
        )
        val requestedTrackId = inputData.getString(KEY_TRACK_ID)?.takeIf { it.isNotBlank() }

        val details = libraryRepository.loadBookDetails(bookId)
            ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "Item not found"))
        val book = details.book
        val allTracks = details.tracks
        val targetTracks = if (requestedTrackId != null) {
            allTracks.filter { it.id == requestedTrackId }
        } else {
            allTracks
        }
        if (targetTracks.isEmpty()) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to "No tracks available to download"))
        }

        val downloadsRoot = File(applicationContext.filesDir, "downloads").apply { mkdirs() }
        val sharedTracksDir = File(downloadsRoot, "shared_tracks").apply { mkdirs() }
        val safeFolderName = bookId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val bookDir = File(downloadsRoot, safeFolderName).apply { mkdirs() }

        val notificationLabel = when {
            requestedTrackId != null -> "Downloading song"
            book.isPlaylistItem -> "Downloading playlist"
            book.isMusicLibraryItem -> "Downloading album"
            else -> "Downloading audiobook"
        }
        val notificationSubject = if (requestedTrackId != null) {
            targetTracks.first().title
        } else {
            book.title
        }
        val notificationKey = requestedTrackId ?: bookId

        ensureNotificationChannel()
        runCatching {
            setForeground(createForegroundInfo(notificationKey, notificationLabel, notificationSubject, 0))
        }

        // Index all currently downloaded Plex tracks by their canonical album-track key so the exact
        // same song from the same album across albums & playlists links to a single shared file.
        val existingByCanonicalKey = mutableMapOf<String, File>()
        for (existingTrack in trackDao.getAllDownloadedTracks()) {
            val localPath = existingTrack.localUri?.takeIf { it.isNotBlank() } ?: continue
            val file = File(localPath)
            if (!file.isFile || file.length() <= 0L) continue
            val key = PlexTrackDeduplication.canonicalKey(
                bookId = existingTrack.bookId,
                trackId = existingTrack.id,
                streamUrl = existingTrack.streamUrl
            ) ?: continue
            existingByCanonicalKey.putIfAbsent(key, file)
        }

        val newlyWrittenTrackFiles = mutableListOf<Pair<String, File>>()
        try {
            // 1. Pre-cache cover art locally for offline display if not already present
            var cachedCoverPath = book.cachedThumbPath
            val coverFile = File(bookDir, "cover.jpg")
            if (!book.thumbUrl.isNullOrBlank() && (cachedCoverPath.isNullOrBlank() || !File(cachedCoverPath).exists())) {
                if (downloadFile(book.thumbUrl, coverFile, onProgress = null)) {
                    cachedCoverPath = coverFile.absolutePath
                }
            }

            // 2. Download target tracks sequentially with granular progress updates
            val totalTracks = targetTracks.size
            targetTracks.forEachIndexed { idx, track ->
                if (isStopped) {
                    throw IllegalStateException("Cancelled")
                }

                val ext = track.container?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4b"
                val canonicalKey = PlexTrackDeduplication.canonicalKey(
                    bookId = bookId,
                    trackId = track.id,
                    streamUrl = track.streamUrl
                )
                val legacyBookFile = File(bookDir, "track_${track.trackIndex.toString().padStart(3, '0')}.$ext")
                val destFile = if (canonicalKey != null) {
                    File(sharedTracksDir, "$canonicalKey.$ext")
                } else {
                    legacyBookFile
                }

                // Skip and reuse existing file if already downloaded for this track OR for the
                // exact same album track on another playlist/album.
                val existingLocal: File? =
                    track.localUri?.takeIf { it.isNotBlank() }?.let { File(it) }
                        ?.takeIf { it.isFile && it.length() > 0L }
                        ?: canonicalKey?.let { existingByCanonicalKey[it] }
                            ?.takeIf { it.isFile && it.length() > 0L }
                        ?: destFile.takeIf { it.isFile && it.length() > 0L }
                        ?: canonicalKey?.let { key ->
                            sharedTracksDir.listFiles()?.firstOrNull { file ->
                                file.isFile && file.length() > 0L && file.name.startsWith("$key.")
                            }
                        }
                        ?: legacyBookFile.takeIf { it.isFile && it.length() > 0L }

                if (existingLocal != null) {
                    if (track.localUri != existingLocal.absolutePath) {
                        trackDao.updateLocalUri(track.id, existingLocal.absolutePath)
                    }
                    if (canonicalKey != null) {
                        existingByCanonicalKey.putIfAbsent(canonicalKey, existingLocal)
                    }
                    val overallFrac = ((idx + 1) / totalTracks.toFloat()).coerceIn(0f, 1f)
                    setProgressAsync(
                        workDataOf(
                            KEY_BOOK_ID to bookId,
                            KEY_TRACK_ID to (requestedTrackId ?: ""),
                            KEY_PROGRESS to overallFrac,
                            KEY_COMPLETED_TRACKS to (idx + 1),
                            KEY_TOTAL_TRACKS to totalTracks
                        )
                    )
                    return@forEachIndexed
                }

                val streamUrl = track.streamUrl ?: return@forEachIndexed

                var lastPercent = -1
                val success = downloadFile(streamUrl, destFile) { fileFrac ->
                    val overallFrac = ((idx + fileFrac) / totalTracks.toFloat()).coerceIn(0f, 1f)
                    val pct = (overallFrac * 100).toInt()
                    if (pct != lastPercent) {
                        lastPercent = pct
                        setProgressAsync(
                            workDataOf(
                                KEY_BOOK_ID to bookId,
                                KEY_TRACK_ID to (requestedTrackId ?: ""),
                                KEY_PROGRESS to overallFrac,
                                KEY_COMPLETED_TRACKS to idx,
                                KEY_TOTAL_TRACKS to totalTracks
                            )
                        )
                        runCatching {
                            setForegroundAsync(
                                createForegroundInfo(notificationKey, notificationLabel, notificationSubject, pct)
                            )
                        }
                    }
                }

                if (!success) {
                    throw IllegalStateException("Failed downloading track ${track.trackIndex + 1}")
                }
                newlyWrittenTrackFiles.add(track.id to destFile)
                trackDao.updateLocalUri(track.id, destFile.absolutePath)
                if (canonicalKey != null) {
                    existingByCanonicalKey[canonicalKey] = destFile
                }
            }

            bookDao.updateDownloadState(
                bookId = bookId,
                isDownloaded = true,
                folderPath = bookDir.absolutePath,
                cachedThumbPath = cachedCoverPath
            )

            setProgress(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_TRACK_ID to (requestedTrackId ?: ""),
                    KEY_PROGRESS to 1f,
                    KEY_COMPLETED_TRACKS to totalTracks,
                    KEY_TOTAL_TRACKS to totalTracks
                )
            )
            Result.success(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_TRACK_ID to (requestedTrackId ?: "")
                )
            )
        } catch (t: Throwable) {
            // Only remove files written during this failed/cancelled attempt if no other track references them
            for (entry in newlyWrittenTrackFiles) {
                runCatching { trackDao.updateLocalUri(entry.first, null) }
                val remainingRefs = runCatching {
                    trackDao.countTracksUsingLocalUri(entry.second.absolutePath)
                }.getOrDefault(0)
                if (remainingRefs == 0) {
                    runCatching { entry.second.delete() }
                }
            }
            val remainingLocalTracks = runCatching {
                trackDao.getTracksForBook(bookId).count { !it.localUri.isNullOrBlank() }
            }.getOrDefault(0)
            if (remainingLocalTracks == 0) {
                runCatching { File(bookDir, "cover.jpg").delete() }
                if (bookDir.listFiles().isNullOrEmpty()) {
                    runCatching { bookDir.delete() }
                }
                runCatching {
                    bookDao.updateDownloadState(bookId, false, null, null)
                }
            }
            Result.failure(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_TRACK_ID to (requestedTrackId ?: ""),
                    KEY_ERROR to (t.localizedMessage ?: "Download failed")
                )
            )
        }
    }

    private fun downloadFile(
        url: String,
        destFile: File,
        onProgress: ((Float) -> Unit)?
    ): Boolean {
        val request = Request.Builder().url(url).build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return false
            val body = response.body ?: return false
            val contentLength = body.contentLength()
            val tempFile = File(destFile.parentFile, "${destFile.name}.part")
            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var bytesCopied = 0L
                    while (true) {
                        if (isStopped) {
                            runCatching { tempFile.delete() }
                            return false
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        bytesCopied += read
                        if (contentLength > 0L && onProgress != null) {
                            onProgress((bytesCopied.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (destFile.exists()) destFile.delete()
            return tempFile.renameTo(destFile)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Offline Downloads",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun createForegroundInfo(
        key: String,
        title: String,
        subtitle: String,
        percent: Int
    ): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), percent == 0)
            .build()

        val notificationId = 4000 + (key.hashCode() and 0x0FFF)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }
}
