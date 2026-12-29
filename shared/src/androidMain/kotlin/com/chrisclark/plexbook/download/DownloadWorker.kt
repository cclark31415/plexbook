package com.chrisclark.plexbook.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.PodcastFeedDao
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PodcastAuthHeader
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.domain.util.PlexTrackDeduplication
import com.chrisclark.plexbook.platform.currentEpochMillis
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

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
        const val SUMMARY_NOTIFICATION_ID = 4001
        private const val CHANNEL_ID = "plexbook_downloads_channel"
        private const val PROGRESS_THROTTLE_MS = 500L
        private const val NOTIFICATION_THROTTLE_MS = 1_200L

        private val channelCreated = AtomicBoolean(false)
        private val activeWorkerCount = AtomicInteger(0)
        private val lastNotificationUpdateMs = AtomicLong(0L)

        /**
         * Shared OkHttpClient across all concurrent download workers and track transfers.
         */
        private val sharedHttpClient: OkHttpClient by lazy {
            val dispatcher = Dispatcher().apply {
                maxRequests = 16
                maxRequestsPerHost = 6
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
    private val podcastRepository: PodcastRepository by inject()
    private val bookDao: BookDao by inject()
    private val trackDao: TrackDao by inject()
    private val podcastFeedDao: PodcastFeedDao by inject()
    private val preferencesRepository: PreferencesRepository by inject()
    private val downloadCoordinator: DownloadCoordinator by inject()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val bookId = inputData.getString(KEY_BOOK_ID) ?: return@withContext Result.failure(
            workDataOf(KEY_ERROR to "Missing bookId")
        )
        val requestedTrackId = inputData.getString(KEY_TRACK_ID)?.takeIf { it.isNotBlank() }

        // Ensure coordinator has the latest persisted settings even on cold background wake
        val prefs = preferencesRepository.preferences.first()
        if (prefs.downloadOnWifiOnly && isActiveNetworkMetered()) {
            return@withContext Result.retry()
        }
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

        val podcastAuthHeader = if (book.isPodcastItem) {
            val feed = podcastFeedDao.getFeedByBookId(bookId)
            PodcastAuthHeader.buildBasicHeader(feed?.username, feed?.password)
        } else {
            null
        }

        val notificationLabel = when {
            book.isPodcastItem -> "Downloading podcast"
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

        ensureNotificationChannel()
        activeWorkerCount.incrementAndGet()

        // Index downloaded Plex tracks for cross-album/playlist deduplication (skipped for podcasts)
        val existingByCanonicalKey = ConcurrentHashMap<String, File>()
        if (!book.isPodcastItem) {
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
        }

        val totalTracks = targetTracks.size
        val trackFractions = FloatArray(totalTracks)
        val completedTracks = AtomicInteger(0)
        val lastReportedPercent = AtomicInteger(-1)
        val lastProgressPublishMs = AtomicLong(0L)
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
            val now = SystemClock.elapsedRealtime()
            val shouldPublishWorkProgress = markCompleted ||
                (pct != lastReportedPercent.get() && (now - lastProgressPublishMs.get() >= PROGRESS_THROTTLE_MS))
            if (shouldPublishWorkProgress) {
                lastReportedPercent.set(pct)
                lastProgressPublishMs.set(now)
                setProgressAsync(
                    workDataOf(
                        KEY_BOOK_ID to bookId,
                        KEY_TRACK_ID to (requestedTrackId ?: ""),
                        KEY_PROGRESS to overallFrac,
                        KEY_COMPLETED_TRACKS to completedCount,
                        KEY_TOTAL_TRACKS to totalTracks
                    )
                )
            }

            // Lightweight, heavily throttled summary notification via NotificationManager (never touches SystemForegroundService)
            if (downloadCoordinator.isBackgroundDownloadsEnabled) {
                val lastNotif = lastNotificationUpdateMs.get()
                if (now - lastNotif >= NOTIFICATION_THROTTLE_MS &&
                    lastNotificationUpdateMs.compareAndSet(lastNotif, now)
                ) {
                    val active = activeWorkerCount.get().coerceAtLeast(1)
                    val titleText = when {
                        active > 1 -> "Downloading $active items"
                        totalTracks > 1 -> "$notificationLabel ($completedCount/$totalTracks)"
                        else -> notificationLabel
                    }
                    postSummaryNotification(titleText, notificationSubject, if (active > 1) -1 else pct)
                }
            }
        }

        var pausedForBackground = false
        val downloadedAnyNewFile = AtomicBoolean(false)
        try {
            // 1. Pre-cache cover art locally for offline display if not already present
            var cachedCoverPath = book.cachedThumbPath
            val coverFile = File(bookDir, "cover.jpg")
            if (!book.thumbUrl.isNullOrBlank() && (cachedCoverPath.isNullOrBlank() || !File(cachedCoverPath).exists())) {
                downloadCoordinator.withFileLock("cover:${coverFile.absolutePath}") {
                    if (!coverFile.isFile || coverFile.length() <= 0L) {
                        if (downloadFile(book.thumbUrl, coverFile, authHeader = podcastAuthHeader, onProgress = null)) {
                            cachedCoverPath = coverFile.absolutePath
                        }
                    } else {
                        cachedCoverPath = coverFile.absolutePath
                    }
                }
            }

            // 2. Download target tracks concurrently up to the global simultaneous limit (max 3)
            coroutineScope {
                targetTracks.mapIndexed { idx, track ->
                    async(Dispatchers.IO) {
                        if (isStopped) {
                            throw CancellationException("Cancelled")
                        }

                        val ext = track.container?.lowercase()?.takeIf { it.isNotBlank() }
                            ?: if (book.isPodcastItem) "mp3" else "m4b"
                        val canonicalKey = if (book.isPodcastItem) {
                            null
                        } else {
                            PlexTrackDeduplication.canonicalKey(
                                bookId = bookId,
                                trackId = track.id,
                                streamUrl = track.streamUrl
                            )
                        }
                        val legacyBookFile = if (book.isPodcastItem) {
                            val safeTrackId = track.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                            File(bookDir, "ep_$safeTrackId.$ext")
                        } else {
                            File(bookDir, "track_${track.trackIndex.toString().padStart(3, '0')}.$ext")
                        }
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

                        suspend fun ensurePodcastQueued(isNewDownload: Boolean) {
                            if (!book.isPodcastItem) return
                            var effectiveArchived = track.isArchived
                            var effectiveFinished = track.isFinished
                            if (requestedTrackId != null) {
                                if (effectiveArchived) {
                                    trackDao.updateEpisodeArchived(track.id, false)
                                    effectiveArchived = false
                                }
                                if (effectiveFinished) {
                                    trackDao.updateEpisodeFinished(track.id, false)
                                    effectiveFinished = false
                                }
                            }
                            if (!effectiveArchived && !effectiveFinished) {
                                val completedAt = currentEpochMillis()
                                podcastRepository.addEpisodeToNowPlaying(bookId, track.id, completedAt)
                                if (isNewDownload) {
                                    podcastFeedDao.updateLastDownloadedAt(bookId, completedAt)
                                }
                            }
                            runCatching {
                                podcastRepository.resolveAndCacheEpisodeChapters(bookId, track.id)
                            }
                        }

                        // Fast path: already downloaded — reuse immediately without taking a network slot
                        val fastExisting = findAlreadyDownloadedFile()
                        if (fastExisting != null) {
                            if (track.localUri != fastExisting.absolutePath) {
                                trackDao.updateLocalUri(track.id, fastExisting.absolutePath)
                            }
                            ensurePodcastQueued(isNewDownload = false)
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
                        // AND enforce the user's global simultaneous download limit (max 3).
                        downloadCoordinator.withFileLock(lockKey) {
                            val lockedExisting = findAlreadyDownloadedFile()
                            if (lockedExisting != null) {
                                if (track.localUri != lockedExisting.absolutePath) {
                                    trackDao.updateLocalUri(track.id, lockedExisting.absolutePath)
                                }
                                ensurePodcastQueued(isNewDownload = false)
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
                                val success = downloadFile(
                                    url = streamUrl,
                                    destFile = destFile,
                                    authHeader = podcastAuthHeader
                                ) { fileFrac ->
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
                                downloadedAnyNewFile.set(true)
                                ensurePodcastQueued(isNewDownload = true)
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
            if (book.isPodcastItem && downloadedAnyNewFile.get()) {
                podcastFeedDao.updateLastDownloadedAt(bookId, currentEpochMillis())
            }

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
            if (activeWorkerCount.decrementAndGet() <= 0) {
                activeWorkerCount.set(0)
                cancelSummaryNotification()
            }
        }
    }

    private fun downloadFile(
        url: String,
        destFile: File,
        authHeader: String? = null,
        onProgress: ((Float) -> Unit)?
    ): Boolean {
        val requestBuilder = Request.Builder().url(url)
        if (!authHeader.isNullOrBlank()) {
            requestBuilder.header("Authorization", authHeader)
        }
        val request = requestBuilder.build()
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

    private fun isActiveNetworkMetered(): Boolean {
        val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return cm.isActiveNetworkMetered
    }

    private fun ensureNotificationChannel() {
        if (channelCreated.compareAndSet(false, true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Offline Downloads",
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun postSummaryNotification(title: String, subtitle: String, percent: Int) {
        runCatching {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(100, percent.coerceIn(0, 100), percent < 0 || percent == 0)
                .build()
            nm.notify(SUMMARY_NOTIFICATION_ID, notification)
        }
    }

    private fun cancelSummaryNotification() {
        runCatching {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(SUMMARY_NOTIFICATION_ID)
        }
    }
}
