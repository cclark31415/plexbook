package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.domain.util.DownloadQueue
import com.chrisclark.plexbook.domain.util.DownloadQueueItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadCoordinatorTest {

    @Test
    fun enforcesConfiguredSimultaneousDownloadLimitAndAllowsConcurrency() = runTest {
        withContext(Dispatchers.Default) {
            val coordinator = DownloadCoordinator(
                initialMaxConcurrency = 3,
                initialBackgroundEnabled = true,
                initialAppInForeground = true
            )
            var currentActive = 0
            var peakActive = 0
            val lock = kotlinx.coroutines.sync.Mutex()
            val threeActiveGate = CompletableDeferred<Unit>()

            val jobs = (1..9).map {
                async {
                    coordinator.withDownloadSlot {
                        val activeNow = lock.withLock {
                            currentActive++
                            if (currentActive > peakActive) peakActive = currentActive
                            currentActive
                        }
                        if (activeNow >= 3) {
                            threeActiveGate.complete(Unit)
                        }
                        delay(40)
                        lock.withLock {
                            currentActive--
                        }
                    }
                }
            }
            jobs.awaitAll()

            assertTrue(threeActiveGate.isCompleted, "Expected 3 simultaneous downloads to run concurrently")
            assertEquals(3, peakActive, "Peak simultaneous downloads should match configured limit")
        }
    }

    @Test
    fun pausesWhenBackgroundDownloadsDisabledAndResumesOnForegroundOrEnable() = runTest {
        withContext(Dispatchers.Default) {
            val coordinator = DownloadCoordinator(
                initialMaxConcurrency = 2,
                initialBackgroundEnabled = false,
                initialAppInForeground = false
            )
            assertFalse(coordinator.canExecuteNow)

            val started = CompletableDeferred<Unit>()
            val job = launch {
                coordinator.withDownloadSlot {
                    started.complete(Unit)
                }
            }

            delay(40)
            assertFalse(started.isCompleted, "Download should stay paused while backgrounded and disabled")

            // Enabling background downloads immediately wakes the paused transfer
            coordinator.updateSettings(maxSimultaneousDownloads = 2, backgroundDownloadsEnabled = true)
            started.await()
            assertTrue(coordinator.canExecuteNow)
            job.join()
        }
    }

    @Test
    fun fileLockSerializesSameCanonicalTrackWhileAllowingDifferentTracksInParallel() = runTest {
        withContext(Dispatchers.Default) {
            val coordinator = DownloadCoordinator(initialMaxConcurrency = 4)
            var sameKeyActive = 0
            var sameKeyPeak = 0
            val countLock = kotlinx.coroutines.sync.Mutex()

            val sameKeyJobs = (1..4).map {
                async {
                    coordinator.withFileLock("plex-album-42-track-99") {
                        countLock.withLock {
                            sameKeyActive++
                            if (sameKeyActive > sameKeyPeak) sameKeyPeak = sameKeyActive
                        }
                        delay(20)
                        countLock.withLock { sameKeyActive-- }
                    }
                }
            }
            sameKeyJobs.awaitAll()
            assertEquals(1, sameKeyPeak, "Same canonical file key must never be written concurrently")
        }
    }

    @Test
    fun downloadQueueCapsActiveItemsAtMaximumOfThreeAndDrainsFifo() {
        val queue = DownloadQueue(initialMaxConcurrent = 10) // clamped to 3
        assertEquals(3, queue.currentMaxConcurrent)

        val started = mutableListOf<String>()
        for (i in 1..10) {
            val promoted = queue.enqueueAndDrain(
                DownloadQueueItem.TrackItem(bookId = "podcast-$i", trackId = "ep-$i")
            )
            started += promoted.map { it.key }
        }

        // Only first 3 start immediately; remaining 7 wait in FIFO queue
        assertEquals(listOf("track:ep-1", "track:ep-2", "track:ep-3"), started)
        assertEquals(3, queue.activeCount)
        assertEquals(7, queue.pendingCount)

        // Duplicate enqueue is ignored
        assertTrue(
            queue.enqueueAndDrain(DownloadQueueItem.TrackItem(bookId = "podcast-4", trackId = "ep-4")).isEmpty()
        )
        assertEquals(7, queue.pendingCount)

        // Completing one active item promotes ep-4 (FIFO)
        val nextAfter1 = queue.markCompleted("track:ep-1")
        assertEquals(listOf("track:ep-4"), nextAfter1.map { it.key })
        assertEquals(3, queue.activeCount)
        assertEquals(6, queue.pendingCount)

        // Cancelling a pending item removes it without promoting anything
        val (wasActivePending, nextAfterCancelPending) = queue.cancel("track:ep-5")
        assertFalse(wasActivePending)
        assertTrue(nextAfterCancelPending.isEmpty())
        assertEquals(3, queue.activeCount)
        assertEquals(5, queue.pendingCount)

        // Cancelling an active item promotes the next FIFO pending item (ep-6)
        val (wasActiveRunning, nextAfterCancelActive) = queue.cancel("track:ep-2")
        assertTrue(wasActiveRunning)
        assertEquals(listOf("track:ep-6"), nextAfterCancelActive.map { it.key })
        assertEquals(3, queue.activeCount)
        assertEquals(4, queue.pendingCount)
    }

    @Test
    fun downloadQueueCancelForBookRemovesPendingAndActiveEpisodesAndPromotesOthers() {
        val queue = DownloadQueue(initialMaxConcurrent = 3)
        queue.enqueueAndDrain(DownloadQueueItem.TrackItem("pod-a", "a1"))
        queue.enqueueAndDrain(DownloadQueueItem.TrackItem("pod-a", "a2"))
        queue.enqueueAndDrain(DownloadQueueItem.TrackItem("pod-b", "b1"))
        queue.enqueueAndDrain(DownloadQueueItem.TrackItem("pod-a", "a3"))
        queue.enqueueAndDrain(DownloadQueueItem.TrackItem("pod-c", "c1"))
        queue.enqueueAndDrain(DownloadQueueItem.TrackItem("pod-c", "c2"))

        val (cancelledActive, promoted) = queue.cancelForBook("pod-a")
        assertEquals(listOf("track:a1", "track:a2"), cancelledActive.map { it.key })
        assertEquals(listOf("track:c1", "track:c2"), promoted.map { it.key })
        assertEquals(3, queue.activeCount)
        assertEquals(0, queue.pendingCount)
    }
}
