package com.chrisclark.plexbook.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.platform.DownloadController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AndroidDownloadController(
    private val context: Context,
    private val bookDao: BookDao,
    private val trackDao: TrackDao,
    private val preferencesRepository: PreferencesRepository,
    private val downloadCoordinator: DownloadCoordinator
) : DownloadController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager = WorkManager.getInstance(context)

    private val _downloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val downloads: StateFlow<Map<String, DownloadProgress>> = _downloads.asStateFlow()

    private val _trackDownloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val trackDownloads: StateFlow<Map<String, DownloadProgress>> = _trackDownloads.asStateFlow()

    init {
        // Keep the global DownloadCoordinator continuously synchronized with user settings
        scope.launch {
            preferencesRepository.preferences.collect { prefs ->
                downloadCoordinator.updateSettings(
                    maxSimultaneousDownloads = prefs.maxSimultaneousDownloads,
                    backgroundDownloadsEnabled = prefs.backgroundDownloadsEnabled
                )
            }
        }

        scope.launch {
            workManager.getWorkInfosByTagFlow(DownloadWorker.WORK_TAG).collect { infos ->
                val bookMap = mutableMapOf<String, DownloadProgress>()
                val trackMap = mutableMapOf<String, DownloadProgress>()
                for (info in infos) {
                    val status = when (info.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadStatus.QUEUED
                        WorkInfo.State.RUNNING -> DownloadStatus.DOWNLOADING
                        WorkInfo.State.SUCCEEDED -> DownloadStatus.DOWNLOADED
                        WorkInfo.State.FAILED -> DownloadStatus.FAILED
                        WorkInfo.State.CANCELLED -> DownloadStatus.NOT_DOWNLOADED
                    }
                    val fraction = when (status) {
                        DownloadStatus.DOWNLOADED -> 1f
                        DownloadStatus.DOWNLOADING -> info.progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f)
                        else -> 0f
                    }
                    val trackTag = info.tags.firstOrNull { it.startsWith("track:") }
                        ?.removePrefix("track:")
                    if (!trackTag.isNullOrBlank()) {
                        trackMap[trackTag] = DownloadProgress(
                            bookId = trackTag,
                            status = status,
                            progressFraction = fraction,
                            completedTracks = info.progress.getInt(DownloadWorker.KEY_COMPLETED_TRACKS, 0),
                            totalTracks = info.progress.getInt(DownloadWorker.KEY_TOTAL_TRACKS, 1),
                            errorMessage = info.outputData.getString(DownloadWorker.KEY_ERROR)
                        )
                        continue
                    }

                    val bookTag = info.tags.firstOrNull { it.startsWith("book:") }
                        ?.removePrefix("book:")
                        ?: info.progress.getString(DownloadWorker.KEY_BOOK_ID)
                        ?: info.outputData.getString(DownloadWorker.KEY_BOOK_ID)
                        ?: continue

                    bookMap[bookTag] = DownloadProgress(
                        bookId = bookTag,
                        status = status,
                        progressFraction = fraction,
                        completedTracks = info.progress.getInt(DownloadWorker.KEY_COMPLETED_TRACKS, 0),
                        totalTracks = info.progress.getInt(DownloadWorker.KEY_TOTAL_TRACKS, 0),
                        errorMessage = info.outputData.getString(DownloadWorker.KEY_ERROR)
                    )
                }
                _downloads.value = bookMap
                _trackDownloads.value = trackMap
            }
        }
    }

    override fun enqueueDownload(bookId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val requestBuilder = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(DownloadWorker.KEY_BOOK_ID to bookId))
            .addTag(DownloadWorker.WORK_TAG)
            .addTag("book:$bookId")
        if (downloadCoordinator.isBackgroundDownloadsEnabled) {
            requestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }

        workManager.enqueueUniqueWork(
            uniqueWorkName(bookId),
            ExistingWorkPolicy.KEEP,
            requestBuilder.build()
        )
    }

    override fun enqueueTrackDownload(bookId: String, trackId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val requestBuilder = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_BOOK_ID to bookId,
                    DownloadWorker.KEY_TRACK_ID to trackId
                )
            )
            .addTag(DownloadWorker.WORK_TAG)
            .addTag("track:$trackId")
        if (downloadCoordinator.isBackgroundDownloadsEnabled) {
            requestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }

        workManager.enqueueUniqueWork(
            uniqueTrackWorkName(trackId),
            ExistingWorkPolicy.KEEP,
            requestBuilder.build()
        )
    }

    override fun cancelDownload(bookId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(bookId))
    }

    override fun cancelTrackDownload(trackId: String) {
        workManager.cancelUniqueWork(uniqueTrackWorkName(trackId))
    }

    override suspend fun deleteDownload(bookId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(uniqueWorkName(bookId))
        val tracks = trackDao.getTracksForBook(bookId)
        for (track in tracks) {
            workManager.cancelUniqueWork(uniqueTrackWorkName(track.id))
        }
        val localPaths = tracks
            .mapNotNull { it.localUri?.takeIf { uri -> uri.isNotBlank() } }
            .distinct()

        // Clear DB references first so reference count reflects remaining albums/playlists
        trackDao.clearLocalUrisForBook(bookId)

        for (localPath in localPaths) {
            if (trackDao.countTracksUsingLocalUri(localPath) == 0) {
                runCatching { File(localPath).delete() }
            }
        }

        val book = bookDao.getBookById(bookId)
        val bookDir = book?.downloadFolderPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            ?: File(File(context.filesDir, "downloads"), bookId.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        cleanupBookDirIfUnreferenced(bookDir)

        bookDao.updateDownloadState(
            bookId = bookId,
            isDownloaded = false,
            folderPath = null,
            cachedThumbPath = null
        )
        _downloads.value = _downloads.value - bookId
        _trackDownloads.value = _trackDownloads.value - tracks.map { it.id }.toSet()
    }

    override suspend fun deleteTrackDownload(bookId: String, trackId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(uniqueTrackWorkName(trackId))
        val tracks = trackDao.getTracksForBook(bookId)
        val target = tracks.firstOrNull { it.id == trackId }
        val localPath = target?.localUri?.takeIf { it.isNotBlank() }

        // Clear DB reference first, then delete the physical file only if nothing else references it
        trackDao.updateLocalUri(trackId, null)
        if (localPath != null && trackDao.countTracksUsingLocalUri(localPath) == 0) {
            runCatching { File(localPath).delete() }
        }
        _trackDownloads.value = _trackDownloads.value - trackId

        val remainingLocalCount = tracks.count { it.id != trackId && !it.localUri.isNullOrBlank() }
        if (remainingLocalCount == 0) {
            val book = bookDao.getBookById(bookId)
            val bookDir = book?.downloadFolderPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                ?: File(File(context.filesDir, "downloads"), bookId.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
            cleanupBookDirIfUnreferenced(bookDir)
            bookDao.updateDownloadState(
                bookId = bookId,
                isDownloaded = false,
                folderPath = null,
                cachedThumbPath = null
            )
            _downloads.value = _downloads.value - bookId
        }
    }

    private suspend fun cleanupBookDirIfUnreferenced(bookDir: File) {
        if (!bookDir.exists()) return
        runCatching { File(bookDir, "cover.jpg").delete() }
        val remainingFiles = bookDir.listFiles().orEmpty()
        for (file in remainingFiles) {
            if (file.isFile && trackDao.countTracksUsingLocalUri(file.absolutePath) == 0) {
                runCatching { file.delete() }
            }
        }
        if (bookDir.listFiles().isNullOrEmpty()) {
            runCatching { bookDir.delete() }
        }
    }

    private fun uniqueWorkName(bookId: String): String = "download_$bookId"
    private fun uniqueTrackWorkName(trackId: String): String = "download_track_$trackId"
}
