package com.chrisclark.plexbook.domain.util

import com.chrisclark.plexbook.domain.model.DEFAULT_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.MAX_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.MIN_SIMULTANEOUS_DOWNLOADS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates global download concurrency, foreground/background execution gating,
 * and per-file mutual exclusion across all active download workers and track coroutines.
 *
 * Pure Kotlin & multiplatform-safe so it can be shared and thoroughly unit-tested.
 */
class DownloadCoordinator(
    initialMaxConcurrency: Int = DEFAULT_SIMULTANEOUS_DOWNLOADS,
    initialBackgroundEnabled: Boolean = true,
    initialAppInForeground: Boolean = true
) {
    private val gateMutex = Mutex()
    private var maxConcurrency: Int = initialMaxConcurrency.coerceIn(
        MIN_SIMULTANEOUS_DOWNLOADS,
        MAX_SIMULTANEOUS_DOWNLOADS
    )
    private var backgroundEnabled: Boolean = initialBackgroundEnabled
    private var appInForeground: Boolean = initialAppInForeground
    private var activeCount: Int = 0
    private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

    private val fileLocksMutex = Mutex()
    private class RefCountedLock {
        val mutex = Mutex()
        var refs: Int = 0
    }
    private val fileLocks = mutableMapOf<String, RefCountedLock>()

    val isBackgroundDownloadsEnabled: Boolean
        get() = backgroundEnabled

    val isAppInForeground: Boolean
        get() = appInForeground

    val currentMaxConcurrency: Int
        get() = maxConcurrency

    /**
     * Returns true when downloads are allowed to proceed right now
     * (either background downloads are enabled, or the app is in the foreground).
     */
    val canExecuteNow: Boolean
        get() = backgroundEnabled || appInForeground

    suspend fun updateSettings(
        maxSimultaneousDownloads: Int,
        backgroundDownloadsEnabled: Boolean
    ) {
        val clamped = maxSimultaneousDownloads.coerceIn(
            MIN_SIMULTANEOUS_DOWNLOADS,
            MAX_SIMULTANEOUS_DOWNLOADS
        )
        val toWake = mutableListOf<CompletableDeferred<Unit>>()
        gateMutex.withLock {
            maxConcurrency = clamped
            backgroundEnabled = backgroundDownloadsEnabled
            drainWakeableLocked(toWake)
        }
        toWake.forEach { it.complete(Unit) }
    }

    suspend fun setAppInForeground(inForeground: Boolean) {
        val toWake = mutableListOf<CompletableDeferred<Unit>>()
        gateMutex.withLock {
            appInForeground = inForeground
            drainWakeableLocked(toWake)
        }
        toWake.forEach { it.complete(Unit) }
    }

    /**
     * Suspends until execution is permitted (foreground or background enabled) AND
     * fewer than [maxConcurrency] transfers are active, then executes [block] and
     * releases the slot in a `finally` block.
     */
    suspend fun <T> withDownloadSlot(block: suspend () -> T): T {
        acquireSlot()
        return try {
            block()
        } finally {
            releaseSlot()
        }
    }

    /**
     * Serializes concurrent access to the same destination/canonical file key so two
     * simultaneous playlist or album downloads never race to write the exact same file.
     */
    suspend fun <T> withFileLock(key: String, block: suspend () -> T): T {
        val entry = fileLocksMutex.withLock {
            fileLocks.getOrPut(key) { RefCountedLock() }.also { it.refs++ }
        }
        return try {
            entry.mutex.withLock {
                block()
            }
        } finally {
            fileLocksMutex.withLock {
                entry.refs--
                if (entry.refs <= 0) {
                    fileLocks.remove(key)
                }
            }
        }
    }

    private suspend fun acquireSlot() {
        while (true) {
            var waiter: CompletableDeferred<Unit>? = null
            val acquired = gateMutex.withLock {
                if ((backgroundEnabled || appInForeground) && activeCount < maxConcurrency) {
                    activeCount++
                    true
                } else {
                    val deferred = CompletableDeferred<Unit>()
                    waiters.addLast(deferred)
                    waiter = deferred
                    false
                }
            }
            if (acquired) return
            val w = waiter ?: continue
            try {
                w.await()
            } catch (t: Throwable) {
                // Remove cancelled waiter if still queued so we never leak waiters
                gateMutex.withLock {
                    waiters.remove(w)
                }
                throw t
            }
        }
    }

    private suspend fun releaseSlot() {
        val toWake = mutableListOf<CompletableDeferred<Unit>>()
        gateMutex.withLock {
            activeCount = (activeCount - 1).coerceAtLeast(0)
            drainWakeableLocked(toWake)
        }
        toWake.forEach { it.complete(Unit) }
    }

    private fun drainWakeableLocked(out: MutableList<CompletableDeferred<Unit>>) {
        if (!backgroundEnabled && !appInForeground) return
        val available = (maxConcurrency - activeCount).coerceAtLeast(0)
        repeat(available) {
            val next = waiters.removeFirstOrNull() ?: return
            out.add(next)
        }
    }
}
