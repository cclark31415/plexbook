package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.LOCAL_MUSIC_SECTION_KEY
import com.chrisclark.plexbook.domain.model.PLEX_PLAYLIST_SECTION_KEY
import com.chrisclark.plexbook.domain.model.PlaybackPosition
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.model.isAudiobookSectionTitle
import com.chrisclark.plexbook.domain.util.PlaylistAlbumResolver
import com.chrisclark.plexbook.ui.library.buildMusicHomeThumbnails
import com.chrisclark.plexbook.ui.library.buildPodcastHomeThumbnails
import com.chrisclark.plexbook.ui.library.groupAlbumsByArtist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryContentFilterTest {

    @Test
    fun classifiesAudiobookAndMusicSectionTitles() {
        assertTrue(isAudiobookSectionTitle("Audiobooks"))
        assertTrue(isAudiobookSectionTitle("My Audio Books"))
        assertTrue(isAudiobookSectionTitle("Books"))
        assertFalse(isAudiobookSectionTitle("Music"))
        assertFalse(isAudiobookSectionTitle("Lossless Albums"))
    }

    @Test
    fun distinguishesPlexAudiobooksMusicPlaylistsAndLocalBooks() {
        val plexAudiobook = Book(
            id = "plex-1",
            source = BookSource.PLEX,
            title = "Project Hail Mary",
            sortTitle = "project hail mary",
            author = "Andy Weir",
            librarySectionKey = "1",
            librarySectionTitle = "Audiobooks"
        )
        val plexMusic = Book(
            id = "plex-2",
            source = BookSource.PLEX,
            title = "Random Access Memories",
            sortTitle = "random access memories",
            author = "Daft Punk",
            librarySectionKey = "2",
            librarySectionTitle = "Music"
        )
        val plexPlaylist = Book(
            id = "plex-playlist-99",
            source = BookSource.PLEX,
            title = "Road Trip Mix",
            sortTitle = "road trip mix",
            author = "18 tracks",
            librarySectionKey = PLEX_PLAYLIST_SECTION_KEY,
            librarySectionTitle = "Playlists"
        )
        val localBook = Book(
            id = "local-1",
            source = BookSource.LOCAL,
            title = "The Martian",
            sortTitle = "martian",
            author = "Andy Weir"
        )
        val localMusicAlbum = Book(
            id = "local-music-1",
            source = BookSource.LOCAL,
            title = "In Rainbows",
            sortTitle = "in rainbows",
            author = "Radiohead",
            librarySectionKey = LOCAL_MUSIC_SECTION_KEY,
            librarySectionTitle = "Music",
            isDownloaded = true
        )
        val podcastShow = Book(
            id = "podcast-1",
            source = BookSource.PODCAST,
            title = "ATP",
            sortTitle = "atp",
            author = "Marco, Casey, John",
            librarySectionTitle = "Podcasts"
        )

        assertTrue(plexAudiobook.isAudiobookLibraryItem)
        assertTrue(plexAudiobook.isSpokenWord)
        assertFalse(plexAudiobook.isMusicLibraryItem)
        assertFalse(plexAudiobook.isPlaylistItem)
        assertFalse(plexAudiobook.isPodcastItem)

        assertTrue(plexMusic.isMusicLibraryItem)
        assertFalse(plexMusic.isSpokenWord)
        assertFalse(plexMusic.isAudiobookLibraryItem)
        assertFalse(plexMusic.isPlaylistItem)
        assertFalse(plexMusic.isPodcastItem)

        assertTrue(plexPlaylist.isPlaylistItem)
        assertFalse(plexPlaylist.isSpokenWord)
        assertFalse(plexPlaylist.isMusicLibraryItem)
        assertFalse(plexPlaylist.isAudiobookLibraryItem)
        assertFalse(plexPlaylist.isPodcastItem)

        assertTrue(localBook.isAudiobookLibraryItem)
        assertTrue(localBook.isSpokenWord)
        assertFalse(localBook.isMusicLibraryItem)
        assertFalse(localBook.isPlaylistItem)
        assertFalse(localBook.isPodcastItem)

        assertTrue(localMusicAlbum.isMusicLibraryItem)
        assertTrue(localMusicAlbum.isMusicOrPlaylist)
        assertTrue(localMusicAlbum.isLocallyAvailable)
        assertFalse(localMusicAlbum.isAudiobookLibraryItem)
        assertFalse(localMusicAlbum.isSpokenWord)
        assertFalse(localMusicAlbum.isPlaylistItem)
        assertFalse(localMusicAlbum.isPodcastItem)

        assertTrue(podcastShow.isPodcastItem)
        assertTrue(podcastShow.isSpokenWord)
        assertFalse(podcastShow.isAudiobookLibraryItem)
        assertFalse(podcastShow.isMusicLibraryItem)
        assertFalse(podcastShow.isPlaylistItem)
    }

    @Test
    fun groupsMusicAlbumsByArtistIgnoringCaseAndLeadingArticles() {
        val albums = listOf(
            BookWithProgress(
                Book(
                    id = "plex-10",
                    source = BookSource.PLEX,
                    title = "Discovery",
                    sortTitle = "discovery",
                    author = "Daft Punk",
                    thumbUrl = "https://example.invalid/discovery.jpg",
                    librarySectionKey = "2",
                    librarySectionTitle = "Music"
                )
            ),
            BookWithProgress(
                Book(
                    id = "plex-11",
                    source = BookSource.PLEX,
                    title = "Abbey Road",
                    sortTitle = "abbey road",
                    author = "The Beatles",
                    thumbUrl = "https://example.invalid/abbey.jpg",
                    librarySectionKey = "2",
                    librarySectionTitle = "Music"
                )
            ),
            BookWithProgress(
                Book(
                    id = "plex-12",
                    source = BookSource.PLEX,
                    title = "Homework",
                    sortTitle = "homework",
                    author = "daft punk",
                    librarySectionKey = "2",
                    librarySectionTitle = "Music"
                )
            )
        )

        val grouped = groupAlbumsByArtist(albums)
        assertEquals(2, grouped.size)
        // "The Beatles" sorts under "beatles" before "Daft Punk"
        assertEquals("The Beatles", grouped[0].name)
        assertEquals(1, grouped[0].albumCount)
        assertEquals("https://example.invalid/abbey.jpg", grouped[0].thumbUrl)

        assertEquals("Daft Punk", grouped[1].name)
        assertEquals(2, grouped[1].albumCount)
        assertEquals(listOf("Discovery", "Homework"), grouped[1].albums.map { it.book.title })
        assertEquals("https://example.invalid/discovery.jpg", grouped[1].thumbUrl)
    }

    @Test
    fun podcastHomeThumbnailsUseUpToFourNowPlayingItemsInQueueOrder() {
        fun npItem(idx: Int, thumb: String) = PodcastNowPlayingItem(
            trackId = "t$idx",
            bookId = "pod-$idx",
            downloadedAt = idx * 1000L,
            sortOrder = idx,
            trackIndex = 0,
            episodeTitle = "Ep $idx",
            durationMs = 1_000L,
            podcastTitle = "Pod $idx",
            podcastAuthor = "Host",
            podcastThumbUrl = thumb
        )

        val nowPlaying = listOf(
            npItem(0, "https://img/p1.jpg"),
            npItem(1, "https://img/p2.jpg"),
            npItem(2, "https://img/p3.jpg"),
            npItem(3, "https://img/p4.jpg"),
            npItem(4, "https://img/p5.jpg")
        )
        assertEquals(
            listOf("https://img/p1.jpg", "https://img/p2.jpg", "https://img/p3.jpg", "https://img/p4.jpg"),
            buildPodcastHomeThumbnails(nowPlaying, emptyList())
        )

        // Single-show queue collapses to 1 clean cover instead of 4 identical tiles
        val singleShowQueue = listOf(
            npItem(0, "https://img/same.jpg"),
            npItem(1, "https://img/same.jpg"),
            npItem(2, "https://img/same.jpg")
        )
        assertEquals(
            listOf("https://img/same.jpg"),
            buildPodcastHomeThumbnails(singleShowQueue, emptyList())
        )

        // Empty queue falls back to podcast shows
        val shows = listOf(
            BookWithProgress(Book("p1", BookSource.PODCAST, "A", "a", "H", thumbUrl = "https://img/s1.jpg")),
            BookWithProgress(Book("p2", BookSource.PODCAST, "B", "b", "H", thumbUrl = "https://img/s2.jpg"))
        )
        assertEquals(
            listOf("https://img/s1.jpg", "https://img/s2.jpg"),
            buildPodcastHomeThumbnails(emptyList(), shows)
        )
    }

    @Test
    fun musicHomeThumbnailsUseNextFourUpcomingTracksOrFallbackToRecentAlbums() {
        val playlistBook = Book(
            id = "plex-playlist-1",
            source = BookSource.PLEX,
            title = "Road Trip",
            sortTitle = "road trip",
            author = "10 tracks",
            thumbUrl = "https://img/pl.jpg",
            librarySectionKey = PLEX_PLAYLIST_SECTION_KEY,
            librarySectionTitle = "Playlists"
        )
        val upcomingTracks = (0..5).map { idx ->
            Track(
                id = "tr-$idx",
                bookId = playlistBook.id,
                trackIndex = idx,
                title = "Song $idx",
                durationMs = 200_000L,
                thumbUrl = "https://img/song$idx.jpg"
            )
        }

        assertEquals(
            listOf("https://img/song0.jpg", "https://img/song1.jpg", "https://img/song2.jpg", "https://img/song3.jpg"),
            buildMusicHomeThumbnails(playlistBook, upcomingTracks, emptyList())
        )

        // Single-album playback pairs active album with recent other music albums
        val album1 = BookWithProgress(
            book = Book("a1", BookSource.PLEX, "Album 1", "album 1", "A", thumbUrl = "https://img/a1.jpg", librarySectionTitle = "Music"),
            position = PlaybackPosition("a1", 0, 1000L, 0.2f, false, updatedAt = 300L)
        )
        val album2 = BookWithProgress(
            book = Book("a2", BookSource.PLEX, "Album 2", "album 2", "B", thumbUrl = "https://img/a2.jpg", librarySectionTitle = "Music"),
            position = PlaybackPosition("a2", 0, 1000L, 0.2f, false, updatedAt = 500L)
        )
        val album3 = BookWithProgress(
            book = Book("a3", BookSource.PLEX, "Album 3", "album 3", "C", thumbUrl = "https://img/a3.jpg", librarySectionTitle = "Music"),
            position = null
        )
        val singleAlbumTracks = listOf(
            Track("t0", "a1", 0, "S1", 1000L, thumbUrl = "https://img/a1.jpg"),
            Track("t1", "a1", 1, "S2", 1000L, thumbUrl = "https://img/a1.jpg")
        )

        assertEquals(
            listOf("https://img/a1.jpg", "https://img/a2.jpg", "https://img/a3.jpg"),
            buildMusicHomeThumbnails(album1.book, singleAlbumTracks, listOf(album1, album2, album3))
        )
    }

    @Test
    fun resolvesPlaylistTracksIntoSyncedAndVirtualAlbumsAndGroupsByArtist() {
        val syncedAlbum = BookWithProgress(
            Book(
                id = "plex-500",
                source = BookSource.PLEX,
                title = "Random Access Memories",
                sortTitle = "random access memories",
                author = "Daft Punk",
                ratingKey = "500",
                thumbUrl = "https://plex.invalid/library/metadata/500/thumb",
                librarySectionKey = "2",
                librarySectionTitle = "Music",
                isDownloaded = false
            )
        )
        val legacySyncedAlbum = BookWithProgress(
            Book(
                id = "plex-600",
                source = BookSource.PLEX,
                title = "Abbey Road",
                sortTitle = "abbey road",
                author = "The Beatles",
                ratingKey = "600",
                thumbUrl = "https://plex.invalid/library/metadata/600/thumb",
                librarySectionKey = "2",
                librarySectionTitle = "Music",
                isDownloaded = false
            )
        )

        val downloadedPlaylistTracks = listOf(
            // Matches syncedAlbum via explicit albumRatingKey
            Track(
                id = "plex-playlist-1-tr-0-part-101",
                bookId = "plex-playlist-1",
                trackIndex = 0,
                title = "Get Lucky \u2014 Daft Punk",
                durationMs = 248_000L,
                streamUrl = "https://plex.invalid/library/parts/101/file.flac",
                localUri = "/storage/shared_tracks/part-101.flac",
                albumRatingKey = "500",
                albumTitle = "Random Access Memories",
                artistName = "Daft Punk"
            ),
            // Duplicate of same song in a second playlist — should be deduplicated
            Track(
                id = "plex-playlist-2-tr-3-part-101",
                bookId = "plex-playlist-2",
                trackIndex = 3,
                title = "Get Lucky \u2014 Daft Punk",
                durationMs = 248_000L,
                streamUrl = "https://plex.invalid/library/parts/101/file.flac",
                localUri = "/storage/shared_tracks/part-101.flac",
                albumRatingKey = "500",
                albumTitle = "Random Access Memories",
                artistName = "Daft Punk"
            ),
            // Second track from syncedAlbum
            Track(
                id = "plex-playlist-1-tr-1-part-102",
                bookId = "plex-playlist-1",
                trackIndex = 1,
                title = "Instant Crush \u2014 Daft Punk",
                durationMs = 337_000L,
                streamUrl = "https://plex.invalid/library/parts/102/file.flac",
                localUri = "/storage/shared_tracks/part-102.flac",
                albumRatingKey = "500",
                albumTitle = "Random Access Memories",
                artistName = "Daft Punk"
            ),
            // Legacy downloaded playlist track with null albumRatingKey/albumTitle, resolved via thumbUrl
            Track(
                id = "plex-playlist-1-tr-2-part-201",
                bookId = "plex-playlist-1",
                trackIndex = 2,
                title = "Come Together \u2014 The Beatles",
                durationMs = 259_000L,
                streamUrl = "https://plex.invalid/library/parts/201/file.mp3",
                localUri = "/storage/shared_tracks/part-201.mp3",
                thumbUrl = "https://plex.invalid/library/metadata/600/thumb?X-Plex-Token=abc"
            ),
            // Track from an album NOT present in synced library -> virtual playlist album
            Track(
                id = "plex-playlist-2-tr-0-part-301",
                bookId = "plex-playlist-2",
                trackIndex = 0,
                title = "Time \u2014 Pink Floyd",
                durationMs = 413_000L,
                streamUrl = "https://plex.invalid/library/parts/301/file.flac",
                localUri = "/storage/shared_tracks/part-301.flac",
                thumbUrl = "https://plex.invalid/library/metadata/700/thumb",
                albumRatingKey = "700",
                albumTitle = "The Dark Side of the Moon",
                artistName = "Pink Floyd"
            ),
            // Non-downloaded playlist track should be ignored
            Track(
                id = "plex-playlist-2-tr-1-part-401",
                bookId = "plex-playlist-2",
                trackIndex = 1,
                title = "Money \u2014 Pink Floyd",
                durationMs = 382_000L,
                streamUrl = "https://plex.invalid/library/parts/401/file.flac",
                localUri = null,
                albumRatingKey = "700",
                albumTitle = "The Dark Side of the Moon",
                artistName = "Pink Floyd"
            )
        )

        val resolved = PlaylistAlbumResolver.resolvePlaylistDerivedAlbums(
            allBooks = listOf(syncedAlbum, legacySyncedAlbum),
            downloadedPlaylistTracks = downloadedPlaylistTracks
        )

        assertEquals(3, resolved.size)
        val byTitle = resolved.associateBy { it.bookWithProgress.book.title }

        val ram = byTitle.getValue("Random Access Memories")
        assertTrue(ram.isDirectBookMatch)
        assertFalse(ram.bookWithProgress.book.isVirtualPlaylistAlbum)
        assertEquals("plex-500", ram.bookWithProgress.book.id)
        assertEquals(2, ram.bookWithProgress.localTrackCount)
        assertEquals(2, ram.tracks.size)

        val abbey = byTitle.getValue("Abbey Road")
        assertTrue(abbey.isDirectBookMatch)
        assertEquals("plex-600", abbey.bookWithProgress.book.id)
        assertEquals(1, abbey.bookWithProgress.localTrackCount)

        val dsotm = byTitle.getValue("The Dark Side of the Moon")
        assertFalse(dsotm.isDirectBookMatch)
        assertTrue(dsotm.bookWithProgress.book.isVirtualPlaylistAlbum)
        assertTrue(dsotm.bookWithProgress.book.isMusicLibraryItem)
        assertEquals("Pink Floyd", dsotm.bookWithProgress.book.author)
        assertEquals(1, dsotm.bookWithProgress.localTrackCount)

        val artistGroups = groupAlbumsByArtist(resolved.map { it.bookWithProgress })
        assertEquals(listOf("The Beatles", "Daft Punk", "Pink Floyd"), artistGroups.map { it.name })

        val (playableTracks, playableChapters) = PlaylistAlbumResolver.buildPlayableAlbumTracks(
            albumBookId = ram.bookWithProgress.book.id,
            playlistTracks = ram.tracks
        )
        assertEquals(listOf("Get Lucky", "Instant Crush"), playableTracks.map { it.title })
        assertEquals(listOf("Get Lucky", "Instant Crush"), playableChapters.map { it.title })
        assertEquals(listOf(0, 1), playableTracks.map { it.trackIndex })
    }
}
