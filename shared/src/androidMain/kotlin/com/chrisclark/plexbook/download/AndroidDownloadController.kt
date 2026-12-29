package com.chrisclark.plexbook.download

import android.app.NotificationManager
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
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.domain.util.DownloadQueue
import com.chrisclark.plexbook.domain.util.DownloadQueueItem
import com.chrisclark.plexbook.platform.DownloadController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal fun requiredNetworkTypeForDownloads(wifiOnly: Boolean): NetworkType =
    if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

class AndroidDownloadController(
    private val context: Context,
    private val bookDao: BookDao,
    private val trackDao: TrackDao,
    private val preferencesRepository: PreferencesRepository,
    private val downloadCoordinator: DownloadCoordinator
) : DownloadController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager = WorkManager.getInstance(context)

    private val queueLock = Any()
    private val downloadQueue = DownloadQueue()
    private val activeWorkIds = HashMap<String, UUID>()
    private val activeProgressByKey = HashMap<String, DownloadProgress>()
    private val pendingDispatchJobs = HashSet<Job>()
    private val startupReady = CompletableDeferred<Unit>()
    private var startupCleanupComplete = false
    private var downloadOnWifiOnly = false
    private var completedSincePrune = 0

    private val _downloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val downloads: StateFlow<Map<String, DownloadProgress>> = _downloads.asStateFlow()

    private val _trackDownloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val trackDownloads: StateFlow<Map<String, DownloadProgress>> = _trackDownloads.asStateFlow()

    init {
        // Keep DownloadCoordinator and DownloadQueue synchronized with persisted user settings
        scope.launch {
            preferencesRepository.preferences.collect { prefs ->
                downloadCoordinator.updateSettings(
                    maxSimultaneousDownloads = prefs.maxSimultaneousDownloads,
                    backgroundDownloadsEnabled = prefs.backgroundDownloadsEnabled
                )
                val (promoted, activeToReschedule) = synchronized(queueLock) {
                    val wifiChanged = downloadOnWifiOnly != prefs.downloadOnWifiOnly
                    downloadOnWifiOnly = prefs.downloadOnWifiOnly
                    val nextPromoted = downloadQueue.updateMaxConcurrent(prefs.maxSimultaneousDownloads)
                    if (!startupCleanupComplete) {
                        emptyList<DownloadQueueItem>() to emptyList<DownloadQueueItem>()
                    } else if (wifiChanged) {
                        // Re-enqueue active jobs immediately so WorkManager switches between
                        // NetworkType.UNMETERED and NetworkType.CONNECTED right away.
                        val promotedKeys = nextPromoted.map { it.key }.toSet()
                        val existingActive = downloadQueue.snapshot().active.values
                            .filter { it.key !in promotedKeys }
                        nextPromoted to existingActive
                    } else {
                        nextPromoted to emptyList()
                    }
                }
                if (promoted.isNotEmpty()) {
                    dispatchItems(promoted)
                }
                if (activeToReschedule.isNotEmpty()) {
                    dispatchItems(activeToReschedule, replaceActive = true)
                }
            }
        }

        // One-time startup reconciliation: purge any stale/runaway WorkManager jobs from prior runs,
        // recover genuinely unfinished items into our strict max-3 FIFO queue, then start observing.
        scope.launch {
            try {
                val initialPrefs = preferencesRepository.preferences.first()
                synchronized(queueLock) {
                    downloadOnWifiOnly = initialPrefs.downloadOnWifiOnly
                    downloadQueue.updateMaxConcurrent(initialPrefs.maxSimultaneousDownloads)
                }

                val recoveredItems = recoverUnfinishedWorkItems()
                runCatching {
                    workManager.cancelAllWorkByTag(DownloadWorker.WORK_TAG).result.get()
                    workManager.pruneWork().result.get()
                }

                val toDispatch = synchronized(queueLock) {
                    startupCleanupComplete = true
                    for (item in recoveredItems) {
                        downloadQueue.enqueueAndDrain(item)
                    }
                    // Drain any items enqueued before cleanup finished (plus recovered items) up to max 3
                    val alreadyActive = downloadQueue.snapshot().active.values
                        .filter { it.key !in activeWorkIds }
                    val newlyDrained = downloadQueue.drainNextToStart()
                    (alreadyActive + newlyDrained).distinctBy { it.key }
                }
                if (toDispatch.isNotEmpty()) {
                    dispatchItems(toDispatch)
                }
                publishUiState()
            } finally {
                if (!startupReady.isCompleted) {
                    startupReady.complete(Unit)
                }
            }

            // Observe only the small active WorkManager set (max 3 jobs at a time)
            workManager.getWorkInfosByTagFlow(DownloadWorker.WORK_TAG).collect { infos ->
                handleWorkInfoUpdate(infos)
            }
        }
    }

    /**
     * Suspends until initial startup reconciliation and any in-flight WorkManager enqueues
     * triggered by background workers (such as periodic podcast sync) have been persisted.
     */
    suspend fun awaitPendingDispatches() {
        startupReady.await()
        while (true) {
            val jobs = synchronized(queueLock) { pendingDispatchJobs.toList() }
            if (jobs.isEmpty()) break
            jobs.joinAll()
        }
    }

    override fun enqueueDownload(bookId: String) {
        enqueueQueueItem(DownloadQueueItem.BookItem(bookId))
    }

    override fun enqueueTrackDownload(bookId: String, trackId: String) {
        enqueueQueueItem(DownloadQueueItem.TrackItem(bookId = bookId, trackId = trackId))
    }

    override fun cancelDownload(bookId: String) {
        val key = DownloadQueueItem.BookItem(bookId).key
        val (wasActive, nextToStart) = synchronized(queueLock) {
            activeProgressByKey.remove(key)
            val result = downloadQueue.cancel(key)
            if (result.first) {
                activeWorkIds.remove(key)
            }
            result.first to (if (startupCleanupComplete) result.second else emptyList())
        }
        if (wasActive) {
            workManager.cancelUniqueWork(uniqueWorkName(bookId))
        }
        if (nextToStart.isNotEmpty()) {
            scope.launch { dispatchItems(nextToStart) }
        }
        publishUiState()
        maybeCancelSummaryNotification()
    }

    override fun cancelTrackDownload(trackId: String) {
        val key = "track:$trackId"
        val (wasActive, nextToStart) = synchronized(queueLock) {
            activeProgressByKey.remove(key)
            val result = downloadQueue.cancel(key)
            if (result.first) {
                activeWorkIds.remove(key)
            }
            result.first to (if (startupCleanupComplete) result.second else emptyList())
        }
        if (wasActive) {
            workManager.cancelUniqueWork(uniqueTrackWorkName(trackId))
        }
        if (nextToStart.isNotEmpty()) {
            scope.launch { dispatchItems(nextToStart) }
        }
        publishUiState()
        maybeCancelSummaryNotification()
    }

    override suspend fun deleteDownload(bookId: String) = withContext(Dispatchers.IO) {
        val (cancelledActive, nextToStart) = synchronized(queueLock) {
            val result = downloadQueue.cancelForBook(bookId)
            for (item in result.first) {
                activeWorkIds.remove(item.key)
                activeProgressByKey.remove(item.key)
            }
            activeProgressByKey.remove("book:$bookId")
            result.first to (if (startupCleanupComplete) result.second else emptyList())
        }
        workManager.cancelUniqueWork(uniqueWorkName(bookId))
        for (item in cancelledActive) {
            if (item is DownloadQueueItem.TrackItem) {
                workManager.cancelUniqueWork(uniqueTrackWorkName(item.trackId))
            }
        }

        val tracks = trackDao.getTracksForBook(bookId)
        for (track in tracks) {
            workManager.cancelUniqueWork(uniqueTrackWorkName(track.id))
            synchronized(queueLock) {
                activeProgressByKey.remove("track:${track.id}")
            }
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

        if (nextToStart.isNotEmpty()) {
            dispatchItems(nextToStart)
        }
        publishUiState()
        maybeCancelSummaryNotification()
    }

    override suspend fun deleteTrackDownload(bookId: String, trackId: String) = withContext(Dispatchers.IO) {
        val key = "track:$trackId"
        val (_, nextToStart) = synchronized(queueLock) {
            activeProgressByKey.remove(key)
            val result = downloadQueue.cancel(key)
            if (result.first) {
                activeWorkIds.remove(key)
            }
            result.first to (if (startupCleanupComplete) result.second else emptyList())
        }
        workManager.cancelUniqueWork(uniqueTrackWorkName(trackId))

        val tracks = trackDao.getTracksForBook(bookId)
        val target = tracks.firstOrNull { it.id == trackId }
        val localPath = target?.localUri?.takeIf { it.isNotBlank() }

        // Clear DB reference first, then delete the physical file only if nothing else references it
        trackDao.updateLocalUri(trackId, null)
        if (localPath != null && trackDao.countTracksUsingLocalUri(localPath) == 0) {
            runCatching { File(localPath).delete() }
        }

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
        }

        if (nextToStart.isNotEmpty()) {
            dispatchItems(nextToStart)
        }
        publishUiState()
        maybeCancelSummaryNotification()
    }

    private fun enqueueQueueItem(item: DownloadQueueItem) {
        val toDispatch = synchronized(queueLock) {
            if (downloadQueue.isQueuedOrActive(item.key)) {
                emptyList()
            } else {
                val promoted = downloadQueue.enqueueAndDrain(item)
                if (startupCleanupComplete) promoted else emptyList()
            }
        }
        publishUiState()
        if (toDispatch.isNotEmpty()) {
            launchTrackedDispatch(toDispatch)
        }
    }

    private fun launchTrackedDispatch(items: List<DownloadQueueItem>, replaceActive: Boolean = false) {
        val job = scope.launch {
            dispatchItems(items, replaceActive = replaceActive)
        }
        synchronized(queueLock) {
            pendingDispatchJobs.add(job)
        }
        job.invokeOnCompletion {
            synchronized(queueLock) {
                pendingDispatchJobs.remove(job)
            }
        }
    }

    private suspend fun recoverUnfinishedWorkItems(): List<DownloadQueueItem> = withContext(Dispatchers.IO) {
        val infos = runCatching {
            workManager.getWorkInfosByTag(DownloadWorker.WORK_TAG).get()
        }.getOrDefault(emptyList())

        val recovered = LinkedHashMap<String, DownloadQueueItem>()
        for (info in infos) {
            if (info.state.isFinished) continue
            val trackId = info.tags.firstOrNull { it.startsWith("track:") }?.removePrefix("track:")
            if (!trackId.isNullOrBlank()) {
                val track = runCatching { trackDao.getTrackById(trackId) }.getOrNull()
                if (track != null && track.localUri.isNullOrBlank() && !track.isArchived && !track.isFinished) {
                    val item = DownloadQueueItem.TrackItem(bookId = track.bookId, trackId = trackId)
                    recovered.putIfAbsent(item.key, item)
                }
                continue
            }
            val bookId = info.tags.firstOrNull { it.startsWith("book:") }?.removePrefix("book:")
            if (!bookId.isNullOrBlank()) {
                val book = runCatching { bookDao.getBookById(bookId) }.getOrNull()
                if (book != null && !book.isDownloaded) {
                    val item = DownloadQueueItem.BookItem(bookId)
                    recovered.putIfAbsent(item.key, item)
                }
            }
        }
        recovered.values.toList()
    }

    private fun dispatchItems(items: List<DownloadQueueItem>, replaceActive: Boolean = false) {
        if (items.isEmpty()) return
        val wifiOnly = synchronized(queueLock) { downloadOnWifiOnly }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(requiredNetworkTypeForDownloads(wifiOnly))
            .build()

        for (item in items) {
            val requestBuilder = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(constraints)
                .addTag(DownloadWorker.WORK_TAG)
                .addTag(item.key)

            val uniqueName = when (item) {
                is DownloadQueueItem.BookItem -> {
                    requestBuilder.setInputData(workDataOf(DownloadWorker.KEY_BOOK_ID to item.bookId))
                    uniqueWorkName(item.bookId)
                }
                is DownloadQueueItem.TrackItem -> {
                    requestBuilder.setInputData(
                        workDataOf(
                            DownloadWorker.KEY_BOOK_ID to item.bookId,
                            DownloadWorker.KEY_TRACK_ID to item.trackId
                        )
                    )
                    uniqueTrackWorkName(item.trackId)
                }
            }

            val request = requestBuilder.build()
            val shouldEnqueue = synchronized(queueLock) {
                if (downloadQueue.isActive(item.key) && (replaceActive || item.key !in activeWorkIds)) {
                    activeWorkIds[item.key] = request.id
                    true
                } else {
                    false
                }
            }
            if (shouldEnqueue) {
                runCatching {
                    workManager.enqueueUniqueWork(
                        uniqueName,
                        ExistingWorkPolicy.REPLACE,
                        request
                    ).result.get()
                }
            }
        }
        publishUiState()
    }

    private fun handleWorkInfoUpdate(infos: List<WorkInfo>) {
        val infoById = infos.associateBy { it.id }
        val newlyPromoted = mutableListOf<DownloadQueueItem>()
        var shouldPrune = false

        synchronized(queueLock) {
            val activeEntries = activeWorkIds.entries.toList()
            for ((key, workId) in activeEntries) {
                val info = infoById[workId] ?: continue
                if (info.state.isFinished) {
                    activeWorkIds.remove(key)
                    activeProgressByKey.remove(key)
                    completedSincePrune++
                    newlyPromoted.addAll(downloadQueue.markCompleted(key))
                } else {
                    val status = when (info.state) {
                        WorkInfo.State.RUNNING -> DownloadStatus.DOWNLOADING
                        else -> DownloadStatus.QUEUED
                    }
                    val fraction = if (status == DownloadStatus.DOWNLOADING) {
                        info.progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f)
                    } else {
                        0f
                    }
                    val targetId = key.removePrefix("track:").removePrefix("book:")
                    activeProgressByKey[key] = DownloadProgress(
                        bookId = targetId,
                        status = status,
                        progressFraction = fraction,
                        completedTracks = info.progress.getInt(DownloadWorker.KEY_COMPLETED_TRACKS, 0),
                        totalTracks = info.progress.getInt(
                            DownloadWorker.KEY_TOTAL_TRACKS,
                            if (key.startsWith("track:")) 1 else 0
                        ),
                        errorMessage = info.outputData.getString(DownloadWorker.KEY_ERROR)
                    )
                }
            }

            if (completedSincePrune >= 6 || (activeWorkIds.isEmpty() && completedSincePrune > 0)) {
                shouldPrune = true
                completedSincePrune = 0
            }
        }

        if (newlyPromoted.isNotEmpty()) {
            dispatchItems(newlyPromoted)
        }
        publishUiState()

        if (shouldPrune) {
            runCatching { workManager.pruneWork() }
        }
        maybeCancelSummaryNotification()
    }

    private fun publishUiState() {
        val bookMap = HashMap<String, DownloadProgress>()
        val trackMap = HashMap<String, DownloadProgress>()

        synchronized(queueLock) {
            val snap = downloadQueue.snapshot()
            for ((key, item) in snap.active) {
                val progress = activeProgressByKey[key] ?: when (item) {
                    is DownloadQueueItem.BookItem -> DownloadProgress(
                        bookId = item.bookId,
                        status = DownloadStatus.QUEUED
                    )
                    is DownloadQueueItem.TrackItem -> DownloadProgress(
                        bookId = item.trackId,
                        status = DownloadStatus.QUEUED,
                        totalTracks = 1
                    )
                }
                when (item) {
                    is DownloadQueueItem.BookItem -> bookMap[item.bookId] = progress
                    is DownloadQueueItem.TrackItem -> trackMap[item.trackId] = progress
                }
            }
            for (item in snap.pending) {
                when (item) {
                    is DownloadQueueItem.BookItem -> bookMap[item.bookId] = DownloadProgress(
                        bookId = item.bookId,
                        status = DownloadStatus.QUEUED
                    )
                    is DownloadQueueItem.TrackItem -> trackMap[item.trackId] = DownloadProgress(
                        bookId = item.trackId,
                        status = DownloadStatus.QUEUED,
                        totalTracks = 1
                    )
                }
            }
        }

        _downloads.value = bookMap
        _trackDownloads.value = trackMap
    }

    private fun maybeCancelSummaryNotification() {
        val isEmpty = synchronized(queueLock) {
            downloadQueue.activeCount == 0 && downloadQueue.pendingCount == 0
        }
        if (isEmpty) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(DownloadWorker.SUMMARY_NOTIFICATION_ID)
            }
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
