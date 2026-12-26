package com.chrisclark.plexbook.domain.util

import com.chrisclark.plexbook.domain.model.DEFAULT_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.MAX_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.MIN_SIMULTANEOUS_DOWNLOADS

sealed interface DownloadQueueItem {
    val key: String
    val bookId: String

    data class BookItem(override val bookId: String) : DownloadQueueItem {
        override val key: String = "book:$bookId"
    }

    data class TrackItem(
        override val bookId: String,
        val trackId: String
    ) : DownloadQueueItem {
        override val key: String = "track:$trackId"
    }
}

data class DownloadQueueSnapshot(
    val active: Map<String, DownloadQueueItem>,
    val pending: List<DownloadQueueItem>
)

/**
 * Pure-Kotlin FIFO download queue enforcing a strict concurrency ceiling (default/max 3).
 *
 * Ensures that even when dozens of podcast episodes or albums are queued at once, only at
 * most [maxConcurrent] items are dispatched as active downloads simultaneously while the
 * remainder wait cleanly in FIFO order.
 *
 * Callers are responsible for external synchronization (e.g., via a Mutex or lock).
 */
class DownloadQueue(
    initialMaxConcurrent: Int = DEFAULT_SIMULTANEOUS_DOWNLOADS
) {
    private var maxConcurrent: Int = initialMaxConcurrent.coerceIn(
        MIN_SIMULTANEOUS_DOWNLOADS,
        MAX_SIMULTANEOUS_DOWNLOADS
    )
    private val active = LinkedHashMap<String, DownloadQueueItem>()
    private val pending = ArrayDeque<DownloadQueueItem>()
    private val pendingKeys = HashSet<String>()

    val activeCount: Int
        get() = active.size

    val pendingCount: Int
        get() = pending.size

    val currentMaxConcurrent: Int
        get() = maxConcurrent

    fun isActive(key: String): Boolean = key in active

    fun isQueuedOrActive(key: String): Boolean = key in active || key in pendingKeys

    /**
     * Enqueues [item] if it is not already active or waiting, then returns any items
     * promoted from pending into active up to [maxConcurrent].
     */
    fun enqueueAndDrain(item: DownloadQueueItem): List<DownloadQueueItem> {
        if (item.key !in active && item.key !in pendingKeys) {
            pending.addLast(item)
            pendingKeys.add(item.key)
        }
        return drainNextToStart()
    }

    /**
     * Marks an active download as finished (succeeded, failed, or cancelled) and returns
     * any newly promoted pending items ready to start.
     */
    fun markCompleted(key: String): List<DownloadQueueItem> {
        active.remove(key)
        return drainNextToStart()
    }

    /**
     * Cancels [key] whether it is waiting in the pending queue or currently active.
     * Returns `(wasActive, nextItemsToStart)`.
     */
    fun cancel(key: String): Pair<Boolean, List<DownloadQueueItem>> {
        if (pendingKeys.remove(key)) {
            val iter = pending.iterator()
            while (iter.hasNext()) {
                if (iter.next().key == key) {
                    iter.remove()
                    break
                }
            }
            return false to emptyList()
        }
        val wasActive = active.remove(key) != null
        val next = if (wasActive) drainNextToStart() else emptyList()
        return wasActive to next
    }

    /**
     * Cancels all pending and active downloads belonging to [bookId].
     * Returns `(cancelledActiveItems, nextItemsToStart)`.
     */
    fun cancelForBook(bookId: String): Pair<List<DownloadQueueItem>, List<DownloadQueueItem>> {
        val pendingIter = pending.iterator()
        while (pendingIter.hasNext()) {
            val item = pendingIter.next()
            if (item.bookId == bookId) {
                pendingIter.remove()
                pendingKeys.remove(item.key)
            }
        }
        val cancelledActive = active.values.filter { it.bookId == bookId }
        cancelledActive.forEach { active.remove(it.key) }
        val next = if (cancelledActive.isNotEmpty()) drainNextToStart() else emptyList()
        return cancelledActive to next
    }

    /**
     * Updates the maximum concurrency cap (clamped to 1..3) and drains newly available slots.
     */
    fun updateMaxConcurrent(limit: Int): List<DownloadQueueItem> {
        maxConcurrent = limit.coerceIn(MIN_SIMULTANEOUS_DOWNLOADS, MAX_SIMULTANEOUS_DOWNLOADS)
        return drainNextToStart()
    }

    fun drainNextToStart(): List<DownloadQueueItem> {
        val promoted = mutableListOf<DownloadQueueItem>()
        while (active.size < maxConcurrent && pending.isNotEmpty()) {
            val next = pending.removeFirst()
            pendingKeys.remove(next.key)
            active[next.key] = next
            promoted.add(next)
        }
        return promoted
    }

    fun snapshot(): DownloadQueueSnapshot = DownloadQueueSnapshot(
        active = LinkedHashMap(active),
        pending = pending.toList()
    )
}
