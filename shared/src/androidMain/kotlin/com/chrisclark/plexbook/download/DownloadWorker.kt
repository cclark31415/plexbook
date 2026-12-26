package com.chrisclark.plexbook.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.domain.util.PlexTrackDeduplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
        private const val WAKELOCK_TIMEOUT_MS = 30L * 60L * 1000L

        /**
         * Shared OkHttpClient across all concurrent download workers and track transfers.
         * Raises maxRequestsPerHost above OkHttp's default of 5 so up to 6+ simultaneous
         * downloads from the same Plex server run at full concurrency.
         */
        private val sharedHttpClient: OkHttpClient by lazy {
            val dispatcher = Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 12
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .followRedirects(true)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }
    }

    private val libraryRepository: LibraryRepository by inject()
    private val bookDao: BookDao by inject()
    private val trackDao: TrackDao by inject()
    private val preferencesRepository: PreferencesRepository by inject()
    private val downloadCoordinator: DownloadCoordinator by inject()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val key = inputData.getString(KEY_TRACK_ID)?.takeIf { it.isNotBlank() }
            ?: inputData.getString(KEY_BOOK_ID)
            ?: "download"
        ensureNotificationChannel()
        return createForegroundInfo(
            key = key,
            title = "Downloading audio",
            subtitle = "Preparing offline download...",
            percent = 0
        )
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val bookId = inputData.getString(KEY_BOOK_ID) ?: return@withContext Result.failure(
            workDataOf(KEY_ERROR to "Missing bookId")
        )
        val requestedTrackId = inputData.getString(KEY_TRACK_ID)?.takeIf { it.isNotBlank() }

        // Ensure coordinator has the latest persisted settings even on cold background wake
        val prefs = preferencesRepository.preferences.first()
        downloadCoordinator.updateSettings(
            maxSimultaneousDownloads = prefs.maxSimultaneousDownloads,
            backgroundDownloadsEnabled = prefs.backgroundDownloadsEnabled
        )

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
        val allowBackground = prefs.backgroundDownloadsEnabled
        if (allowBackground) {
            runCatching {
                setForeground(
                    createForegroundInfo(notificationKey, notificationLabel, notificationSubject, 0)
                )
            }
        }

        val wakeLock = if (allowBackground) acquireDownloadWakeLock() else null

        // Index all currently downloaded Plex tracks by their canonical album-track key so the exact
        // same song from the same album across albums & playlists links to a single shared file.
        val existingByCanonicalKey = ConcurrentHashMap<String, File>()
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

        val totalTracks = targetTracks.size
        val trackFractions = FloatArray(totalTracks)
        val completedTracks = AtomicInteger(0)
        val lastReportedPercent = AtomicInteger(-1)
        val progressLock = Any()

        fun publishProgress(trackIdx: Int, fraction: Float, markCompleted: Boolean = false) {
            val overallFrac: Float
            val completedCount: Int
            synchronized(progressLock) {
                trackFractions[trackIdx] = fraction.coerceIn(0f, 1f)
                if (markCompleted) {
                    completedTracks.incrementAndGet()
                }
                completedCount = completedTracks.get()
                overallFrac = (trackFractions.sum() / totalTracks.toFloat()).coerceIn(0f, 1f)
            }
            val pct = (overallFrac * 100).toInt()
            if (markCompleted || pct != lastReportedPercent.get()) {
                lastReportedPercent.set(pct)
                setProgressAsync(
                    workDataOf(
                        KEY_BOOK_ID to bookId,
                        KEY_TRACK_ID to (requestedTrackId ?: ""),
                        KEY_PROGRESS to overallFrac,
                        KEY_COMPLETED_TRACKS to completedCount,
                        KEY_TOTAL_TRACKS to totalTracks
                    )
                )
                if (downloadCoordinator.isBackgroundDownloadsEnabled) {
                    val titleText = if (totalTracks > 1) {
                        "$notificationLabel ($completedCount/$totalTracks)"
                    } else {
                        notificationLabel
                    }
                    runCatching {
                        setForegroundAsync(
                            createForegroundInfo(notificationKey, titleText, notificationSubject, pct)
                        )
                    }
                }
            }
        }

        var pausedForBackground = false
        try {
            // 1. Pre-cache cover art locally for offline display if not already present
            var cachedCoverPath = book.cachedThumbPath
            val coverFile = File(bookDir, "cover.jpg")
            if (!book.thumbUrl.isNullOrBlank() && (cachedCoverPath.isNullOrBlank() || !File(cachedCoverPath).exists())) {
                downloadCoordinator.withFileLock("cover:${coverFile.absolutePath}") {
                    if (!coverFile.isFile || coverFile.length() <= 0L) {
                        if (downloadFile(book.thumbUrl, coverFile, onProgress = null)) {
                            cachedCoverPath = coverFile.absolutePath
                        }
                    } else {
                        cachedCoverPath = coverFile.absolutePath
                    }
                }
            }

            // 2. Download target tracks concurrently up to the user's configured simultaneous limit
            coroutineScope {
                targetTracks.mapIndexed { idx, track ->
                    async(Dispatchers.IO) {
                        if (isStopped) {
                            throw CancellationException("Cancelled")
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
                        val lockKey = canonicalKey ?: destFile.absolutePath

                        fun findAlreadyDownloadedFile(): File? {
                            return track.localUri?.takeIf { it.isNotBlank() }?.let { File(it) }
                                ?.takeIf { it.isFile && it.length() > 0L }
                                ?: canonicalKey?.let { existingByCanonicalKey[it] }
                                    ?.takeIf { it.isFile && it.length() > 0L }
                                ?: destFile.takeIf { it.isFile && it.length() > 0L }
                                ?: canonicalKey?.let { key ->
                                    sharedTracksDir.listFiles()?.firstOrNull { file ->
                                        file.isFile && file.length() > 0L &&
                                            !file.name.endsWith(".part") &&
                                            file.name.startsWith("$key.")
                                    }
                                }
                                ?: legacyBookFile.takeIf { it.isFile && it.length() > 0L }
                        }

                        // Fast path: already downloaded — reuse immediately without taking a network slot
                        val fastExisting = findAlreadyDownloadedFile()
                        if (fastExisting != null) {
                            if (track.localUri != fastExisting.absolutePath) {
                                trackDao.updateLocalUri(track.id, fastExisting.absolutePath)
                            }
                            if (canonicalKey != null) {
                                existingByCanonicalKey.putIfAbsent(canonicalKey, fastExisting)
                            }
                            publishProgress(idx, 1f, markCompleted = true)
                            return@async
                        }

                        val streamUrl = track.streamUrl ?: run {
                            publishProgress(idx, 1f, markCompleted = true)
                            return@async
                        }

                        // Coordinate per-file deduplication across simultaneous playlists/albums
                        // AND enforce the user's global simultaneous download limit.
                        downloadCoordinator.withFileLock(lockKey) {
                            // Double-check after acquiring file lock in case another concurrent playlist just finished it
                            val lockedExisting = findAlreadyDownloadedFile()
                            if (lockedExisting != null) {
                                if (track.localUri != lockedExisting.absolutePath) {
                                    trackDao.updateLocalUri(track.id, lockedExisting.absolutePath)
                                }
                                if (canonicalKey != null) {
                                    existingByCanonicalKey.putIfAbsent(canonicalKey, lockedExisting)
                                }
                                publishProgress(idx, 1f, markCompleted = true)
                                return@withFileLock
                            }

                            downloadCoordinator.withDownloadSlot {
                                if (isStopped) {
                                    throw CancellationException("Cancelled")
                                }
                                val success = downloadFile(streamUrl, destFile) { fileFrac ->
                                    publishProgress(idx, fileFrac)
                                }
                                if (!success) {
                                    if (!downloadCoordinator.canExecuteNow) {
                                        pausedForBackground = true
                                        throw CancellationException("Paused while in background")
                                    }
                                    throw IllegalStateException("Failed downloading track ${track.trackIndex + 1}")
                                }
                                trackDao.updateLocalUri(track.id, destFile.absolutePath)
                                if (canonicalKey != null) {
                                    existingByCanonicalKey[canonicalKey] = destFile
                                }
                                publishProgress(idx, 1f, markCompleted = true)
                            }
                        }
                    }
                }.awaitAll()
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
            // Preserve any tracks that already finished downloading cleanly so resuming
            // skips them instead of starting over from zero; incomplete .part files are
            // already deleted inside downloadFile().
            val remainingLocalTracks = runCatching {
                trackDao.getTracksForBook(bookId).count { !it.localUri.isNullOrBlank() }
            }.getOrDefault(0)
            if (remainingLocalTracks > 0) {
                runCatching {
                    bookDao.updateDownloadState(
                        bookId = bookId,
                        isDownloaded = true,
                        folderPath = bookDir.absolutePath,
                        cachedThumbPath = book.cachedThumbPath
                            ?: File(bookDir, "cover.jpg").takeIf { it.isFile }?.absolutePath
                    )
                }
            } else {
                runCatching { File(bookDir, "cover.jpg").delete() }
                if (bookDir.listFiles().isNullOrEmpty()) {
                    runCatching { bookDir.delete() }
                }
                runCatching {
                    bookDao.updateDownloadState(bookId, false, null, null)
                }
            }

            if (pausedForBackground || (!downloadCoordinator.canExecuteNow && isStopped)) {
                Result.retry()
            } else {
                Result.failure(
                    workDataOf(
                        KEY_BOOK_ID to bookId,
                        KEY_TRACK_ID to (requestedTrackId ?: ""),
                        KEY_ERROR to (t.localizedMessage ?: "Download failed")
                    )
                )
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) {
                    wakeLock.release()
                }
            }
        }
    }

    private fun downloadFile(
        url: String,
        destFile: File,
        onProgress: ((Float) -> Unit)?
    ): Boolean {
        val request = Request.Builder().url(url).build()
        val tempFile = File(destFile.parentFile, "${destFile.name}.${UUID.randomUUID()}.part")
        return try {
            sharedHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                val contentLength = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var bytesCopied = 0L
                        while (true) {
                            if (isStopped || !downloadCoordinator.canExecuteNow) {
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
                tempFile.renameTo(destFile)
            }
        } finally {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }

    private fun acquireDownloadWakeLock(): PowerManager.WakeLock? {
        return runCatching {
            val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PlexBook:BackgroundDownload").apply {
                setReferenceCounted(false)
                acquire(WAKELOCK_TIMEOUT_MS)
            }
        }.getOrNull()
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
