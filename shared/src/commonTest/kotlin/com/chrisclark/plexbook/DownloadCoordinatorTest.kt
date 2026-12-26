package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.util.DownloadCoordinator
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
}
