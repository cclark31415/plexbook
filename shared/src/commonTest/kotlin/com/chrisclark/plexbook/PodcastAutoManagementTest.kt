package com.chrisclark.plexbook

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.chrisclark.plexbook.data.local.BookDao
import com.chrisclark.plexbook.data.local.BookEntity
import com.chrisclark.plexbook.data.local.BookWithProgressEntity
import com.chrisclark.plexbook.data.local.ChapterDao
import com.chrisclark.plexbook.data.local.ChapterEntity
import com.chrisclark.plexbook.data.local.PlaybackPositionDao
import com.chrisclark.plexbook.data.local.PlaybackPositionEntity
import com.chrisclark.plexbook.data.local.PodcastFeedDao
import com.chrisclark.plexbook.data.local.PodcastFeedEntity
import com.chrisclark.plexbook.data.local.PodcastNowPlayingDao
import com.chrisclark.plexbook.data.local.PodcastNowPlayingEntity
import com.chrisclark.plexbook.data.local.PodcastNowPlayingItemRow
import com.chrisclark.plexbook.data.local.PodcastTileMetaRow
import com.chrisclark.plexbook.data.local.TrackDao
import com.chrisclark.plexbook.data.local.TrackEntity
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PodcastApiClient
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.PodcastTileMeta
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.repository.PodcastAutoDownloadPlanner
import com.chrisclark.plexbook.domain.repository.PodcastNowPlayingReorder
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.ui.library.sortPodcastsByMostRecentlyDownloaded
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.NetworkMonitor
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastAutoManagementTest {

    private fun episode(
        index: Int,
        localUri: String? = null,
        isArchived: Boolean = false,
        isFinished: Boolean = false
    ) = Track(
        id = "pod:ep:$index",
        bookId = "podcast-1",
        trackIndex = index,
        title = "Episode $index",
        durationMs = 1_800_000L,
        streamUrl = "https://example.com/ep$index.mp3",
        localUri = localUri,
        container = "mp3",
        guid = "guid-$index",
        isArchived = isArchived,
        isFinished = isFinished
    )

    private fun trackEntity(
        index: Int,
        localUri: String? = null,
        isArchived: Boolean = false,
        isFinished: Boolean = false
    ) = TrackEntity(
        id = "pod:ep:$index",
        bookId = "podcast-1",
        trackIndex = index,
        title = "Episode $index",
        durationMs = 1_800_000L,
        streamUrl = "https://example.com/ep$index.mp3",
        localUri = localUri,
        container = "mp3",
        guid = "guid-$index",
        publishedAt = 1_700_000_000_000L - index * 86_400_000L,
        description = null,
        isArchived = isArchived,
        isFinished = isFinished,
        positionMs = 0L
    )

    private class FakeDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class FakeTrackDao(initial: List<TrackEntity>) : TrackDao {
        private val tracks = MutableStateFlow(initial)

        override suspend fun getTracksForBook(bookId: String): List<TrackEntity> =
            tracks.value.filter { it.bookId == bookId }.sortedBy { it.trackIndex }

        override fun observeTracksForBook(bookId: String): Flow<List<TrackEntity>> =
            tracks.map { list -> list.filter { it.bookId == bookId }.sortedBy { it.trackIndex } }

        override suspend fun getTrackById(trackId: String): TrackEntity? =
            tracks.value.firstOrNull { it.id == trackId }

        override suspend fun upsertTracks(tracks: List<TrackEntity>) {
            val byId = this.tracks.value.associateBy { it.id }.toMutableMap()
            tracks.forEach { byId[it.id] = it }
            this.tracks.value = byId.values.toList()
        }

        override suspend fun deleteTracksForBook(bookId: String) {
            tracks.value = tracks.value.filterNot { it.bookId == bookId }
        }

        override suspend fun updateLocalUri(trackId: String, localUri: String?) {
            tracks.value = tracks.value.map { if (it.id == trackId) it.copy(localUri = localUri) else it }
        }

        override suspend fun clearLocalUrisForBook(bookId: String) {
            tracks.value = tracks.value.map { if (it.bookId == bookId) it.copy(localUri = null) else it }
        }

        override suspend fun updateEpisodeArchived(trackId: String, archived: Boolean) {
            tracks.value = tracks.value.map { if (it.id == trackId) it.copy(isArchived = archived) else it }
        }

        override suspend fun updateEpisodesArchived(trackIds: List<String>, archived: Boolean) {
            val idSet = trackIds.toSet()
            tracks.value = tracks.value.map { if (it.id in idSet) it.copy(isArchived = archived) else it }
        }

        override suspend fun updateEpisodeFinished(trackId: String, finished: Boolean) {
            tracks.value = tracks.value.map { if (it.id == trackId) it.copy(isFinished = finished) else it }
        }

        override suspend fun updateEpisodePosition(trackId: String, positionMs: Long) {
            tracks.value = tracks.value.map { if (it.id == trackId) it.copy(positionMs = positionMs) else it }
        }

        override suspend fun getAllDownloadedTracks(): List<TrackEntity> =
            tracks.value.filter { !it.localUri.isNullOrBlank() }

        override fun observeDownloadedPlaylistTracks(): Flow<List<TrackEntity>> =
            tracks.map { list -> list.filter { it.bookId.startsWith("plex-playlist-") && !it.localUri.isNullOrBlank() } }

        override suspend fun getDownloadedPlaylistTracks(): List<TrackEntity> =
            tracks.value.filter { it.bookId.startsWith("plex-playlist-") && !it.localUri.isNullOrBlank() }

        override suspend fun countTracksUsingLocalUri(localUri: String): Int =
            tracks.value.count { it.localUri == localUri }
    }

    private class FakeDownloadController(
        private val trackDao: FakeTrackDao,
        initialTrackDownloads: Map<String, DownloadProgress> = emptyMap()
    ) : DownloadController {
        override val downloads: StateFlow<Map<String, DownloadProgress>> = MutableStateFlow(emptyMap())
        private val _trackDownloads = MutableStateFlow(initialTrackDownloads)
        override val trackDownloads: StateFlow<Map<String, DownloadProgress>> = _trackDownloads

        val enqueuedTrackIds = mutableListOf<String>()
        val cancelledTrackIds = mutableListOf<String>()
        val deletedTrackIds = mutableListOf<String>()

        override fun enqueueDownload(bookId: String) = Unit
        override fun enqueueTrackDownload(bookId: String, trackId: String) {
            enqueuedTrackIds += trackId
        }
        override fun cancelDownload(bookId: String) = Unit
        override fun cancelTrackDownload(trackId: String) {
            cancelledTrackIds += trackId
            _trackDownloads.value = _trackDownloads.value - trackId
        }
        override suspend fun deleteDownload(bookId: String) = Unit
        override suspend fun deleteTrackDownload(bookId: String, trackId: String) {
            deletedTrackIds += trackId
            trackDao.updateLocalUri(trackId, null)
            _trackDownloads.value = _trackDownloads.value - trackId
        }
    }

    private class NoopBookDao : BookDao {
        override fun observeAllBooksWithProgress(): Flow<List<BookWithProgressEntity>> = flowOf(emptyList())
        override fun observeBookWithProgress(bookId: String): Flow<BookWithProgressEntity?> = flowOf(null)
        override suspend fun getAllBooks(): List<BookEntity> = emptyList()
        override suspend fun getLocallyAvailableBooks(): List<BookEntity> = emptyList()
        override suspend fun getDownloadedBooks(): List<BookEntity> = emptyList()
        override suspend fun getBookById(bookId: String): BookEntity? = null
        override suspend fun getBooksBySource(source: String): List<BookEntity> = emptyList()
        override suspend fun upsertBook(book: BookEntity) = Unit
        override suspend fun upsertBooks(books: List<BookEntity>) = Unit
        override suspend fun deleteBookById(bookId: String) = Unit
        override suspend fun deleteNonDownloadedPlexBooks() = Unit
        override suspend fun deleteStaleNonDownloadedPlexBooks(keepIds: List<String>) = Unit
        override suspend fun updateDownloadState(bookId: String, isDownloaded: Boolean, folderPath: String?, cachedThumbPath: String?) = Unit
        override suspend fun updateTotalDuration(bookId: String, totalDurationMs: Long) = Unit
        override suspend fun getContinueListeningBooks(): List<BookEntity> = emptyList()
    }

    private class NoopChapterDao : ChapterDao {
        override suspend fun getChaptersForBook(bookId: String): List<ChapterEntity> = emptyList()
        override suspend fun getChaptersForTrack(bookId: String, trackIndex: Int): List<ChapterEntity> = emptyList()
        override fun observeChaptersForBook(bookId: String): Flow<List<ChapterEntity>> = flowOf(emptyList())
        override suspend fun upsertChapters(chapters: List<ChapterEntity>) = Unit
        override suspend fun deleteChaptersForBook(bookId: String) = Unit
        override suspend fun deleteChaptersForTrack(bookId: String, trackIndex: Int) = Unit
    }

    private class NoopPodcastFeedDao : PodcastFeedDao {
        override suspend fun getAllFeeds(): List<PodcastFeedEntity> = emptyList()
        override fun observeAllFeeds(): Flow<List<PodcastFeedEntity>> = flowOf(emptyList())
        override fun observePodcastTileMeta(): Flow<List<PodcastTileMetaRow>> = flowOf(emptyList())
        override suspend fun getFeedByBookId(bookId: String): PodcastFeedEntity? = null
        override fun observeFeedByBookId(bookId: String): Flow<PodcastFeedEntity?> = flowOf(null)
        override suspend fun getFeedByUrl(feedUrl: String): PodcastFeedEntity? = null
        override suspend fun upsertFeed(feed: PodcastFeedEntity) = Unit
        override suspend fun updateLastDownloadedAt(bookId: String, downloadedAt: Long) = Unit
        override suspend fun updateHasUnseenEpisodes(bookId: String, hasUnseen: Boolean) = Unit
        override suspend fun deleteFeedByBookId(bookId: String) = Unit
    }

    private class FakePodcastNowPlayingDao(
        private val trackDao: FakeTrackDao
    ) : PodcastNowPlayingDao {
        private val entries = MutableStateFlow<List<PodcastNowPlayingEntity>>(emptyList())

        private suspend fun toRows(list: List<PodcastNowPlayingEntity>): List<PodcastNowPlayingItemRow> {
            return list
                .sortedWith(compareBy<PodcastNowPlayingEntity>({ it.sortOrder }, { it.downloadedAt }, { it.trackId }))
                .mapNotNull { entry ->
                    val t = trackDao.getTrackById(entry.trackId) ?: return@mapNotNull null
                    if (t.isArchived || t.isFinished) return@mapNotNull null
                    PodcastNowPlayingItemRow(
                        trackId = entry.trackId,
                        bookId = entry.bookId,
                        downloadedAt = entry.downloadedAt,
                        sortOrder = entry.sortOrder,
                        trackIndex = t.trackIndex,
                        episodeTitle = t.title,
                        durationMs = t.durationMs,
                        streamUrl = t.streamUrl,
                        localUri = t.localUri,
                        container = t.container,
                        publishedAt = t.publishedAt,
                        description = t.description,
                        positionMs = t.positionMs,
                        podcastTitle = "Show ${entry.bookId}",
                        podcastAuthor = "Host",
                        podcastThumbUrl = null,
                        podcastCachedThumbPath = null
                    )
                }
        }

        override fun observeNowPlayingItems(): Flow<List<PodcastNowPlayingItemRow>> =
            entries.map { toRows(it) }

        override suspend fun getNowPlayingItems(): List<PodcastNowPlayingItemRow> =
            toRows(entries.value)

        override suspend fun getMaxSortOrder(): Int? =
            entries.value.maxOfOrNull { it.sortOrder }

        override suspend fun exists(trackId: String): Boolean =
            entries.value.any { it.trackId == trackId }

        override suspend fun upsert(entry: PodcastNowPlayingEntity) {
            entries.value = entries.value.filterNot { it.trackId == entry.trackId } + entry
        }

        override suspend fun upsertAll(entries: List<PodcastNowPlayingEntity>) {
            val ids = entries.map { it.trackId }.toSet()
            this.entries.value = this.entries.value.filterNot { it.trackId in ids } + entries
        }

        override suspend fun updateSortOrder(trackId: String, sortOrder: Int) {
            entries.value = entries.value.map {
                if (it.trackId == trackId) it.copy(sortOrder = sortOrder) else it
            }
        }

        override suspend fun removeByTrackId(trackId: String) {
            entries.value = entries.value.filterNot { it.trackId == trackId }
        }

        override suspend fun removeByTrackIds(trackIds: List<String>) {
            val idSet = trackIds.toSet()
            entries.value = entries.value.filterNot { it.trackId in idSet }
        }

        override suspend fun clearAll() {
            entries.value = emptyList()
        }
    }

    private class FakePlaybackPositionDao : PlaybackPositionDao {
        val positions = mutableMapOf<String, PlaybackPositionEntity>()
        override suspend fun getPosition(bookId: String): PlaybackPositionEntity? = positions[bookId]
        override fun observePosition(bookId: String): Flow<PlaybackPositionEntity?> = flowOf(positions[bookId])
        override suspend fun getMostRecentPosition(): PlaybackPositionEntity? =
            positions.values.maxByOrNull { it.updatedAt }
        override suspend fun upsertPosition(position: PlaybackPositionEntity) {
            positions[position.bookId] = position
        }
        override suspend fun deletePosition(bookId: String) {
            positions.remove(bookId)
        }
    }

    private fun createRepository(
        trackDao: FakeTrackDao,
        downloadController: FakeDownloadController,
        prefsRepo: PreferencesRepository = PreferencesRepository(FakeDataStore()),
        isOnline: Boolean = true,
        nowPlayingDao: PodcastNowPlayingDao = FakePodcastNowPlayingDao(trackDao),
        playbackPositionDao: PlaybackPositionDao = FakePlaybackPositionDao()
    ): PodcastRepository = PodcastRepository(
        bookDao = NoopBookDao(),
        trackDao = trackDao,
        chapterDao = NoopChapterDao(),
        podcastFeedDao = NoopPodcastFeedDao(),
        podcastNowPlayingDao = nowPlayingDao,
        podcastApiClient = PodcastApiClient(HttpClient()),
        preferencesRepository = prefsRepo,
        downloadController = downloadController,
        networkMonitor = object : NetworkMonitor {
            override val isOnline: StateFlow<Boolean> = MutableStateFlow(isOnline)
        },
        localFileByteReader = object : LocalFileByteReader {
            override suspend fun readHeaderBytes(uri: String, maxBytes: Int): ByteArray? = null
            override suspend fun readTailBytes(uri: String, maxBytes: Int): Pair<ByteArray, Long>? = null
        },
        playbackPositionDao = playbackPositionDao
    )

    @Test
    fun archivingEpisodeStopsTrackingItsPlaybackPosition() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "file:///ep0.mp3").copy(positionMs = 600_000L),
                trackEntity(1, localUri = "file:///ep1.mp3").copy(positionMs = 120_000L)
            )
        )
        val downloadController = FakeDownloadController(trackDao)
        val positionDao = FakePlaybackPositionDao()
        positionDao.upsertPosition(
            PlaybackPositionEntity(
                bookId = "podcast-1",
                trackIndex = 0,
                positionMs = 600_000L,
                percent = 0.3f,
                finished = false,
                updatedAt = 1L
            )
        )
        val repo = createRepository(trackDao, downloadController, playbackPositionDao = positionDao)

        repo.setEpisodeArchived("podcast-1", "pod:ep:0", archived = true)

        val archived = trackDao.getTrackById("pod:ep:0")!!
        assertTrue(archived.isArchived)
        assertEquals(0L, archived.positionMs)
        assertNull(archived.localUri)
        assertNull(positionDao.getPosition("podcast-1"))
        // Other episodes keep their progress.
        assertEquals(120_000L, trackDao.getTrackById("pod:ep:1")!!.positionMs)

        // Late position writes from the player are ignored for archived episodes.
        assertFalse(repo.saveEpisodePosition("pod:ep:0", 900_000L))
        assertEquals(0L, trackDao.getTrackById("pod:ep:0")!!.positionMs)
        assertTrue(repo.isEpisodeArchived("pod:ep:0"))
        assertFalse(repo.isEpisodeArchived("pod:ep:1"))
    }

    @Test
    fun autoDownloadRespectsEnabledToggleAnd1To5Limit() {
        val episodes = (0..7).map { episode(it) }

        assertTrue(
            PodcastAutoDownloadPlanner.selectEpisodesToDownload(
                episodes = episodes,
                autoDownloadEnabled = false,
                autoDownloadCount = 3
            ).isEmpty()
        )

        // Limit of 1
        assertEquals(
            listOf("pod:ep:0"),
            PodcastAutoDownloadPlanner.selectEpisodesToDownload(episodes, true, 1).map { it.id }
        )

        // Limit of 5
        assertEquals(
            listOf("pod:ep:0", "pod:ep:1", "pod:ep:2", "pod:ep:3", "pod:ep:4"),
            PodcastAutoDownloadPlanner.selectEpisodesToDownload(episodes, true, 5).map { it.id }
        )

        // Values above 5 are clamped to 5; values below 1 are clamped to 1
        assertEquals(
            5,
            PodcastAutoDownloadPlanner.selectEpisodesToDownload(episodes, true, 12).size
        )
        assertEquals(
            1,
            PodcastAutoDownloadPlanner.selectEpisodesToDownload(episodes, true, 0).size
        )
    }

    @Test
    fun autoDownloadSkipsArchivedFinishedAndAlreadyDownloadedEpisodes() {
        val episodes = listOf(
            episode(0, isArchived = true),
            episode(1, isFinished = true),
            episode(2, localUri = "/data/ep2.mp3"), // counts toward top-3 active cap, already local
            episode(3), // should download
            episode(4), // should download
            episode(5)  // outside top-3 active cap
        )

        val selected = PodcastAutoDownloadPlanner.selectEpisodesToDownload(
            episodes = episodes,
            autoDownloadEnabled = true,
            autoDownloadCount = 3
        )

        assertEquals(listOf("pod:ep:3", "pod:ep:4"), selected.map { it.id })
    }

    @Test
    fun batchArchivingDeletesDownloadedFilesAndCancelsInFlightDownloads() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/downloads/ep0.mp3"),
                trackEntity(1, localUri = null), // currently downloading
                trackEntity(2, localUri = "/downloads/ep2.mp3"),
                trackEntity(3, localUri = null),
                trackEntity(4, localUri = null)
            )
        )
        val downloadController = FakeDownloadController(
            trackDao = trackDao,
            initialTrackDownloads = mapOf(
                "pod:ep:1" to DownloadProgress(
                    bookId = "pod:ep:1",
                    status = DownloadStatus.DOWNLOADING,
                    progressFraction = 0.4f
                )
            )
        )
        val prefsRepo = PreferencesRepository(FakeDataStore())
        // Even with auto-delete finished disabled, archiving MUST delete downloaded files
        prefsRepo.setPodcastAutoDeleteFinished(false)
        prefsRepo.setPodcastAutoDownloadEnabled(true)
        prefsRepo.setPodcastAutoDownloadCount(1)

        val repo = createRepository(trackDao, downloadController, prefsRepo)

        val result = repo.setEpisodesArchived(
            bookId = "podcast-1",
            trackIds = listOf("pod:ep:0", "pod:ep:1", "pod:ep:2"),
            archived = true
        )

        assertEquals(3, result.updatedCount)
        assertEquals(2, result.deletedDownloadCount)

        // Archived flag set on selected tracks only
        assertTrue(trackDao.getTrackById("pod:ep:0")!!.isArchived)
        assertTrue(trackDao.getTrackById("pod:ep:1")!!.isArchived)
        assertTrue(trackDao.getTrackById("pod:ep:2")!!.isArchived)
        assertFalse(trackDao.getTrackById("pod:ep:3")!!.isArchived)
        assertFalse(trackDao.getTrackById("pod:ep:4")!!.isArchived)

        // Downloaded files removed & in-flight download cancelled
        assertNull(trackDao.getTrackById("pod:ep:0")!!.localUri)
        assertNull(trackDao.getTrackById("pod:ep:2")!!.localUri)
        assertEquals(listOf("pod:ep:0", "pod:ep:1", "pod:ep:2"), downloadController.cancelledTrackIds)
        assertEquals(listOf("pod:ep:0", "pod:ep:1", "pod:ep:2"), downloadController.deletedTrackIds)

        // Auto-download evaluated once after the batch and selected the next active episode
        assertEquals(listOf("pod:ep:3"), downloadController.enqueuedTrackIds)
    }

    @Test
    fun batchUnarchivingRestoresEpisodesWithoutDeletingDownloads() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, isArchived = true),
                trackEntity(1, isArchived = true),
                trackEntity(2, localUri = "/downloads/ep2.mp3", isArchived = false)
            )
        )
        val downloadController = FakeDownloadController(trackDao)
        val repo = createRepository(trackDao, downloadController)

        val result = repo.setEpisodesArchived(
            bookId = "podcast-1",
            trackIds = listOf("pod:ep:0", "pod:ep:1"),
            archived = false
        )

        assertEquals(2, result.updatedCount)
        assertEquals(0, result.deletedDownloadCount)
        assertFalse(trackDao.getTrackById("pod:ep:0")!!.isArchived)
        assertFalse(trackDao.getTrackById("pod:ep:1")!!.isArchived)
        assertTrue(downloadController.deletedTrackIds.isEmpty())
        assertEquals("/downloads/ep2.mp3", trackDao.getTrackById("pod:ep:2")!!.localUri)
    }

    @Test
    fun singleEpisodeArchiveAlwaysDeletesDownloadedFile() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/downloads/ep0.mp3")
            )
        )
        val downloadController = FakeDownloadController(trackDao)
        val prefsRepo = PreferencesRepository(FakeDataStore())
        prefsRepo.setPodcastAutoDeleteFinished(false)
        prefsRepo.setPodcastAutoDownloadEnabled(false)

        val repo = createRepository(trackDao, downloadController, prefsRepo)

        val result = repo.setEpisodeArchived("podcast-1", "pod:ep:0", archived = true)

        assertEquals(1, result.updatedCount)
        assertEquals(1, result.deletedDownloadCount)
        assertTrue(trackDao.getTrackById("pod:ep:0")!!.isArchived)
        assertNull(trackDao.getTrackById("pod:ep:0")!!.localUri)
        assertEquals(listOf("pod:ep:0"), downloadController.deletedTrackIds)
    }

    @Test
    fun podcastsSortByMostRecentlyDownloadedWithNewEpisodeIndicator() {
        fun podcastBook(id: String, title: String, isDownloaded: Boolean) = BookWithProgress(
            book = Book(
                id = id,
                source = BookSource.PODCAST,
                title = title,
                sortTitle = title.lowercase(),
                author = "Host",
                thumbUrl = null,
                cachedThumbPath = null,
                ratingKey = null,
                totalDurationMs = 0L,
                isDownloaded = isDownloaded,
                downloadFolderPath = null,
                addedAt = 0L
            ),
            position = null
        )

        val alpha = podcastBook("p-alpha", "Alpha Show", isDownloaded = false)
        val beta = podcastBook("p-beta", "Beta Show", isDownloaded = true)
        val gamma = podcastBook("p-gamma", "Gamma Show", isDownloaded = true)
        val delta = podcastBook("p-delta", "Delta Show", isDownloaded = true)

        val meta = mapOf(
            "p-alpha" to PodcastTileMeta(
                bookId = "p-alpha",
                lastDownloadedAt = 0L,
                hasUnseenEpisodes = true,
                latestActivePublishedAt = 5_000L,
                downloadedCount = 0
            ),
            "p-beta" to PodcastTileMeta(
                bookId = "p-beta",
                lastDownloadedAt = 1_000L,
                unplayedDownloadedCount = 0,
                downloadedCount = 1
            ),
            "p-gamma" to PodcastTileMeta(
                bookId = "p-gamma",
                lastDownloadedAt = 3_000L,
                unplayedDownloadedCount = 2,
                downloadedCount = 2
            ),
            "p-delta" to PodcastTileMeta(
                bookId = "p-delta",
                lastDownloadedAt = 2_000L,
                unplayedDownloadedCount = 1,
                downloadedCount = 1
            )
        )

        val sorted = sortPodcastsByMostRecentlyDownloaded(
            podcasts = listOf(alpha, beta, gamma, delta),
            tileMetaByBookId = meta
        )

        assertEquals(
            listOf("p-gamma", "p-delta", "p-beta", "p-alpha"),
            sorted.map { it.book.id }
        )

        // New episode indicator: true for unplayed downloaded OR unseen refreshed episodes, false otherwise
        assertTrue(meta["p-gamma"]!!.hasNewEpisode)
        assertTrue(meta["p-delta"]!!.hasNewEpisode)
        assertTrue(meta["p-alpha"]!!.hasNewEpisode)
        assertFalse(meta["p-beta"]!!.hasNewEpisode)
    }

    @Test
    fun nowPlayingQueuesDownloadsOldestFirstAndSupportsDragReorderAndReset() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/dl/ep0.mp3"),
                trackEntity(1, localUri = "/dl/ep1.mp3"),
                trackEntity(2, localUri = "/dl/ep2.mp3")
            )
        )
        val nowPlayingDao = FakePodcastNowPlayingDao(trackDao)
        val repo = createRepository(trackDao, FakeDownloadController(trackDao), nowPlayingDao = nowPlayingDao)

        // Episodes download in order ep0 (t=1000), ep1 (t=2000), ep2 (t=3000)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:0", downloadedAt = 1_000L)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:1", downloadedAt = 2_000L)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:2", downloadedAt = 3_000L)

        // Oldest downloaded is index 0 (next to play)
        assertEquals(
            listOf("pod:ep:0", "pod:ep:1", "pod:ep:2"),
            repo.getNowPlaying().map { it.trackId }
        )

        // User drags ep2 to the front
        repo.reorderNowPlaying(listOf("pod:ep:2", "pod:ep:0", "pod:ep:1"))
        assertEquals(
            listOf("pod:ep:2", "pod:ep:0", "pod:ep:1"),
            repo.getNowPlaying().map { it.trackId }
        )

        // Re-adding an already queued episode must NOT overwrite the user's custom drag position
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:2", downloadedAt = 9_999L)
        assertEquals(
            listOf("pod:ep:2", "pod:ep:0", "pod:ep:1"),
            repo.getNowPlaying().map { it.trackId }
        )

        // Resetting restores oldest-downloaded-first order
        repo.resetNowPlayingOrderByDownloadTime()
        assertEquals(
            listOf("pod:ep:0", "pod:ep:1", "pod:ep:2"),
            repo.getNowPlaying().map { it.trackId }
        )
    }

    @Test
    fun nowPlayingRemovesEpisodesOnArchiveAndFinish() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/dl/ep0.mp3"),
                trackEntity(1, localUri = "/dl/ep1.mp3"),
                trackEntity(2, localUri = "/dl/ep2.mp3")
            )
        )
        val nowPlayingDao = FakePodcastNowPlayingDao(trackDao)
        val prefsRepo = PreferencesRepository(FakeDataStore())
        prefsRepo.setPodcastAutoDownloadEnabled(false)
        val repo = createRepository(
            trackDao = trackDao,
            downloadController = FakeDownloadController(trackDao),
            prefsRepo = prefsRepo,
            nowPlayingDao = nowPlayingDao
        )

        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:0", downloadedAt = 1_000L)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:1", downloadedAt = 2_000L)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:2", downloadedAt = 3_000L)

        // Finishing ep0 removes it from Now Playing
        repo.handleEpisodeFinished("podcast-1", "pod:ep:0")
        assertEquals(
            listOf("pod:ep:1", "pod:ep:2"),
            repo.getNowPlaying().map { it.trackId }
        )

        // Archiving ep1 removes it from Now Playing
        repo.setEpisodeArchived("podcast-1", "pod:ep:1", archived = true)
        assertEquals(
            listOf("pod:ep:2"),
            repo.getNowPlaying().map { it.trackId }
        )
    }

    @Test
    fun removingEpisodeFromNowPlayingArchivesAndDeletesDownload() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/dl/ep0.mp3"),
                trackEntity(1, localUri = "/dl/ep1.mp3")
            )
        )
        val downloadController = FakeDownloadController(trackDao)
        val nowPlayingDao = FakePodcastNowPlayingDao(trackDao)
        val prefsRepo = PreferencesRepository(FakeDataStore())
        prefsRepo.setPodcastAutoDownloadEnabled(false)
        prefsRepo.setPodcastAutoDeleteFinished(false)

        val repo = createRepository(
            trackDao = trackDao,
            downloadController = downloadController,
            prefsRepo = prefsRepo,
            nowPlayingDao = nowPlayingDao
        )

        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:0", downloadedAt = 1_000L)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:1", downloadedAt = 2_000L)

        val result = repo.removeFromNowPlaying("pod:ep:0")

        assertEquals(1, result.updatedCount)
        assertEquals(1, result.deletedDownloadCount)
        assertTrue(trackDao.getTrackById("pod:ep:0")!!.isArchived)
        assertNull(trackDao.getTrackById("pod:ep:0")!!.localUri)
        assertEquals(listOf("pod:ep:0"), downloadController.cancelledTrackIds)
        assertEquals(listOf("pod:ep:0"), downloadController.deletedTrackIds)
        assertEquals(listOf("pod:ep:1"), repo.getNowPlaying().map { it.trackId })
    }

    @Test
    fun nowPlayingReorderHelperMovesItemsSafely() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(listOf("c", "a", "b", "d"), PodcastNowPlayingReorder.moveItem(items, 2, 0))
        assertEquals(listOf("b", "c", "a", "d"), PodcastNowPlayingReorder.moveItem(items, 0, 2))
        assertEquals(items, PodcastNowPlayingReorder.moveItem(items, 1, 1))
        assertEquals(items, PodcastNowPlayingReorder.moveItem(items, -1, 2))
        assertEquals(items, PodcastNowPlayingReorder.moveItem(items, 0, 10))
    }

    @Test
    fun syncDownloadedEpisodesIntoNowPlayingIncludesVideoAndAudioEpisodes() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/dl/ep0.mp3"),
                trackEntity(1, localUri = "/dl/ep1.mp4").copy(
                    container = "mp4",
                    streamUrl = "https://example.com/ep1.mp4"
                ),
                trackEntity(2, localUri = "/dl/ep2.mp4", isArchived = true).copy(container = "mp4"),
                trackEntity(3, localUri = "/dl/ep3.mp3", isFinished = true),
                trackEntity(4, localUri = null)
            )
        )
        val downloadController = FakeDownloadController(trackDao)
        val nowPlayingDao = FakePodcastNowPlayingDao(trackDao)
        val prefsRepo = PreferencesRepository(FakeDataStore())
        val repo = createRepository(
            trackDao = trackDao,
            downloadController = downloadController,
            prefsRepo = prefsRepo,
            nowPlayingDao = nowPlayingDao
        )

        // Pre-seed ep1 so we verify custom order is preserved while missing downloaded ep0 is appended
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:1", downloadedAt = 1_000L)

        val added = repo.syncDownloadedEpisodesIntoNowPlaying(bookId = "podcast-1")
        assertEquals(1, added)

        val queue = repo.getNowPlaying()
        assertEquals(listOf("pod:ep:1", "pod:ep:0"), queue.map { it.trackId })
        assertTrue(queue.first().isVideoMedia)
        assertFalse(queue.last().isVideoMedia)
    }

    @Test
    fun finishingPodcastEpisodeAlwaysArchivesDeletesFileAndRemovesFromNowPlaying() = runTest {
        val trackDao = FakeTrackDao(
            listOf(
                trackEntity(0, localUri = "/dl/ep0.mp4").copy(container = "mp4", positionMs = 1_500_000L),
                trackEntity(1, localUri = "/dl/ep1.mp3")
            )
        )
        val downloadController = FakeDownloadController(trackDao)
        val nowPlayingDao = FakePodcastNowPlayingDao(trackDao)
        val prefsRepo = PreferencesRepository(FakeDataStore())
        prefsRepo.setPodcastAutoArchiveFinished(false)
        prefsRepo.setPodcastAutoDeleteFinished(false)
        prefsRepo.setPodcastAutoDownloadEnabled(false)

        val repo = createRepository(
            trackDao = trackDao,
            downloadController = downloadController,
            prefsRepo = prefsRepo,
            nowPlayingDao = nowPlayingDao
        )

        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:0", downloadedAt = 1_000L)
        repo.addEpisodeToNowPlaying("podcast-1", "pod:ep:1", downloadedAt = 2_000L)

        repo.handleEpisodeFinished("podcast-1", "pod:ep:0")

        val updated = trackDao.getTrackById("pod:ep:0")!!
        assertTrue(updated.isFinished)
        assertTrue(updated.isArchived)
        assertEquals(0L, updated.positionMs)
        assertNull(updated.localUri)
        assertEquals(listOf("pod:ep:0"), downloadController.cancelledTrackIds)
        assertEquals(listOf("pod:ep:0"), downloadController.deletedTrackIds)
        assertEquals(listOf("pod:ep:1"), repo.getNowPlaying().map { it.trackId })
    }
}
