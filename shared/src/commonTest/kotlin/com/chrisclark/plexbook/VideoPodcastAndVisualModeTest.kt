package com.chrisclark.plexbook

import com.chrisclark.plexbook.data.parser.PodcastFeedParser
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.PlayerVisualMode
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.ui.player.availableVisualModes
import com.chrisclark.plexbook.ui.player.nextVisualMode
import com.chrisclark.plexbook.ui.player.resolveEffectiveVisualMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoPodcastAndVisualModeTest {

    @Test
    fun feedParserPreservesVideoEnclosuresAndContainers() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Tech Video Podcast</title>
                <item>
                  <guid>vid-1</guid>
                  <title>Episode 1 (MP4)</title>
                  <enclosure url="https://cdn.example.com/shows/ep1.mp4?token=abc" type="video/mp4" />
                  <pubDate>Tue, 20 Feb 2024 12:00:00 +0000</pubDate>
                </item>
                <item>
                  <guid>vid-2</guid>
                  <title>Episode 2 (Media RSS with thumbnail first)</title>
                  <media:content url="https://cdn.example.com/thumb.jpg" type="image/jpeg" />
                  <media:content url="https://cdn.example.com/stream/episode2" type="video/quicktime" />
                  <pubDate>Mon, 19 Feb 2024 12:00:00 +0000</pubDate>
                </item>
                <item>
                  <guid>aud-3</guid>
                  <title>Episode 3 (Audio M4A)</title>
                  <enclosure url="https://cdn.example.com/shows/ep3" type="audio/mp4" />
                  <pubDate>Sun, 18 Feb 2024 12:00:00 +0000</pubDate>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = PodcastFeedParser.parse(xml)
        assertEquals(3, parsed.episodes.size)

        val ep1 = parsed.episodes[0]
        assertEquals("mp4", ep1.container)
        assertTrue(ep1.audioUrl.contains("ep1.mp4"))

        val ep2 = parsed.episodes[1]
        assertEquals("mov", ep2.container)
        assertEquals("https://cdn.example.com/stream/episode2", ep2.audioUrl)

        val ep3 = parsed.episodes[2]
        assertEquals("m4a", ep3.container)
    }

    @Test
    fun trackAndPlaybackStateDetectVideoMedia() {
        val mp4Track = Track(
            id = "t1",
            bookId = "pod-1",
            trackIndex = 0,
            title = "Video Ep",
            durationMs = 60_000L,
            container = "mp4"
        )
        val mp3Track = Track(
            id = "t2",
            bookId = "pod-1",
            trackIndex = 1,
            title = "Audio Ep",
            durationMs = 60_000L,
            container = "mp3"
        )
        val urlVideoTrack = Track(
            id = "t3",
            bookId = "pod-1",
            trackIndex = 2,
            title = "WebM Ep",
            durationMs = 60_000L,
            streamUrl = "https://cdn.example.com/video.webm?sig=1"
        )

        assertTrue(mp4Track.isVideoMedia)
        assertFalse(mp3Track.isVideoMedia)
        assertTrue(urlVideoTrack.isVideoMedia)

        assertTrue(PlaybackState(tracks = listOf(mp4Track), currentTrackIndex = 0).isVideoAvailable)
        assertFalse(PlaybackState(tracks = listOf(mp3Track), currentTrackIndex = 0).isVideoAvailable)
        // Runtime ExoPlayer detection enables video even when container metadata was unknown/audio
        assertTrue(
            PlaybackState(
                tracks = listOf(mp3Track),
                currentTrackIndex = 0,
                hasVideoTrack = true
            ).isVideoAvailable
        )
    }

    @Test
    fun visualModeCyclesArtSpectrumVideoAndFallsBackForAudioOnly() {
        // Video-capable file cycles Art -> Spectrum -> Video -> Art
        assertEquals(
            PlayerVisualMode.SPECTRUM,
            nextVisualMode(PlayerVisualMode.ARTWORK, isVideoAvailable = true)
        )
        assertEquals(
            PlayerVisualMode.VIDEO,
            nextVisualMode(PlayerVisualMode.SPECTRUM, isVideoAvailable = true)
        )
        assertEquals(
            PlayerVisualMode.ARTWORK,
            nextVisualMode(PlayerVisualMode.VIDEO, isVideoAvailable = true)
        )

        // Audio-only file toggles Art <-> Spectrum
        assertEquals(
            PlayerVisualMode.SPECTRUM,
            nextVisualMode(PlayerVisualMode.ARTWORK, isVideoAvailable = false)
        )
        assertEquals(
            PlayerVisualMode.ARTWORK,
            nextVisualMode(PlayerVisualMode.SPECTRUM, isVideoAvailable = false)
        )

        // Effective visual mode uses Video only when video is available and requested
        assertEquals(
            PlayerVisualMode.VIDEO,
            resolveEffectiveVisualMode(
                isVideoAvailable = true,
                videoDisplayRequested = true,
                spectrumEnabled = false
            )
        )
        assertEquals(
            PlayerVisualMode.ARTWORK,
            resolveEffectiveVisualMode(
                isVideoAvailable = false,
                videoDisplayRequested = true,
                spectrumEnabled = false
            )
        )
        assertEquals(
            PlayerVisualMode.SPECTRUM,
            resolveEffectiveVisualMode(
                isVideoAvailable = false,
                videoDisplayRequested = true,
                spectrumEnabled = true
            )
        )

        // Visual mode choices: Art & Spectrum for non-video; Art, Spectrum & Video for video
        assertEquals(
            listOf(PlayerVisualMode.ARTWORK, PlayerVisualMode.SPECTRUM),
            availableVisualModes(isVideoAvailable = false)
        )
        assertEquals(
            listOf(PlayerVisualMode.ARTWORK, PlayerVisualMode.SPECTRUM, PlayerVisualMode.VIDEO),
            availableVisualModes(isVideoAvailable = true)
        )
    }

    @Test
    fun audioOnlyMp4AndPlexM4bAreNotTreatedAsVideo() {
        val plexAudiobook = Book(
            id = "plex:1",
            source = BookSource.PLEX,
            title = "Dune",
            sortTitle = "Dune",
            author = "Frank Herbert"
        )
        // Plex commonly reports container="mp4" for M4B audiobooks and M4A tracks
        val plexM4bWithMp4Container = Track(
            id = "plex:1-track-0",
            bookId = plexAudiobook.id,
            trackIndex = 0,
            title = "Dune",
            durationMs = 3_600_000L,
            container = "mp4",
            streamUrl = "https://plex.example.com/library/parts/1/1/file.m4b?X-Plex-Token=abc"
        )
        assertFalse(plexM4bWithMp4Container.isVideoMedia)
        assertFalse(
            PlaybackState(
                book = plexAudiobook,
                tracks = listOf(plexM4bWithMp4Container),
                currentTrackIndex = 0
            ).isVideoAvailable
        )

        // Even an already-downloaded Plex track saved as .mp4 without a video stream is not video
        val plexDownloadedMp4 = Track(
            id = "plex:1-track-1",
            bookId = plexAudiobook.id,
            trackIndex = 0,
            title = "Track",
            durationMs = 120_000L,
            container = "mp4",
            localUri = "/data/downloads/000.mp4"
        )
        assertFalse(
            PlaybackState(
                book = plexAudiobook,
                tracks = listOf(plexDownloadedMp4),
                currentTrackIndex = 0
            ).isVideoAvailable
        )

        // Audio-only podcast MP4 stops offering Video once ExoPlayer inspects tracks
        val audioOnlyMp4 = Track(
            id = "pod:ep:1",
            bookId = "pod-1",
            trackIndex = 0,
            title = "Audio MP4",
            durationMs = 60_000L,
            container = "mp4"
        )
        assertFalse(
            PlaybackState(
                tracks = listOf(audioOnlyMp4),
                currentTrackIndex = 0,
                hasVideoTrack = false,
                tracksInspected = true
            ).isVideoAvailable
        )
        assertTrue(
            PlaybackState(
                tracks = listOf(audioOnlyMp4),
                currentTrackIndex = 0,
                hasVideoTrack = true,
                tracksInspected = true
            ).isVideoAvailable
        )

        // Podcast RSS enclosure with explicit audio/mp4 MIME type is inferred as m4a (non-video)
        assertEquals(
            "m4a",
            PodcastFeedParser.inferAudioContainer("https://cdn.example.com/ep.mp4", "audio/mp4")
        )
        assertEquals(
            "mp4",
            PodcastFeedParser.inferAudioContainer("https://cdn.example.com/ep.mp4", "video/mp4")
        )
    }
}
