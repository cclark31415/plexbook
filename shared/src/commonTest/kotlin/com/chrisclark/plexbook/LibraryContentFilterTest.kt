package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.PLEX_PLAYLIST_SECTION_KEY
import com.chrisclark.plexbook.domain.model.isAudiobookSectionTitle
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

        assertTrue(plexAudiobook.isAudiobookLibraryItem)
        assertFalse(plexAudiobook.isMusicLibraryItem)
        assertFalse(plexAudiobook.isPlaylistItem)

        assertTrue(plexMusic.isMusicLibraryItem)
        assertFalse(plexMusic.isAudiobookLibraryItem)
        assertFalse(plexMusic.isPlaylistItem)

        assertTrue(plexPlaylist.isPlaylistItem)
        assertFalse(plexPlaylist.isMusicLibraryItem)
        assertFalse(plexPlaylist.isAudiobookLibraryItem)

        assertTrue(localBook.isAudiobookLibraryItem)
        assertFalse(localBook.isMusicLibraryItem)
        assertFalse(localBook.isPlaylistItem)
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
}
