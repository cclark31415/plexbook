package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.util.PlexTrackDeduplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class PlexTrackDeduplicationTest {

    @Test
    fun sameAlbumTrackAcrossAlbumAndMultiplePlaylistsSharesCanonicalKey() {
        val albumTrackKey = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-album-100",
            trackId = "plex-album-100-track-555-0",
            streamUrl = "http://192.168.1.10:32400/library/parts/9001/1700000000/file.flac?X-Plex-Token=tokenA"
        )
        val playlist1TrackKey = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-200",
            trackId = "plex-playlist-200-track-555-4",
            streamUrl = "https://my-plex.example.com/library/parts/9001/1700000000/file.flac?X-Plex-Token=tokenB"
        )
        val playlist2TrackKey = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-300",
            trackId = "plex-playlist-300-track-555-12",
            streamUrl = "http://10.0.0.5:32400/library/parts/9001/1700000000/file.flac?X-Plex-Token=tokenC"
        )

        assertEquals("plex_part_9001", albumTrackKey)
        assertEquals(albumTrackKey, playlist1TrackKey)
        assertEquals(albumTrackKey, playlist2TrackKey)
    }

    @Test
    fun sameSongNameOnDifferentAlbumGetsDistinctCanonicalKey() {
        val studioAlbumTrackKey = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-200",
            trackId = "plex-playlist-200-track-555-0",
            streamUrl = "http://192.168.1.10:32400/library/parts/9001/1700000000/Yesterday.mp3?X-Plex-Token=tokenA"
        )
        val greatestHitsTrackKey = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-300",
            trackId = "plex-playlist-300-track-777-0",
            streamUrl = "http://192.168.1.10:32400/library/parts/9002/1700000000/Yesterday.mp3?X-Plex-Token=tokenA"
        )

        assertEquals("plex_part_9001", studioAlbumTrackKey)
        assertEquals("plex_part_9002", greatestHitsTrackKey)
        assertNotEquals(studioAlbumTrackKey, greatestHitsTrackKey)
    }

    @Test
    fun fallsBackToTrackRatingKeyWhenStreamUrlHasNoPartSegment() {
        val playlist1Key = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-200",
            trackId = "plex-playlist-200-track-555-2",
            streamUrl = "http://192.168.1.10:32400/music/:/transcode/universal/start.mp3?X-Plex-Token=tokenA"
        )
        val playlist2Key = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-300",
            trackId = "plex-playlist-300-track-555-9",
            streamUrl = null
        )
        val differentAlbumKey = PlexTrackDeduplication.canonicalKey(
            bookId = "plex-playlist-300",
            trackId = "plex-playlist-300-track-777-9",
            streamUrl = null
        )

        assertEquals("plex_rk_555", playlist1Key)
        assertEquals(playlist1Key, playlist2Key)
        assertEquals("plex_rk_777", differentAlbumKey)
        assertNotEquals(playlist1Key, differentAlbumKey)
    }

    @Test
    fun returnsNullForLocalAndNonPlexTracks() {
        assertNull(
            PlexTrackDeduplication.canonicalKey(
                bookId = "local-12345",
                trackId = "local-12345-track-0",
                streamUrl = null
            )
        )
        assertNull(
            PlexTrackDeduplication.canonicalKey(
                bookId = "plex-100",
                trackId = "plex-100-unexpected-format",
                streamUrl = "http://192.168.1.10:32400/other/path"
            )
        )
    }
}
