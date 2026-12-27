package com.chrisclark.plexbook.domain.repository

import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.BookEntity
import com.chrisclark.plexbook.data.local.ChapterDao
import com.chrisclark.plexbook.data.local.ChapterEntity
import com.chrisclark.plexbook.data.local.PlaybackPositionDao
import com.chrisclark.plexbook.data.local.PodcastFeedDao
import com.chrisclark.plexbook.data.local.PodcastFeedEntity
import com.chrisclark.plexbook.data.local.PodcastNowPlayingDao
import com.chrisclark.plexbook.data.local.PodcastNowPlayingEntity
import com.chrisclark.plexbook.data.local.PodcastNowPlayingItemRow
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.local.TrackEntity
import com.chrisclark.plexbook.data.local.toDomain
import com.chrisclark.plexbook.data.parser.Id3ChapterParser
import com.chrisclark.plexbook.data.parser.Mp4ChapterParser
import com.chrisclark.plexbook.data.parser.OpmlParser
import com.chrisclark.plexbook.data.parser.ParsedPodcastFeed
import com.chrisclark.plexbook.data.parser.PodcastChapterParser
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PodcastApiClient
import com.chrisclark.plexbook.data.remote.PodcastAuthHeader
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.MAX_PODCAST_AUTO_DOWNLOAD
import com.chrisclark.plexbook.domain.model.MIN_PODCAST_AUTO_DOWNLOAD
import com.chrisclark.plexbook.domain.model.ParsedChapter
import com.chrisclark.plexbook.domain.model.PodcastFeed
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.PodcastTileMeta
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.util.SortKey
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.NetworkMonitor
import com.chrisclark.plexbook.platform.currentEpochMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class PodcastImportResult(
    val importedCount: Int,
    val failedCount: Int,
    val totalDiscovered: Int,
    val errors: List<String> = emptyList()
)

data class PodcastArchiveResult(
    val updatedCount: Int,
    val deletedDownloadCount: Int
)

/**
 * Pure episode auto-download selection logic:
 * Given a podcast's episodes ordered newest-first, selects up to [maxAutoDownloadCount] (1..5)
 * newest active (non-archived, non-finished) episodes that are not yet downloaded locally.
 * Already-downloaded active episodes within the top [maxAutoDownloadCount] count toward the cap
 * so we never over-download beyond the user's configured limit.
 */
object PodcastAutoDownloadPlanner {
    fun selectEpisodesToDownload(
        episodes: List<Track>,
        autoDownloadEnabled: Boolean,
        autoDownloadCount: Int
    ): List<Track> {
        if (!autoDownloadEnabled) return emptyList()
        val limit = autoDownloadCount.coerceIn(MIN_PODCAST_AUTO_DOWNLOAD, MAX_PODCAST_AUTO_DOWNLOAD)
        return episodes
            .asSequence()
            .filter { !it.isArchived && !it.isFinished && !it.streamUrl.isNullOrBlank() }
            .take(limit)
            .filter { it.localUri.isNullOrBlank() }
            .toList()
    }
}

object PodcastNowPlayingReorder {
    fun <T> moveItem(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
        if (items.isEmpty() || fromIndex == toIndex) return items
        if (fromIndex !in items.indices || toIndex !in items.indices) return items
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable
    }
}

class PodcastRepository(
    private val bookDao: BookDao,
    private val trackDao: TrackDao,
    private val chapterDao: ChapterDao,
    private val podcastFeedDao: PodcastFeedDao,
    private val podcastNowPlayingDao: PodcastNowPlayingDao,
    private val podcastApiClient: PodcastApiClient,
    private val preferencesRepository: PreferencesRepository,
    private val downloadController: DownloadController,
    private val networkMonitor: NetworkMonitor,
    private val localFileByteReader: LocalFileByteReader,
    private val playbackPositionDao: PlaybackPositionDao
) {
    companion object {
        const val PODCAST_CHAPTER_ID_MARKER = "-pchap-"
        const val PODCAST_DESC_CHAPTER_ID_MARKER = "-pdesc-"
        private const val MP4_PROBE_CHUNK_BYTES = 4 * 1024 * 1024
        private const val ID3_LOCAL_PROBE_BYTES = 2 * 1024 * 1024
        private const val ID3_REMOTE_PROBE_BYTES = 1 * 1024 * 1024
        private val MP4_CONTAINERS = setOf("mp4", "m4a", "m4b", "m4v", "mov")

        fun isAuthoritativePodcastChapterId(chapterId: String): Boolean =
            chapterId.contains(PODCAST_CHAPTER_ID_MARKER)

        fun isIntraEpisodePodcastChapters(chapters: List<ChapterEntity>): Boolean =
            chapters.size > 1 || chapters.any { isAuthoritativePodcastChapterId(it.id) }
    }

    private val nowPlayingMutex = Mutex()
    private val chapterResolveMutex = Mutex()

    private val _archivedEpisodeIds = MutableSharedFlow<Set<String>>(extraBufferCapacity = 32)

    /**
     * Emits the IDs of podcast episodes that were just archived (manually, from the Now Playing
     * queue, or on finish) so active playback can drop them from its queue immediately.
     */
    val archivedEpisodeIds: SharedFlow<Set<String>> = _archivedEpisodeIds.asSharedFlow()

    fun observeFeed(bookId: String): Flow<PodcastFeed?> =
        podcastFeedDao.observeFeedByBookId(bookId).map { it?.toDomain() }

    fun observePodcastTileMeta(): Flow<Map<String, PodcastTileMeta>> =
        podcastFeedDao.observePodcastTileMeta().map { rows ->
            rows.associate { row -> row.bookId to row.toDomain() }
        }

    fun observeNowPlaying(): Flow<List<PodcastNowPlayingItem>> =
        podcastNowPlayingDao.observeNowPlayingItems().map { rows ->
            rows.map { it.toDomain() }
        }

    suspend fun getNowPlaying(): List<PodcastNowPlayingItem> =
        podcastNowPlayingDao.getNowPlayingItems().map { it.toDomain() }

    /**
     * Appends a newly downloaded podcast episode to the end of the "Now Playing" queue
     * so the oldest downloaded episode plays next (index 0). If the episode is already
     * in the queue, its existing custom position is preserved.
     */
    suspend fun addEpisodeToNowPlaying(
        bookId: String,
        trackId: String,
        downloadedAt: Long = currentEpochMillis()
    ) {
        nowPlayingMutex.withLock {
            if (podcastNowPlayingDao.exists(trackId)) return
            val nextOrder = (podcastNowPlayingDao.getMaxSortOrder() ?: -1) + 1
            podcastNowPlayingDao.upsert(
                PodcastNowPlayingEntity(
                    trackId = trackId,
                    bookId = bookId,
                    downloadedAt = downloadedAt,
                    sortOrder = nextOrder
                )
            )
        }
    }

    /**
     * Ensures every downloaded, unarchived, unfinished podcast episode (audio or video)
     * is present in the "Now Playing" queue while preserving any custom drag order.
     */
    suspend fun syncDownloadedEpisodesIntoNowPlaying(bookId: String? = null): Int {
        val candidateTracks = if (bookId != null) {
            trackDao.getTracksForBook(bookId)
        } else {
            bookDao.getBooksBySource(BookSource.PODCAST.name)
                .flatMap { trackDao.getTracksForBook(it.id) }
        }.filter { !it.localUri.isNullOrBlank() && !it.isArchived && !it.isFinished }
            .sortedWith(compareBy({ it.publishedAt }, { it.trackIndex }, { it.id }))

        if (candidateTracks.isEmpty()) return 0

        var added = 0
        nowPlayingMutex.withLock {
            var nextOrder = (podcastNowPlayingDao.getMaxSortOrder() ?: -1) + 1
            val now = currentEpochMillis()
            for (track in candidateTracks) {
                if (!podcastNowPlayingDao.exists(track.id)) {
                    podcastNowPlayingDao.upsert(
                        PodcastNowPlayingEntity(
                            trackId = track.id,
                            bookId = track.bookId,
                            downloadedAt = now + added,
                            sortOrder = nextOrder++
                        )
                    )
                    added++
                }
            }
        }
        return added
    }

    suspend fun reorderNowPlaying(orderedTrackIds: List<String>) {
        nowPlayingMutex.withLock {
            orderedTrackIds.distinct().forEachIndexed { index, trackId ->
                podcastNowPlayingDao.updateSortOrder(trackId, index)
            }
        }
    }

    suspend fun resetNowPlayingOrderByDownloadTime() {
        nowPlayingMutex.withLock {
            val sorted = podcastNowPlayingDao.getNowPlayingItems()
                .sortedWith(compareBy<PodcastNowPlayingItemRow>({ it.downloadedAt }, { it.trackId }))
            sorted.forEachIndexed { index, row ->
                podcastNowPlayingDao.updateSortOrder(row.trackId, index)
            }
        }
    }

    /**
     * Deletes an episode from the "Now Playing" queue while archiving it and deleting
     * its downloaded audio file (and cancelling any in-flight download).
     */
    suspend fun removeFromNowPlaying(trackId: String): PodcastArchiveResult {
        val track = trackDao.getTrackById(trackId)
        return if (track != null) {
            setEpisodeArchived(track.bookId, trackId, archived = true)
        } else {
            nowPlayingMutex.withLock {
                podcastNowPlayingDao.removeByTrackId(trackId)
            }
            PodcastArchiveResult(updatedCount = 0, deletedDownloadCount = 0)
        }
    }

    suspend fun markPodcastViewed(bookId: String) {
        podcastFeedDao.updateHasUnseenEpisodes(bookId, false)
    }

    suspend fun getFeed(bookId: String): PodcastFeed? =
        podcastFeedDao.getFeedByBookId(bookId)?.toDomain()

    suspend fun addPodcastByUrl(
        rawFeedUrl: String,
        username: String? = null,
        password: String? = null
    ): Result<Book> = runCatching {
        val normalizedUrl = PodcastAuthHeader.normalizeFeedUrl(rawFeedUrl)
        require(normalizedUrl.isNotBlank()) { "Please enter an RSS feed URL" }

        val cleanUser = username?.trim()?.takeIf { it.isNotBlank() }
        val cleanPass = password?.takeIf { it.isNotEmpty() }

        val parsed = podcastApiClient.fetchFeed(
            feedUrl = normalizedUrl,
            username = cleanUser,
            password = cleanPass
        )
        val book = upsertParsedPodcast(
            feedUrl = normalizedUrl,
            username = cleanUser,
            password = cleanPass,
            parsed = parsed
        )
        applyAutoDownloads(book.id)
        book
    }

    suspend fun importFromOpmlOrUrls(
        content: String,
        defaultUsername: String? = null,
        defaultPassword: String? = null
    ): PodcastImportResult {
        val entries = OpmlParser.parse(content)
        if (entries.isEmpty()) {
            return PodcastImportResult(
                importedCount = 0,
                failedCount = 0,
                totalDiscovered = 0,
                errors = listOf("No podcast RSS feeds found in the imported file or text.")
            )
        }

        val semaphore = Semaphore(4)
        val outcomes = coroutineScope {
            entries.map { entry ->
                async {
                    semaphore.withPermit {
                        addPodcastByUrl(
                            rawFeedUrl = entry.feedUrl,
                            username = defaultUsername,
                            password = defaultPassword
                        ).fold(
                            onSuccess = { null },
                            onFailure = { err ->
                                "${entry.title ?: entry.feedUrl}: ${err.message ?: "Import failed"}"
                            }
                        )
                    }
                }
            }.awaitAll()
        }

        val errors = outcomes.filterNotNull()
        val importedCount = entries.size - errors.size
        return PodcastImportResult(
            importedCount = importedCount,
            failedCount = errors.size,
            totalDiscovered = entries.size,
            errors = errors
        )
    }

    suspend fun refreshPodcast(bookId: String): Result<Int> = runCatching {
        if (!networkMonitor.isOnline.value) return@runCatching 0
        val feed = podcastFeedDao.getFeedByBookId(bookId)
            ?: throw IllegalStateException("Podcast feed not found")
        val existingIds = trackDao.getTracksForBook(bookId).map { it.id }.toSet()
        val parsed = podcastApiClient.fetchFeed(
            feedUrl = feed.feedUrl,
            username = feed.username,
            password = feed.password
        )
        upsertParsedPodcast(
            feedUrl = feed.feedUrl,
            username = feed.username,
            password = feed.password,
            parsed = parsed
        )
        syncDownloadedEpisodesIntoNowPlaying(bookId)
        applyAutoDownloads(bookId)
        val updatedTracks = trackDao.getTracksForBook(bookId)
        val addedCount = updatedTracks.count { it.id !in existingIds }
        if (addedCount > 0) {
            podcastFeedDao.updateHasUnseenEpisodes(bookId, true)
        }
        addedCount
    }

    suspend fun refreshAllPodcasts(): Result<Int> = runCatching {
        if (!networkMonitor.isOnline.value) return@runCatching 0
        withContext(Dispatchers.Default) {
            val feeds = podcastFeedDao.getAllFeeds()
            if (feeds.isEmpty()) return@withContext 0
            val semaphore = Semaphore(3)
            val counts = coroutineScope {
                feeds.map { feed ->
                    async {
                        semaphore.withPermit {
                            refreshPodcast(feed.bookId).getOrDefault(0)
                        }
                    }
                }.awaitAll()
            }
            counts.sum()
        }
    }

    suspend fun unsubscribePodcast(bookId: String) {
        downloadController.deleteDownload(bookId)
        podcastFeedDao.deleteFeedByBookId(bookId)
        bookDao.deleteBookById(bookId)
    }

    suspend fun setEpisodeArchived(
        bookId: String,
        trackId: String,
        archived: Boolean
    ): PodcastArchiveResult = setEpisodesArchived(bookId, listOf(trackId), archived)

    /**
     * Archives or unarchives one or more podcast episodes in a single batch.
     * Whenever episodes are archived, any downloaded files are deleted and any in-flight
     * downloads for those episodes are cancelled, then auto-download is evaluated once.
     */
    suspend fun setEpisodesArchived(
        bookId: String,
        trackIds: Collection<String>,
        archived: Boolean
    ): PodcastArchiveResult {
        val uniqueIds = trackIds.distinct()
        if (uniqueIds.isEmpty()) return PodcastArchiveResult(0, 0)

        uniqueIds.chunked(500).forEach { chunk ->
            trackDao.updateEpisodesArchived(chunk, archived)
            if (archived) {
                nowPlayingMutex.withLock {
                    podcastNowPlayingDao.removeByTrackIds(chunk)
                }
            }
        }

        var deletedDownloadCount = 0
        if (archived) {
            forgetPlaybackPositions(bookId, uniqueIds.toSet())
            val tracksById = trackDao.getTracksForBook(bookId).associateBy { it.id }
            val activeDownloadStates = downloadController.trackDownloads.value
            for (trackId in uniqueIds) {
                downloadController.cancelTrackDownload(trackId)
                val track = tracksById[trackId]
                val hadLocalFile = track != null && !track.localUri.isNullOrBlank()
                val wasDownloading = activeDownloadStates[trackId]?.status in
                    setOf(DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED)
                if (hadLocalFile || wasDownloading) {
                    downloadController.deleteTrackDownload(bookId, trackId)
                    if (hadLocalFile) {
                        deletedDownloadCount++
                    }
                }
            }
            applyAutoDownloads(bookId)
        } else {
            syncDownloadedEpisodesIntoNowPlaying(bookId)
        }

        return PodcastArchiveResult(
            updatedCount = uniqueIds.size,
            deletedDownloadCount = deletedDownloadCount
        )
    }

    /**
     * Saves the resume position for an episode. Archived episodes are never tracked, so a
     * late position save from the player can't resurrect progress for a deleted episode.
     * Returns `true` if the position was saved, or `false` if the episode is archived or missing.
     */
    suspend fun saveEpisodePosition(trackId: String, positionMs: Long): Boolean {
        val track = trackDao.getTrackById(trackId) ?: return false
        if (track.isArchived) return false
        trackDao.updateEpisodePosition(trackId, positionMs.coerceAtLeast(0L))
        return true
    }

    suspend fun isEpisodeArchived(trackId: String): Boolean {
        return trackDao.getTrackById(trackId)?.isArchived == true
    }

    /**
     * Stops tracking playback progress for archived episodes: clears each episode's resume
     * position, clears the show-level resume pointer if it references one of them, and
     * notifies active playback so it removes them from its queue.
     */
    private suspend fun forgetPlaybackPositions(bookId: String, trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        for (trackId in trackIds) {
            trackDao.updateEpisodePosition(trackId, 0L)
        }
        val bookPosition = playbackPositionDao.getPosition(bookId)
        if (bookPosition != null) {
            val referencedTrack = trackDao.getTracksForBook(bookId)
                .firstOrNull { it.trackIndex == bookPosition.trackIndex }
            if (referencedTrack == null || referencedTrack.id in trackIds) {
                playbackPositionDao.deletePosition(bookId)
            }
        }
        _archivedEpisodeIds.tryEmit(trackIds)
    }

    /**
     * Called when a podcast episode finishes playback (or is manually marked finished):
     * 1. Marks the episode finished and clears its saved resume position.
     * 2. Removes it from the "Now Playing" queue.
     * 3. Archives the episode from the active RSS episode list.
     * 4. Cancels any in-flight download and permanently deletes its local file.
     * 5. Triggers auto-download so the next unarchived episode(s) up to the configured cap (1..5) download.
     */
    suspend fun handleEpisodeFinished(bookId: String, trackId: String) {
        trackDao.updateEpisodeFinished(trackId, true)
        nowPlayingMutex.withLock {
            podcastNowPlayingDao.removeByTrackId(trackId)
        }
        trackDao.updateEpisodeArchived(trackId, true)
        forgetPlaybackPositions(bookId, setOf(trackId))
        downloadController.cancelTrackDownload(trackId)
        val track = trackDao.getTrackById(trackId)
        if (track != null && !track.localUri.isNullOrBlank()) {
            downloadController.deleteTrackDownload(bookId, trackId)
        }
        applyAutoDownloads(bookId)
    }

    suspend fun applyAutoDownloads(bookId: String) {
        if (!networkMonitor.isOnline.value) return
        val prefs = preferencesRepository.preferences.first()
        val episodes = trackDao.getTracksForBook(bookId).map { it.toDomain() }
        val toDownload = PodcastAutoDownloadPlanner.selectEpisodesToDownload(
            episodes = episodes,
            autoDownloadEnabled = prefs.podcastAutoDownloadEnabled,
            autoDownloadCount = prefs.podcastAutoDownloadCount
        )
        for (episode in toDownload) {
            downloadController.enqueueTrackDownload(bookId, episode.id)
        }
    }

    suspend fun applyAutoDownloadsForAllPodcasts() {
        if (!networkMonitor.isOnline.value) return
        for (feed in podcastFeedDao.getAllFeeds()) {
            applyAutoDownloads(feed.bookId)
        }
    }

    /**
     * Resolves and caches intra-episode chapters for a single podcast episode using a
     * prioritized multi-source pipeline:
     * 1. Already-cached authoritative chapters (Podlove / Podcasting 2.0 JSON / MP4 / ID3v2)
     * 2. Podcasting 2.0 JSON Chapters (`<podcast:chapters url="..." />`)
     * 3. Embedded MP4/M4A/M4V/MOV chapters (`chpl` or QuickTime `chap`) from local file or HTTP Range
     * 4. Embedded ID3v2.3 / ID3v2.4 `CHAP` frames in MP3 from local file or HTTP Range
     * 5. Show-notes timestamp fallback (if not already present)
     */
    suspend fun resolveAndCacheEpisodeChapters(
        bookId: String,
        trackId: String
    ): List<Chapter> = withContext(Dispatchers.Default) {
        val track = trackDao.getTrackById(trackId) ?: return@withContext emptyList()
        if (track.bookId != bookId) return@withContext emptyList()

        val existing = chapterDao.getChaptersForTrack(bookId, track.trackIndex)
        if (existing.any { isAuthoritativePodcastChapterId(it.id) }) {
            return@withContext existing.map { it.toDomain() }
        }

        val feed = podcastFeedDao.getFeedByBookId(bookId)
        val isOnline = networkMonitor.isOnline.value

        var resolved: List<ParsedChapter> = emptyList()

        // 1. Podcasting 2.0 JSON Chapters URL
        if (isOnline && !track.chaptersUrl.isNullOrBlank()) {
            resolved = podcastApiClient.fetchChaptersJson(
                chaptersUrl = track.chaptersUrl,
                username = feed?.username,
                password = feed?.password
            )
        }

        // 2. Embedded MP4/M4A/M4V/MOV chapters (local file first, else HTTP Range)
        if (resolved.isEmpty() && isMp4LikeTrack(track)) {
            resolved = parseMp4ChaptersForTrack(
                track = track,
                username = feed?.username,
                password = feed?.password,
                isOnline = isOnline
            )
        }

        // 3. Embedded ID3v2 CHAP frames in MP3 (local file first, else HTTP Range)
        if (resolved.isEmpty() && isMp3LikeTrack(track)) {
            resolved = parseId3ChaptersForTrack(
                track = track,
                username = feed?.username,
                password = feed?.password,
                isOnline = isOnline
            )
        }

        if (resolved.isNotEmpty()) {
            val entities = buildTrackChapterEntities(
                bookId = bookId,
                track = track,
                parsed = resolved,
                idMarker = PODCAST_CHAPTER_ID_MARKER
            )
            chapterResolveMutex.withLock {
                chapterDao.deleteChaptersForTrack(bookId, track.trackIndex)
                chapterDao.upsertChapters(entities)
            }
            return@withContext entities.map { it.toDomain() }
        }

        // Keep existing show-notes chapters if already parsed from full RSS HTML
        if (existing.size > 1) {
            return@withContext existing.map { it.toDomain() }
        }

        // 4. Show-notes timestamp fallback from stored description
        val descChapters = PodcastChapterParser.parseDescriptionTimestamps(track.description)
        if (descChapters.isNotEmpty()) {
            val entities = buildTrackChapterEntities(
                bookId = bookId,
                track = track,
                parsed = descChapters,
                idMarker = PODCAST_DESC_CHAPTER_ID_MARKER
            )
            chapterResolveMutex.withLock {
                chapterDao.deleteChaptersForTrack(bookId, track.trackIndex)
                chapterDao.upsertChapters(entities)
            }
            return@withContext entities.map { it.toDomain() }
        }

        existing.map { it.toDomain() }
    }

    private fun isMp4LikeTrack(track: TrackEntity): Boolean {
        val ext = track.container?.lowercase()
        if (ext in MP4_CONTAINERS) return true
        val probe = (track.localUri ?: track.streamUrl)?.substringBefore('?')?.lowercase().orEmpty()
        return MP4_CONTAINERS.any { probe.endsWith(".$it") }
    }

    private fun isMp3LikeTrack(track: TrackEntity): Boolean {
        val ext = track.container?.lowercase()
        if (ext == "mp3") return true
        val probe = (track.localUri ?: track.streamUrl)?.substringBefore('?')?.lowercase().orEmpty()
        return probe.endsWith(".mp3")
    }

    private suspend fun parseMp4ChaptersForTrack(
        track: TrackEntity,
        username: String?,
        password: String?,
        isOnline: Boolean
    ): List<ParsedChapter> {
        val localUri = track.localUri?.takeIf { it.isNotBlank() }
        if (localUri != null) {
            val head = runCatching {
                localFileByteReader.readHeaderBytes(localUri, MP4_PROBE_CHUNK_BYTES)
            }.getOrNull()
            val headChapters = if (head != null) {
                Mp4ChapterParser.parseFromBytes(head, baseFileOffset = 0L)
            } else {
                emptyList()
            }
            if (headChapters.isNotEmpty()) return headChapters

            val tailPair = runCatching {
                localFileByteReader.readTailBytes(localUri, MP4_PROBE_CHUNK_BYTES)
            }.getOrNull()
            if (tailPair != null) {
                val tailBytes = tailPair.first
                val tailStartOffset = tailPair.second
                val moovOffset = Mp4ChapterParser.findMoovOffset(tailBytes)
                if (moovOffset >= 0) {
                    val slice = tailBytes.copyOfRange(moovOffset, tailBytes.size)
                    val tailChapters = Mp4ChapterParser.parseFromBytes(slice, baseFileOffset = tailStartOffset + moovOffset)
                    if (tailChapters.isNotEmpty()) return tailChapters
                }
            }
            return emptyList()
        }

        if (!isOnline || track.streamUrl.isNullOrBlank()) return emptyList()
        val headResult = podcastApiClient.fetchRangeBytes(
            url = track.streamUrl,
            startByte = 0L,
            endByte = MP4_PROBE_CHUNK_BYTES.toLong() - 1L,
            username = username,
            password = password
        ) ?: return emptyList()

        val headChapters = Mp4ChapterParser.parseFromBytes(headResult.first, baseFileOffset = 0L)
        if (headChapters.isNotEmpty()) return headChapters

        val totalSize = headResult.second ?: return emptyList()
        if (totalSize <= MP4_PROBE_CHUNK_BYTES.toLong()) return emptyList()

        val tailStart = (totalSize - MP4_PROBE_CHUNK_BYTES.toLong()).coerceAtLeast(0L)
        val tailResult = podcastApiClient.fetchRangeBytes(
            url = track.streamUrl,
            startByte = tailStart,
            endByte = totalSize - 1L,
            username = username,
            password = password
        ) ?: return emptyList()

        val moovOffset = Mp4ChapterParser.findMoovOffset(tailResult.first)
        if (moovOffset < 0) return emptyList()
        val moovSlice = tailResult.first.copyOfRange(moovOffset, tailResult.first.size)
        return Mp4ChapterParser.parseFromBytes(moovSlice, baseFileOffset = tailStart + moovOffset)
    }

    private suspend fun parseId3ChaptersForTrack(
        track: TrackEntity,
        username: String?,
        password: String?,
        isOnline: Boolean
    ): List<ParsedChapter> {
        val localUri = track.localUri?.takeIf { it.isNotBlank() }
        if (localUri != null) {
            val head = runCatching {
                localFileByteReader.readHeaderBytes(localUri, ID3_LOCAL_PROBE_BYTES)
            }.getOrNull() ?: return emptyList()
            return Id3ChapterParser.parseFromBytes(head)
        }

        if (!isOnline || track.streamUrl.isNullOrBlank()) return emptyList()
        val headResult = podcastApiClient.fetchRangeBytes(
            url = track.streamUrl,
            startByte = 0L,
            endByte = ID3_REMOTE_PROBE_BYTES.toLong() - 1L,
            username = username,
            password = password
        ) ?: return emptyList()
        return Id3ChapterParser.parseFromBytes(headResult.first)
    }

    private fun buildTrackChapterEntities(
        bookId: String,
        track: TrackEntity,
        parsed: List<ParsedChapter>,
        idMarker: String
    ): List<ChapterEntity> = parsed.mapIndexed { cIdx, ch ->
        ChapterEntity(
            id = "$bookId$idMarker${track.id}-$cIdx",
            bookId = bookId,
            trackIndex = track.trackIndex,
            chapterIndex = cIdx,
            title = ch.title,
            startOffsetMs = ch.startTimeMs,
            endOffsetMs = parsed.getOrNull(cIdx + 1)?.startTimeMs
                ?: track.durationMs.takeIf { it > 0L }
        )
    }

    private suspend fun upsertParsedPodcast(
        feedUrl: String,
        username: String?,
        password: String?,
        parsed: ParsedPodcastFeed
    ): Book = withContext(Dispatchers.Default) {
        val now = currentEpochMillis()
        val existingFeed = podcastFeedDao.getFeedByUrl(feedUrl)
        val bookId = existingFeed?.bookId ?: "podcast-${fnv1a64Hex(feedUrl.lowercase())}"
        val existingBook = bookDao.getBookById(bookId)
        val existingTracks = trackDao.getTracksForBook(bookId)
        val existingChaptersByTrackIndex = chapterDao.getChaptersForBook(bookId).groupBy { it.trackIndex }
        val existingResolvedChaptersByTrackId = mutableMapOf<String, List<ChapterEntity>>()
        for (existingTrack in existingTracks) {
            val trackChapters = existingChaptersByTrackIndex[existingTrack.trackIndex].orEmpty()
            if (isIntraEpisodePodcastChapters(trackChapters)) {
                existingResolvedChaptersByTrackId[existingTrack.id] = trackChapters
            }
        }

        val existingByGuid = existingTracks
            .filter { !it.guid.isNullOrBlank() }
            .associateBy { it.guid!! }
        val existingByUrl = existingTracks
            .filter { !it.streamUrl.isNullOrBlank() }
            .associateBy { it.streamUrl!! }

        val trackEntities = parsed.episodes.mapIndexed { index, ep ->
            val prior = existingByGuid[ep.guid] ?: existingByUrl[ep.audioUrl]
            val trackId = prior?.id ?: "$bookId:ep:${fnv1a64Hex(ep.guid.ifBlank { ep.audioUrl })}"
            TrackEntity(
                id = trackId,
                bookId = bookId,
                trackIndex = index,
                title = ep.title,
                durationMs = ep.durationMs.takeIf { it > 0L } ?: (prior?.durationMs ?: 0L),
                streamUrl = ep.audioUrl,
                localUri = prior?.localUri,
                container = ep.container,
                guid = ep.guid,
                publishedAt = ep.publishedAtMs.takeIf { it > 0L } ?: (prior?.publishedAt ?: 0L),
                description = ep.description ?: prior?.description,
                isArchived = prior?.isArchived ?: false,
                isFinished = prior?.isFinished ?: false,
                positionMs = prior?.positionMs ?: 0L,
                chaptersUrl = ep.chaptersUrl ?: prior?.chaptersUrl
            )
        }

        val chapterEntities = mutableListOf<ChapterEntity>()
        trackEntities.forEachIndexed { index, track ->
            val ep = parsed.episodes[index]
            val cachedChapters = existingResolvedChaptersByTrackId[track.id]
            val cachedHasAuthoritative = cachedChapters?.any { isAuthoritativePodcastChapterId(it.id) } == true

            when {
                // 1. Fresh authoritative Podlove inline chapters from RSS
                ep.inlineChapters.isNotEmpty() && !ep.inlineChaptersFromDescription -> {
                    chapterEntities.addAll(
                        buildTrackChapterEntities(
                            bookId = bookId,
                            track = track,
                            parsed = ep.inlineChapters,
                            idMarker = PODCAST_CHAPTER_ID_MARKER
                        )
                    )
                }
                // 2. Preserve previously cached authoritative chapters (Podcasting 2.0 JSON / MP4 / ID3)
                cachedHasAuthoritative && cachedChapters.isNotEmpty() -> {
                    cachedChapters.forEachIndexed { cIdx, ch ->
                        chapterEntities.add(
                            ch.copy(
                                trackIndex = index,
                                chapterIndex = cIdx
                            )
                        )
                    }
                }
                // 3. Fresh show-notes timestamp chapters from RSS
                ep.inlineChapters.isNotEmpty() -> {
                    chapterEntities.addAll(
                        buildTrackChapterEntities(
                            bookId = bookId,
                            track = track,
                            parsed = ep.inlineChapters,
                            idMarker = PODCAST_DESC_CHAPTER_ID_MARKER
                        )
                    )
                }
                // 4. Preserve previously cached multi-chapter fallback
                !cachedChapters.isNullOrEmpty() -> {
                    cachedChapters.forEachIndexed { cIdx, ch ->
                        chapterEntities.add(
                            ch.copy(
                                trackIndex = index,
                                chapterIndex = cIdx
                            )
                        )
                    }
                }
                // 5. Default single episode chapter entry
                else -> {
                    chapterEntities.add(
                        ChapterEntity(
                            id = "$bookId-ch-$index",
                            bookId = bookId,
                            trackIndex = index,
                            chapterIndex = 0,
                            title = track.title,
                            startOffsetMs = 0L,
                            endOffsetMs = track.durationMs.takeIf { it > 0L }
                        )
                    )
                }
            }
        }

        val hasDownloadedTracks = trackEntities.any { !it.localUri.isNullOrBlank() }
        val totalDurationMs = trackEntities.sumOf { it.durationMs.coerceAtLeast(0L) }
        val bookEntity = BookEntity(
            id = bookId,
            source = BookSource.PODCAST.name,
            title = parsed.title,
            sortTitle = SortKey.compute(parsed.title),
            author = parsed.author,
            thumbUrl = parsed.artworkUrl ?: existingBook?.thumbUrl,
            cachedThumbPath = existingBook?.cachedThumbPath,
            ratingKey = feedUrl,
            totalDurationMs = totalDurationMs,
            isDownloaded = hasDownloadedTracks || (existingBook?.isDownloaded ?: false),
            downloadFolderPath = existingBook?.downloadFolderPath,
            addedAt = existingBook?.addedAt ?: now,
            librarySectionKey = null,
            librarySectionTitle = "Podcasts"
        )

        bookDao.upsertBook(bookEntity)
        podcastFeedDao.upsertFeed(
            PodcastFeedEntity(
                bookId = bookId,
                feedUrl = feedUrl,
                username = username,
                password = password,
                description = parsed.description ?: existingFeed?.description,
                lastSyncedAt = now,
                lastDownloadedAt = existingFeed?.lastDownloadedAt ?: 0L,
                hasUnseenEpisodes = existingFeed?.hasUnseenEpisodes ?: false
            )
        )
        trackDao.deleteTracksForBook(bookId)
        if (trackEntities.isNotEmpty()) {
            trackDao.upsertTracks(trackEntities)
        }
        chapterDao.deleteChaptersForBook(bookId)
        if (chapterEntities.isNotEmpty()) {
            chapterDao.upsertChapters(chapterEntities)
        }

        bookEntity.toDomain()
    }

    private fun fnv1a64Hex(input: String): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL
        val prime = 0x100000001b3L
        for (byte in input.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xffL)
            hash *= prime
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }
}
