package com.chrisclark.plexbook

import androidx.work.NetworkType
import com.chrisclark.plexbook.download.requiredNetworkTypeForDownloads
import com.chrisclark.plexbook.podcast.PodcastFeedSyncWorker
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PodcastSyncAndWifiDownloadTest {

    @Test
    fun periodicPodcastSyncRunsEveryFourHoursOnConnectedNetwork() {
        val request = PodcastFeedSyncWorker.buildPeriodicWorkRequest()
        val spec = request.workSpec

        assertEquals(TimeUnit.HOURS.toMillis(4), spec.intervalDuration)
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertTrue(PodcastFeedSyncWorker.WORK_TAG in request.tags)
    }

    @Test
    fun wifiOnlyDownloadSettingMapsToUnmeteredNetworkConstraint() {
        assertEquals(NetworkType.UNMETERED, requiredNetworkTypeForDownloads(wifiOnly = true))
        assertEquals(NetworkType.CONNECTED, requiredNetworkTypeForDownloads(wifiOnly = false))
    }
}
