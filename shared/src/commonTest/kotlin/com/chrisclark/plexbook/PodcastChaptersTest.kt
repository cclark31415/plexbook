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
import com.chrisclark.plexbook.data.parser.Id3ChapterParser
import com.chrisclark.plexbook.data.parser.PodcastChapterParser
import com.chrisclark.plexbook.data.parser.PodcastFeedParser
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PodcastApiClient
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.NetworkMonitor
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PodcastChaptersTest {

    @Test
    fun parsesPodcasting20JsonChaptersIncludingTocFilteringAndSorting() {
        val json = """
            {
              "version": "1.2.0",
              "chapters": [
                { "startTime": 1245.5, "title": "Deep Dive: Agentic Models" },
                { "startTime": 0, "title": "Intro" },
                { "startTime": 300, "title": "Sponsor Spot", "toc": false },
                { "startTime": "480", "title": "OpenAI & Google News" }
              ]
            }
        """.trimIndent()

        val chapters = PodcastChapterParser.parsePodcasting20Json(json)
        assertEquals(3, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(0L, chapters[0].startTimeMs)
        assertEquals("OpenAI & Google News", chapters[1].title)
        assertEquals(480_000L, chapters[1].startTimeMs)
        assertEquals("Deep Dive: Agentic Models", chapters[2].title)
        assertEquals(1_245_500L, chapters[2].startTimeMs)
    }

    @Test
    fun feedParserExtractsPodcasting20ChaptersUrlForIntelligentMachinesStyleFeed() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:podcast="https://podcastindex.org/namespace/1.0">
              <channel>
                <title>Intelligent Machines (Club TWiT)</title>
                <itunes:author>TWiT</itunes:author>
                <item>
                  <title>IM 850: Next-Gen Reasoning</title>
                  <guid>im-850</guid>
                  <enclosure url="https://cdn.twit.tv/im0850_h264m_1280x720.mp4" length="123456789" type="video/mp4" />
                  <itunes:duration>1:52:10</itunes:duration>
                  <podcast:chapters url="https://feeds.twit.tv/chapters/im0850.json" type="application/json+chapters" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val feed = PodcastFeedParser.parse(rss)
        assertEquals(1, feed.episodes.size)
        val ep = feed.episodes.first()
        assertEquals("mp4", ep.container)
        assertEquals("https://feeds.twit.tv/chapters/im0850.json", ep.chaptersUrl)
        assertTrue(ep.inlineChapters.isEmpty())
    }

    @Test
    fun feedParserExtractsInlinePodloveSimpleChapters() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:psc="http://podlove.org/simple-chapters">
              <channel>
                <title>Podlove Show</title>
                <item>
                  <title>Episode 1</title>
                  <guid>ep-1</guid>
                  <enclosure url="https://example.com/ep1.mp3" type="audio/mpeg" />
                  <psc:chapters version="1.2">
                    <psc:chapter start="00:00:00.000" title="Welcome &amp; Setup" />
                    <psc:chapter start="00:08:30" title="Main Topic" />
                    <psc:chapter start="01:02:15.500" title="Q&amp;A" />
                  </psc:chapters>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val feed = PodcastFeedParser.parse(rss)
        val ep = feed.episodes.first()
        assertFalse(ep.inlineChaptersFromDescription)
        assertEquals(3, ep.inlineChapters.size)
        assertEquals("Welcome & Setup", ep.inlineChapters[0].title)
        assertEquals(0L, ep.inlineChapters[0].startTimeMs)
        assertEquals("Main Topic", ep.inlineChapters[1].title)
        assertEquals(510_000L, ep.inlineChapters[1].startTimeMs)
        assertEquals("Q&A", ep.inlineChapters[2].title)
        assertEquals(3_735_500L, ep.inlineChapters[2].startTimeMs)
    }

    @Test
    fun feedParserExtractsShowNotesTimestampFallbackWhenNoOtherChaptersPresent() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>Show Notes Cast</title>
                <item>
                  <title>Episode 42</title>
                  <guid>ep-42</guid>
                  <enclosure url="https://example.com/ep42.mp3" type="audio/mpeg" />
                  <description><![CDATA[
                    <p>Topics covered today:</p>
                    <p>00:00 Intro &amp; Headlines<br/>
                    05:30 - Local AI Benchmarks<br/>
                    (1:01:15) Listener Picks</p>
                  ]]></description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val feed = PodcastFeedParser.parse(rss)
        val ep = feed.episodes.first()
        assertTrue(ep.inlineChaptersFromDescription)
        assertEquals(3, ep.inlineChapters.size)
        assertEquals("Intro & Headlines", ep.inlineChapters[0].title)
        assertEquals(0L, ep.inlineChapters[0].startTimeMs)
        assertEquals("Local AI Benchmarks", ep.inlineChapters[1].title)
        assertEquals(330_000L, ep.inlineChapters[1].startTimeMs)
        assertEquals("Listener Picks", ep.inlineChapters[2].title)
        assertEquals(3_675_000L, ep.inlineChapters[2].startTimeMs)
    }

    @Test
    fun descriptionTimestampParserRejectsSingleTimestampFalsePositive() {
        val single = "Join us live at 12:30 PM every Wednesday!"
        assertTrue(PodcastChapterParser.parseDescriptionTimestamps(single).isEmpty())
    }

    @Test
    fun parsesId3v23AndId3v24ChapFramesWithTitles() {
        val id3v23 = buildId3Tag(
            majorVersion = 3,
            chapters = listOf(
                Triple("ch1", 0L, "Opening Segment"),
                Triple("ch2", 420_000L, "AI Hardware Roundup"),
                Triple("ch3", 1_800_000L, "Closing Thoughts")
            )
        )
        val parsedV23 = Id3ChapterParser.parseFromBytes(id3v23)
        assertEquals(3, parsedV23.size)
        assertEquals("Opening Segment", parsedV23[0].title)
        assertEquals(0L, parsedV23[0].startTimeMs)
        assertEquals("AI Hardware Roundup", parsedV23[1].title)
        assertEquals(420_000L, parsedV23[1].startTimeMs)
        assertEquals("Closing Thoughts", parsedV23[2].title)
        assertEquals(1_800_000L, parsedV23[2].startTimeMs)

        val id3v24 = buildId3Tag(
            majorVersion = 4,
            chapters = listOf(
                Triple("c0", 0L, "Cold Open"),
                Triple("c1", 95_000L, "Main Story")
            )
        )
        val parsedV24 = Id3ChapterParser.parseFromBytes(id3v24)
        assertEquals(2, parsedV24.size)
        assertEquals("Cold Open", parsedV24[0].title)
        assertEquals("Main Story", parsedV24[1].title)
        assertEquals(95_000L, parsedV24[1].startTimeMs)
    }

    @Test
    fun chapterTimeCalculatorTracksIntraEpisodePodcastChapters() {
        val chapters = listOf(
            Chapter("p-0", "pod-1", trackIndex = 0, chapterIndex = 0, title = "Intro", startOffsetMs = 0L, endOffsetMs = 300_000L),
            Chapter("p-1", "pod-1", trackIndex = 0, chapterIndex = 1, title = "Segment A", startOffsetMs = 300_000L, endOffsetMs = 900_000L),
            Chapter("p-2", "pod-1", trackIndex = 0, chapterIndex = 2, title = "Segment B", startOffsetMs = 900_000L, endOffsetMs = 1_800_000L),
            Chapter("p-3", "pod-1", trackIndex = 1, chapterIndex = 0, title = "Next Episode", startOffsetMs = 0L, endOffsetMs = 1_200_000L)
        )

        assertEquals(0, ChapterTimeCalculator.findChapterIndex(chapters, trackIndex = 0, positionMs = 10_000L))
        assertEquals(1, ChapterTimeCalculator.findChapterIndex(chapters, trackIndex = 0, positionMs = 450_000L))
        assertEquals(2, ChapterTimeCalculator.findChapterIndex(chapters, trackIndex = 0, positionMs = 900_000L))
        assertEquals(3, ChapterTimeCalculator.findChapterIndex(chapters, trackIndex = 1, positionMs = 5_000L))
    }

    @Test
    fun repositoryResolvesAndCachesLocalId3ChaptersForDownloadedEpisode() = runTest {
        val mp3Bytes = buildId3Tag(
            majorVersion = 3,
            chapters = listOf(
                Triple("c0", 0L, "Welcome"),
                Triple("c1", 600_000L, "Interview")
            )
        )
        val track = TrackEntity(
            id = "pod:ep:1",
            bookId = "pod-1",
            trackIndex = 0,
            title = "Episode 1",
            durationMs = 1_800_000L,
            streamUrl = "https://example.com/ep1.mp3",
            localUri = "/downloads/ep1.mp3",
            container = "mp3"
        )
        val chapterDao = InMemoryChapterDao()
        chapterDao.upsertChapters(
            listOf(
                ChapterEntity(
                    id = "pod-1-ch-0",
                    bookId = "pod-1",
                    trackIndex = 0,
                    chapterIndex = 0,
                    title = "Episode 1",
                    startOffsetMs = 0L,
                    endOffsetMs = 1_800_000L
                )
            )
        )
        val repo = PodcastRepository(
            bookDao = StubBookDao(),
            trackDao = StubTrackDao(listOf(track)),
            chapterDao = chapterDao,
            podcastFeedDao = StubFeedDao(),
            podcastNowPlayingDao = StubNowPlayingDao(),
            podcastApiClient = PodcastApiClient(HttpClient()),
            preferencesRepository = PreferencesRepository(StubDataStore()),
            downloadController = StubDownloadController(),
            networkMonitor = object : NetworkMonitor {
                override val isOnline: StateFlow<Boolean> = MutableStateFlow(false)
            },
            localFileByteReader = object : LocalFileByteReader {
                override suspend fun readHeaderBytes(uri: String, maxBytes: Int): ByteArray = mp3Bytes
                override suspend fun readTailBytes(uri: String, maxBytes: Int): Pair<ByteArray, Long>? = null
            },
            playbackPositionDao = object : PlaybackPositionDao {
                override suspend fun getPosition(bookId: String): PlaybackPositionEntity? = null
                override fun observePosition(bookId: String): Flow<PlaybackPositionEntity?> = flowOf(null)
                override suspend fun getMostRecentPosition(): PlaybackPositionEntity? = null
                override suspend fun upsertPosition(position: PlaybackPositionEntity) = Unit
                override suspend fun deletePosition(bookId: String) = Unit
            }
        )

        val resolved = repo.resolveAndCacheEpisodeChapters("pod-1", "pod:ep:1")
        assertEquals(2, resolved.size)
        assertEquals("Welcome", resolved[0].title)
        assertEquals(0L, resolved[0].startOffsetMs)
        assertEquals(600_000L, resolved[0].endOffsetMs)
        assertEquals("Interview", resolved[1].title)
        assertEquals(600_000L, resolved[1].startOffsetMs)
        assertEquals(1_800_000L, resolved[1].endOffsetMs)
        assertTrue(resolved.all { PodcastRepository.isAuthoritativePodcastChapterId(it.id) })
    }

    // --- Minimal ID3v2 binary builder for deterministic unit tests ---

    private fun buildId3Tag(
        majorVersion: Int,
        chapters: List<Triple<String, Long, String>>
    ): ByteArray {
        val frames = mutableListOf<Byte>()
        for (entry in chapters) {
            val elementId = entry.first
            val startMs = entry.second
            val title = entry.third
            val tit2Payload = byteArrayOf(3) + title.encodeToByteArray() // UTF-8
            val tit2Frame = buildId3Frame("TIT2", tit2Payload, majorVersion)

            val chapPayload = mutableListOf<Byte>()
            chapPayload.addAll(elementId.encodeToByteArray().toList())
            chapPayload.add(0) // null terminator
            chapPayload.addAll(uint32BE(startMs))
            chapPayload.addAll(uint32BE(startMs + 60_000L))
            chapPayload.addAll(uint32BE(0xFFFFFFFFL))
            chapPayload.addAll(uint32BE(0xFFFFFFFFL))
            chapPayload.addAll(tit2Frame.toList())

            frames.addAll(buildId3Frame("CHAP", chapPayload.toByteArray(), majorVersion).toList())
        }

        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            majorVersion.toByte(), 0, 0
        ) + synchsafeInt(frames.size)
        return header + frames.toByteArray()
    }

    private fun buildId3Frame(frameId: String, payload: ByteArray, majorVersion: Int): ByteArray {
        val sizeBytes = if (majorVersion == 4) {
            synchsafeInt(payload.size)
        } else {
            uint32BE(payload.size.toLong()).toByteArray()
        }
        return frameId.encodeToByteArray() + sizeBytes + byteArrayOf(0, 0) + payload
    }

    private fun synchsafeInt(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte()
    )

    private fun uint32BE(value: Long): List<Byte> = listOf(
        ((value shr 24) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )

    // --- Minimal test stubs ---

    private class InMemoryChapterDao : ChapterDao {
        private val items = mutableListOf<ChapterEntity>()
        override suspend fun getChaptersForBook(bookId: String): List<ChapterEntity> =
            items.filter { it.bookId == bookId }.sortedWith(compareBy({ it.trackIndex }, { it.chapterIndex }))
        override suspend fun getChaptersForTrack(bookId: String, trackIndex: Int): List<ChapterEntity> =
            items.filter { it.bookId == bookId && it.trackIndex == trackIndex }.sortedBy { it.chapterIndex }
        override fun observeChaptersForBook(bookId: String): Flow<List<ChapterEntity>> = flowOf(emptyList())
        override suspend fun upsertChapters(chapters: List<ChapterEntity>) {
            val ids = chapters.map { it.id }.toSet()
            items.removeAll { it.id in ids }
            items.addAll(chapters)
        }
        override suspend fun deleteChaptersForBook(bookId: String) {
            items.removeAll { it.bookId == bookId }
        }
        override suspend fun deleteChaptersForTrack(bookId: String, trackIndex: Int) {
            items.removeAll { it.bookId == bookId && it.trackIndex == trackIndex }
        }
    }

    private class StubTrackDao(initial: List<TrackEntity>) : TrackDao {
        private val items = initial.toMutableList()
        override suspend fun getTracksForBook(bookId: String): List<TrackEntity> = items.filter { it.bookId == bookId }
        override fun observeTracksForBook(bookId: String): Flow<List<TrackEntity>> = flowOf(items.filter { it.bookId == bookId })
        override suspend fun getTrackById(trackId: String): TrackEntity? = items.firstOrNull { it.id == trackId }
        override suspend fun upsertTracks(tracks: List<TrackEntity>) = Unit
        override suspend fun deleteTracksForBook(bookId: String) = Unit
        override suspend fun updateLocalUri(trackId: String, localUri: String?) = Unit
        override suspend fun clearLocalUrisForBook(bookId: String) = Unit
        override suspend fun updateEpisodeArchived(trackId: String, archived: Boolean) = Unit
        override suspend fun updateEpisodesArchived(trackIds: List<String>, archived: Boolean) = Unit
        override suspend fun updateEpisodeFinished(trackId: String, finished: Boolean) = Unit
        override suspend fun updateEpisodePosition(trackId: String, positionMs: Long) = Unit
        override suspend fun getAllDownloadedTracks(): List<TrackEntity> = items.filter { !it.localUri.isNullOrBlank() }
        override fun observeDownloadedPlaylistTracks(): Flow<List<TrackEntity>> = flowOf(emptyList())
        override suspend fun getDownloadedPlaylistTracks(): List<TrackEntity> = emptyList()
        override suspend fun countTracksUsingLocalUri(localUri: String): Int = items.count { it.localUri == localUri }
    }

    private class StubBookDao : BookDao {
        override fun observeAllBooksWithProgress(): Flow<List<BookWithProgressEntity>> = flowOf(emptyList())
        override fun observeBookWithProgress(bookId: String): Flow<BookWithProgressEntity?> = flowOf(null)
        override suspend fun getBookById(bookId: String): BookEntity? = null
        override suspend fun getAllBooks(): List<BookEntity> = emptyList()
        override suspend fun getBooksBySource(source: String): List<BookEntity> = emptyList()
        override suspend fun getDownloadedBooks(): List<BookEntity> = emptyList()
        override suspend fun getLocallyAvailableBooks(): List<BookEntity> = emptyList()
        override suspend fun upsertBook(book: BookEntity) = Unit
        override suspend fun upsertBooks(books: List<BookEntity>) = Unit
        override suspend fun deleteBookById(bookId: String) = Unit
        override suspend fun deleteNonDownloadedPlexBooks() = Unit
        override suspend fun deleteStaleNonDownloadedPlexBooks(keepIds: List<String>) = Unit
        override suspend fun updateDownloadState(bookId: String, isDownloaded: Boolean, folderPath: String?, cachedThumbPath: String?) = Unit
        override suspend fun updateTotalDuration(bookId: String, totalDurationMs: Long) = Unit
        override suspend fun getContinueListeningBooks(): List<BookEntity> = emptyList()
    }

    private class StubFeedDao : PodcastFeedDao {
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

    private class StubNowPlayingDao : PodcastNowPlayingDao {
        override fun observeNowPlayingItems(): Flow<List<PodcastNowPlayingItemRow>> = flowOf(emptyList())
        override suspend fun getNowPlayingItems(): List<PodcastNowPlayingItemRow> = emptyList()
        override suspend fun getMaxSortOrder(): Int? = null
        override suspend fun exists(trackId: String): Boolean = false
        override suspend fun upsert(entry: PodcastNowPlayingEntity) = Unit
        override suspend fun upsertAll(entries: List<PodcastNowPlayingEntity>) = Unit
        override suspend fun updateSortOrder(trackId: String, sortOrder: Int) = Unit
        override suspend fun removeByTrackId(trackId: String) = Unit
        override suspend fun removeByTrackIds(trackIds: List<String>) = Unit
        override suspend fun clearAll() = Unit
    }

    private class StubDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = emptyPreferences()
    }

    private class StubDownloadController : DownloadController {
        override val downloads: StateFlow<Map<String, DownloadProgress>> = MutableStateFlow(emptyMap())
        override val trackDownloads: StateFlow<Map<String, DownloadProgress>> = MutableStateFlow(emptyMap())
        override fun enqueueDownload(bookId: String) = Unit
        override fun enqueueTrackDownload(bookId: String, trackId: String) = Unit
        override fun cancelDownload(bookId: String) = Unit
        override fun cancelTrackDownload(trackId: String) = Unit
        override suspend fun deleteDownload(bookId: String) = Unit
        override suspend fun deleteTrackDownload(bookId: String, trackId: String) = Unit
    }
}
