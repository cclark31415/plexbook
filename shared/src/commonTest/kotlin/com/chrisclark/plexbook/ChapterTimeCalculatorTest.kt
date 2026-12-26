package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PLEX_PLAYLIST_SECTION_KEY
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.model.resolveMusicTrackDisplayInfo
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import kotlin.test.Test
import kotlin.test.assertEquals

class ChapterTimeCalculatorTest {

    private val sampleBook = Book(
        id = "plex-1",
        source = BookSource.PLEX,
        title = "The Way of Kings",
        sortTitle = "way of kings",
        author = "Brandon Sanderson",
        totalDurationMs = 1_800_000L
    )

    private val sampleTracks = listOf(
        Track(id = "t0", bookId = "plex-1", trackIndex = 0, title = "Part 1", durationMs = 1_000_000L),
        Track(id = "t1", bookId = "plex-1", trackIndex = 1, title = "Part 2", durationMs = 800_000L)
    )

    private val sampleChapters = listOf(
        Chapter(id = "c0", bookId = "plex-1", trackIndex = 0, chapterIndex = 0, title = "Prelude", startOffsetMs = 0L, endOffsetMs = 400_000L),
        Chapter(id = "c1", bookId = "plex-1", trackIndex = 0, chapterIndex = 1, title = "Chapter 1", startOffsetMs = 400_000L, endOffsetMs = 1_000_000L),
        Chapter(id = "c2", bookId = "plex-1", trackIndex = 1, chapterIndex = 0, title = "Chapter 2", startOffsetMs = 0L, endOffsetMs = 800_000L)
    )

    @Test
    fun findsCorrectChapterIndexAcrossTracks() {
        assertEquals(0, ChapterTimeCalculator.findChapterIndex(sampleChapters, 0, 120_000L))
        assertEquals(1, ChapterTimeCalculator.findChapterIndex(sampleChapters, 0, 550_000L))
        assertEquals(2, ChapterTimeCalculator.findChapterIndex(sampleChapters, 1, 10_000L))
    }

    @Test
    fun computesScrubberInCurrentChapterAndRemainingMode() {
        val state = PlaybackState(
            book = sampleBook,
            tracks = sampleTracks,
            chapters = sampleChapters,
            currentTrackIndex = 0,
            currentPositionMs = 550_000L, // 150s into Chapter 1 (400s..1000s, dur 600s)
            currentTrackDurationMs = 1_000_000L,
            currentChapterIndex = 1
        )

        val chapterTotal = ChapterTimeCalculator.computeScrubberDisplay(
            state,
            ProgressScope.CURRENT_CHAPTER,
            TimeDisplayMode.TOTAL
        )
        assertEquals(150_000L, chapterTotal.elapsedMs)
        assertEquals(600_000L, chapterTotal.totalMs)
        assertEquals("2:30", chapterTotal.leftLabel)
        assertEquals("10:00", chapterTotal.rightLabel)

        val chapterRemaining = ChapterTimeCalculator.computeScrubberDisplay(
            state,
            ProgressScope.CURRENT_CHAPTER,
            TimeDisplayMode.REMAINING
        )
        assertEquals("-7:30", chapterRemaining.rightLabel)
    }

    @Test
    fun resolvesSeekTargetAcrossTotalBookTracks() {
        val state = PlaybackState(
            book = sampleBook,
            tracks = sampleTracks,
            chapters = sampleChapters,
            currentTrackIndex = 0,
            currentPositionMs = 0L,
            currentTrackDurationMs = 1_000_000L,
            currentChapterIndex = 0
        )

        // 75% of 1,800,000ms = 1,350,000ms -> Track 1 at 350,000ms
        val seekTarget = ChapterTimeCalculator.resolveSeekTarget(state, ProgressScope.TOTAL_BOOK, 0.75f)
        assertEquals(1, seekTarget.trackIndex)
        assertEquals(350_000L, seekTarget.positionMs)
    }

    @Test
    fun musicScrubberAndSeekAlwaysScopeToCurrentSong() {
        val musicAlbum = Book(
            id = "plex-music-1",
            source = BookSource.PLEX,
            title = "Discovery",
            sortTitle = "discovery",
            author = "Daft Punk",
            librarySectionKey = "2",
            librarySectionTitle = "Music",
            totalDurationMs = 540_000L
        )
        val musicTracks = listOf(
            Track(id = "m0", bookId = "plex-music-1", trackIndex = 0, title = "One More Time", durationMs = 320_000L),
            Track(id = "m1", bookId = "plex-music-1", trackIndex = 1, title = "Aerodynamic", durationMs = 220_000L)
        )
        val state = PlaybackState(
            book = musicAlbum,
            tracks = musicTracks,
            currentTrackIndex = 1,
            currentPositionMs = 55_000L,
            currentTrackDurationMs = 220_000L
        )

        // Even when TOTAL_BOOK is passed, music must display & seek within the current song (Aerodynamic: 220s)
        val display = ChapterTimeCalculator.computeScrubberDisplay(
            state = state,
            scope = ProgressScope.TOTAL_BOOK,
            timeDisplayMode = TimeDisplayMode.TOTAL
        )
        assertEquals(55_000L, display.elapsedMs)
        assertEquals(220_000L, display.totalMs)
        assertEquals("0:55", display.leftLabel)
        assertEquals("3:40", display.rightLabel)

        val seekTarget = ChapterTimeCalculator.resolveSeekTarget(state, ProgressScope.TOTAL_BOOK, 0.5f)
        assertEquals(1, seekTarget.trackIndex)
        assertEquals(110_000L, seekTarget.positionMs)
    }

    @Test
    fun resolvesMusicDisplayInfoForAlbumsAndPlaylists() {
        val album = Book(
            id = "plex-album-1",
            source = BookSource.PLEX,
            title = "Random Access Memories",
            sortTitle = "random access memories",
            author = "Daft Punk",
            librarySectionKey = "2",
            librarySectionTitle = "Music"
        )
        val albumTrack = Track(
            id = "t0",
            bookId = album.id,
            trackIndex = 2,
            title = "Giorgio by Moroder",
            durationMs = 544_000L
        )
        val albumInfo = resolveMusicTrackDisplayInfo(album, albumTrack, null, trackIndex = 2, totalTracks = 13)
        assertEquals("Giorgio by Moroder", albumInfo.songTitle)
        assertEquals("Daft Punk \u2022 Random Access Memories", albumInfo.subtitle)
        assertEquals("Track 3 of 13", albumInfo.trackPositionLabel)

        val playlist = Book(
            id = "plex-playlist-7",
            source = BookSource.PLEX,
            title = "Road Trip",
            sortTitle = "road trip",
            author = "Plex Playlist",
            librarySectionKey = PLEX_PLAYLIST_SECTION_KEY,
            librarySectionTitle = "Playlists"
        )
        val playlistTrack = Track(
            id = "pt0",
            bookId = playlist.id,
            trackIndex = 0,
            title = "Instant Crush \u2014 Daft Punk",
            durationMs = 337_000L
        )
        val playlistInfo = resolveMusicTrackDisplayInfo(playlist, playlistTrack, null, trackIndex = 0, totalTracks = 25)
        assertEquals("Instant Crush", playlistInfo.songTitle)
        assertEquals("Daft Punk", playlistInfo.artistName)
        assertEquals("Daft Punk \u2022 Road Trip", playlistInfo.subtitle)
        assertEquals("Track 1 of 25", playlistInfo.trackPositionLabel)
    }
}
