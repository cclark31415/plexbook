package com.chrisclark.plexbook.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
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
    private val trackDao: TrackDao
) : DownloadController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager = WorkManager.getInstance(context)

    private val _downloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val downloads: StateFlow<Map<String, DownloadProgress>> = _downloads.asStateFlow()

    init {
        scope.launch {
            workManager.getWorkInfosByTagFlow(DownloadWorker.WORK_TAG).collect { infos ->
                val map = mutableMapOf<String, DownloadProgress>()
                for (info in infos) {
                    val bookTag = info.tags.firstOrNull { it.startsWith("book:") }
                        ?.removePrefix("book:")
                        ?: info.progress.getString(DownloadWorker.KEY_BOOK_ID)
                        ?: info.outputData.getString(DownloadWorker.KEY_BOOK_ID)
                        ?: continue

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
                    map[bookTag] = DownloadProgress(
                        bookId = bookTag,
                        status = status,
                        progressFraction = fraction,
                        completedTracks = info.progress.getInt(DownloadWorker.KEY_COMPLETED_TRACKS, 0),
                        totalTracks = info.progress.getInt(DownloadWorker.KEY_TOTAL_TRACKS, 0),
                        errorMessage = info.outputData.getString(DownloadWorker.KEY_ERROR)
                    )
                }
                _downloads.value = map
            }
        }
    }

    override fun enqueueDownload(bookId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(DownloadWorker.KEY_BOOK_ID to bookId))
            .addTag(DownloadWorker.WORK_TAG)
            .addTag("book:$bookId")
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(bookId),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    override fun cancelDownload(bookId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(bookId))
    }

    override suspend fun deleteDownload(bookId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(uniqueWorkName(bookId))
        val book = bookDao.getBookById(bookId)
        val folderPath = book?.downloadFolderPath
        if (!folderPath.isNullOrBlank()) {
            runCatching { File(folderPath).deleteRecursively() }
        } else {
            val safeName = bookId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val defaultDir = File(File(context.filesDir, "downloads"), safeName)
            runCatching { defaultDir.deleteRecursively() }
        }
        trackDao.clearLocalUrisForBook(bookId)
        bookDao.updateDownloadState(
            bookId = bookId,
            isDownloaded = false,
            folderPath = null,
            cachedThumbPath = null
        )
        _downloads.value = _downloads.value - bookId
    }

    private fun uniqueWorkName(bookId: String): String = "download_$bookId"
}
