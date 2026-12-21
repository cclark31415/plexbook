package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.repository.filterTracksForOfflinePlayback
import com.chrisclark.plexbook.ui.player.PlayerUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflinePlaybackFilteringTest {

    private fun sampleTracks(downloadedIndices: Set<Int>): List<Track> = (0 until 4).map { idx ->
        Track(
            id = "track-$idx",
            bookId = "plex-playlist-1",
            trackIndex = idx,
            title = "Song ${idx + 1}",
            durationMs = 180_000L,
            streamUrl = "https://plex.local/track/$idx",
            localUri = if (idx in downloadedIndices) "file:///downloads/track_$idx.mp3" else null
        )
    }

    private fun sampleChapters(): List<Chapter> = (0 until 4).map { idx ->
        Chapter(
            id = "ch-$idx",
            bookId = "plex-playlist-1",
            trackIndex = idx,
            chapterIndex = idx,
            title = "Song ${idx + 1}",
            startOffsetMs = 0L,
            endOffsetMs = 180_000L
        )
    }

    @Test
    fun partialOfflineDownloadFiltersAndRemapsIndicesContiguously() {
        val tracks = sampleTracks(downloadedIndices = setOf(1, 3))
        val chapters = sampleChapters()

        val result = filterTracksForOfflinePlayback(tracks, chapters)
        val filteredTracks = result.first
        val filteredChapters = result.second

        assertEquals(listOf("track-1", "track-3"), filteredTracks.map { it.id })
        assertEquals(listOf(0, 1), filteredTracks.map { it.trackIndex })

        assertEquals(listOf("ch-1", "ch-3"), filteredChapters.map { it.id })
        assertEquals(listOf(0, 1), filteredChapters.map { it.trackIndex })
        assertEquals(listOf(0, 1), filteredChapters.map { it.chapterIndex })
    }

    @Test
    fun fullOfflineDownloadPassesThroughUnchanged() {
        val tracks = sampleTracks(downloadedIndices = setOf(0, 1, 2, 3))
        val chapters = sampleChapters()

        val result = filterTracksForOfflinePlayback(tracks, chapters)
        assertEquals(tracks, result.first)
        assertEquals(chapters, result.second)
    }

    @Test
    fun noDownloadedTracksReturnsEmptyLists() {
        val tracks = sampleTracks(downloadedIndices = emptySet())
        val chapters = sampleChapters()

        val result = filterTracksForOfflinePlayback(tracks, chapters)
        assertTrue(result.first.isEmpty())
        assertTrue(result.second.isEmpty())
    }

    @Test
    fun playerUiStateComputesPartialAndFullDownloadCountsFromLiveTracks() {
        val staleTracks = sampleTracks(downloadedIndices = emptySet())
        val livePartialTracks = sampleTracks(downloadedIndices = setOf(1))
        val liveFullTracks = sampleTracks(downloadedIndices = setOf(0, 1, 2, 3))

        val partialState = PlayerUiState(
            playbackState = PlaybackState(
                tracks = staleTracks,
                currentTrackIndex = 1
            ),
            liveTracks = livePartialTracks
        )
        assertEquals(1, partialState.downloadedTrackCount)
        assertFalse(partialState.areAllTracksDownloaded)
        assertEquals("file:///downloads/track_1.mp3", partialState.currentTrackWithLiveDownload?.localUri)

        val fullState = partialState.copy(liveTracks = liveFullTracks)
        assertEquals(4, fullState.downloadedTrackCount)
        assertTrue(fullState.areAllTracksDownloaded)
    }
}
