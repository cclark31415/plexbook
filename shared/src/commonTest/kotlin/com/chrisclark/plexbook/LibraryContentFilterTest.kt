package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.isAudiobookSectionTitle
import kotlin.test.Test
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
    fun distinguishesPlexAudiobooksMusicAndLocalBooks() {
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
        val localBook = Book(
            id = "local-1",
            source = BookSource.LOCAL,
            title = "The Martian",
            sortTitle = "martian",
            author = "Andy Weir"
        )

        assertTrue(plexAudiobook.isAudiobookLibraryItem)
        assertFalse(plexAudiobook.isMusicLibraryItem)

        assertTrue(plexMusic.isMusicLibraryItem)
        assertFalse(plexMusic.isAudiobookLibraryItem)

        assertTrue(localBook.isAudiobookLibraryItem)
        assertFalse(localBook.isMusicLibraryItem)
    }
}
