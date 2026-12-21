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

        val details = libraryRepository.loadBookDetails(bookId)
            ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "Book not found"))
        val book = details.book
        val tracks = details.tracks
        if (tracks.isEmpty()) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to "No tracks available to download"))
        }

        val safeFolderName = bookId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val bookDir = File(File(applicationContext.filesDir, "downloads"), safeFolderName).apply {
            mkdirs()
        }

        ensureNotificationChannel()
        runCatching {
            setForeground(createForegroundInfo(bookId, book.title, 0))
        }

        try {
            // 1. Pre-cache cover art locally for offline display
            var cachedCoverPath = book.cachedThumbPath
            if (!book.thumbUrl.isNullOrBlank()) {
                val coverFile = File(bookDir, "cover.jpg")
                if (downloadFile(book.thumbUrl, coverFile, onProgress = null)) {
                    cachedCoverPath = coverFile.absolutePath
                }
            }

            // 2. Download all tracks sequentially with granular progress updates
            val totalTracks = tracks.size
            tracks.forEachIndexed { idx, track ->
                if (isStopped) {
                    return@withContext Result.failure(workDataOf(KEY_ERROR to "Cancelled"))
                }
                val streamUrl = track.streamUrl ?: return@forEachIndexed
                val ext = track.container?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4b"
                val destFile = File(bookDir, "track_${idx.toString().padStart(3, '0')}.$ext")

                var lastPercent = -1
                val success = downloadFile(streamUrl, destFile) { fileFrac ->
                    val overallFrac = ((idx + fileFrac) / totalTracks.toFloat()).coerceIn(0f, 1f)
                    val pct = (overallFrac * 100).toInt()
                    if (pct != lastPercent) {
                        lastPercent = pct
                        setProgressAsync(
                            workDataOf(
                                KEY_BOOK_ID to bookId,
                                KEY_PROGRESS to overallFrac,
                                KEY_COMPLETED_TRACKS to idx,
                                KEY_TOTAL_TRACKS to totalTracks
                            )
                        )
                        runCatching {
                            setForegroundAsync(createForegroundInfo(bookId, book.title, pct))
                        }
                    }
                }

                if (!success) {
                    throw IllegalStateException("Failed downloading track ${idx + 1}")
                }
                trackDao.updateLocalUri(track.id, destFile.absolutePath)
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
                    KEY_PROGRESS to 1f,
                    KEY_COMPLETED_TRACKS to totalTracks,
                    KEY_TOTAL_TRACKS to totalTracks
                )
            )
            Result.success(workDataOf(KEY_BOOK_ID to bookId))
        } catch (t: Throwable) {
            // Clean up incomplete files on error/cancellation
            runCatching { bookDir.deleteRecursively() }
            runCatching {
                trackDao.clearLocalUrisForBook(bookId)
                bookDao.updateDownloadState(bookId, false, null, null)
            }
            Result.failure(
                workDataOf(
                    KEY_BOOK_ID to bookId,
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
                        if (isStopped) return false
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
                "Audiobook Downloads",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun createForegroundInfo(bookId: String, title: String, percent: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Downloading audiobook")
            .setContentText(title)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), percent == 0)
            .build()

        val notificationId = 4000 + (bookId.hashCode() and 0x0FFF)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }
}
