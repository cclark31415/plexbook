package com.chrisclark.plexbook.podcast

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.download.AndroidDownloadController
import com.chrisclark.plexbook.platform.DownloadController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

class PodcastFeedSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params), KoinComponent {

    companion object {
        const val UNIQUE_WORK_NAME = "plexbook_podcast_feed_sync"
        const val WORK_TAG = "plexbook_podcast_feed_sync"
        const val REPEAT_INTERVAL_HOURS = 4L
        private const val MAX_RETRY_ATTEMPTS = 3

        fun buildPeriodicWorkRequest(): PeriodicWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return PeriodicWorkRequestBuilder<PodcastFeedSyncWorker>(
                REPEAT_INTERVAL_HOURS,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .addTag(WORK_TAG)
                .build()
        }

        fun schedulePeriodicSync(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                buildPeriodicWorkRequest()
            )
        }
    }

    private val podcastRepository: PodcastRepository by inject()
    private val downloadController: DownloadController by inject()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val result = podcastRepository.refreshAllPodcasts()
        (downloadController as? AndroidDownloadController)?.awaitPendingDispatches()
        if (result.isSuccess) {
            Result.success()
        } else if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }
}
