package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.PODCAST_NOW_PLAYING_BOOK_ID
import com.chrisclark.plexbook.domain.model.PlaybackPosition
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.ui.player.PlayerMode
import com.chrisclark.plexbook.ui.player.PlayerUiState
import com.chrisclark.plexbook.ui.player.resolveLastPodcastTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerModeSwitchTest {

    private fun sampleAudiobook(id: String = "book-1") = Book(
        id = id,
        source = BookSource.LOCAL,
        title = "Sample Audiobook",
        sortTitle = "sample audiobook",
        author = "Author"
    )

    private fun sampleMusicAlbum(id: String = "music-1") = Book(
        id = id,
        source = BookSource.PLEX,
        title = "Sample Album",
        sortTitle = "sample album",
        author = "Artist",
        librarySectionKey = "2",
        librarySectionTitle = "Music"
    )

    private fun samplePodcast(
        id: String = "podcast-1",
        isDownloaded: Boolean = false
    ) = Book(
        id = id,
        source = BookSource.PODCAST,
        title = "Sample Podcast",
        sortTitle = "sample podcast",
        author = "Host",
        isDownloaded = isDownloaded,
        librarySectionTitle = "Podcasts"
    )

    private fun sampleNowPlayingItem(
        trackId: String = "ep-1",
        bookId: String = "podcast-1",
        downloaded: Boolean = true
    ) = PodcastNowPlayingItem(
        trackId = trackId,
        bookId = bookId,
        downloadedAt = 1000L,
        sortOrder = 0,
        trackIndex = 0,
        episodeTitle = "Episode 1",
        durationMs = 1_800_000L,
        streamUrl = "https://example.com/ep1.mp3",
        localUri = if (downloaded) "/storage/ep1.mp3" else null,
        container = "mp3",
        publishedAt = 900L,
        description = null,
        positionMs = 0L,
        podcastTitle = "Sample Podcast",
        podcastAuthor = "Host",
        podcastThumbUrl = "https://example.com/art.jpg",
        podcastCachedThumbPath = null
    )

    @Test
    fun activeModeDistinguishesBooksMusicAndPodcasts() {
        val booksState = PlayerUiState(playbackState = PlaybackState(book = sampleAudiobook()))
        val musicState = PlayerUiState(playbackState = PlaybackState(book = sampleMusicAlbum()))
        val podcastState = PlayerUiState(playbackState = PlaybackState(book = samplePodcast()))
        val podcastQueueState = PlayerUiState(
            playbackState = PlaybackState(book = samplePodcast(id = PODCAST_NOW_PLAYING_BOOK_ID))
        )

        assertEquals(PlayerMode.BOOKS, booksState.activeMode)
        assertEquals(PlayerMode.MUSIC, musicState.activeMode)
        assertEquals(PlayerMode.PODCASTS, podcastState.activeMode)
        assertEquals(PlayerMode.PODCASTS, podcastQueueState.activeMode)
    }

    @Test
    fun availableModesIncludesPodcastsWhenPresent() {
        val allThree = PlayerUiState(
            hasAudiobooks = true,
            hasMusic = true,
            hasPodcasts = true
        )
        assertEquals(
            listOf(PlayerMode.BOOKS, PlayerMode.MUSIC, PlayerMode.PODCASTS),
            allThree.availableModes
        )
        assertTrue(allThree.hasMultipleModes)

        val booksAndPodcasts = PlayerUiState(
            hasAudiobooks = true,
            hasMusic = false,
            hasPodcasts = true
        )
        assertEquals(
            listOf(PlayerMode.BOOKS, PlayerMode.PODCASTS),
            booksAndPodcasts.availableModes
        )
        assertTrue(booksAndPodcasts.hasMultipleModes)

        val musicAndPodcasts = PlayerUiState(
            hasAudiobooks = false,
            hasMusic = true,
            hasPodcasts = true
        )
        assertEquals(
            listOf(PlayerMode.MUSIC, PlayerMode.PODCASTS),
            musicAndPodcasts.availableModes
        )
        assertTrue(musicAndPodcasts.hasMultipleModes)

        val podcastsOnly = PlayerUiState(
            hasAudiobooks = false,
            hasMusic = false,
            hasPodcasts = true
        )
        assertEquals(listOf(PlayerMode.PODCASTS), podcastsOnly.availableModes)
        assertFalse(podcastsOnly.hasMultipleModes)
    }

    @Test
    fun resolveLastPodcastTargetSupportsNowPlayingQueueAndOfflineFallback() {
        val podA = BookWithProgress(
            book = samplePodcast("podcast-a", isDownloaded = false),
            position = PlaybackPosition("podcast-a", 0, 5_000L, percent = 0.1f, finished = false, updatedAt = 100L)
        )
        val podB = BookWithProgress(
            book = samplePodcast("podcast-b", isDownloaded = true),
            position = PlaybackPosition("podcast-b", 0, 12_000L, percent = 0.25f, finished = false, updatedAt = 200L)
        )
        val downloadedQueueItem = sampleNowPlayingItem(trackId = "ep-1", bookId = "podcast-b", downloaded = true)
        val streamingQueueItem = sampleNowPlayingItem(trackId = "ep-2", bookId = "podcast-a", downloaded = false)

        // Last played was Now Playing queue -> returns virtual Now Playing book
        val targetQueue = resolveLastPodcastTarget(
            lastPlayedPodcastId = PODCAST_NOW_PLAYING_BOOK_ID,
            availablePodcasts = listOf(podA, podB),
            nowPlayingItems = listOf(downloadedQueueItem),
            isOnline = true
        )
        assertEquals(PODCAST_NOW_PLAYING_BOOK_ID, targetQueue?.id)

        // Last played was specific podcast feed -> returns that feed
        val targetShow = resolveLastPodcastTarget(
            lastPlayedPodcastId = "podcast-a",
            availablePodcasts = listOf(podA, podB),
            nowPlayingItems = listOf(downloadedQueueItem),
            isOnline = true
        )
        assertEquals("podcast-a", targetShow?.id)

        // No last played podcast -> prefers Now Playing queue if playable items exist
        val fallbackQueue = resolveLastPodcastTarget(
            lastPlayedPodcastId = null,
            availablePodcasts = listOf(podA, podB),
            nowPlayingItems = listOf(downloadedQueueItem),
            isOnline = true
        )
        assertEquals(PODCAST_NOW_PLAYING_BOOK_ID, fallbackQueue?.id)

        // Offline with non-downloaded Now Playing item -> falls back to available downloaded podcast with position
        val offlineFallback = resolveLastPodcastTarget(
            lastPlayedPodcastId = PODCAST_NOW_PLAYING_BOOK_ID,
            availablePodcasts = listOf(podB),
            nowPlayingItems = listOf(streamingQueueItem),
            isOnline = false
        )
        assertEquals("podcast-b", offlineFallback?.id)

        // Offline with nothing downloaded -> null (navigates to Podcasts library)
        val offlineEmpty = resolveLastPodcastTarget(
            lastPlayedPodcastId = PODCAST_NOW_PLAYING_BOOK_ID,
            availablePodcasts = emptyList(),
            nowPlayingItems = listOf(streamingQueueItem),
            isOnline = false
        )
        assertNull(offlineEmpty)
    }
}
