package com.chrisclark.plexbook

import com.chrisclark.plexbook.platform.findDownloadedTrackFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SharedTrackFileLookupTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun findsSharedTrackFileAcrossAlbumAndMultiplePlaylistsWithoutCollidingWithDifferentAlbum() {
        val downloadsRoot = tempFolder.newFolder("downloads")
        val sharedDir = File(downloadsRoot, "shared_tracks").apply { mkdirs() }
        val sharedSongFile = File(sharedDir, "plex_part_9001.flac").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        val albumDir = File(downloadsRoot, "plex-album-100")
        val playlistADir = File(downloadsRoot, "plex-playlist-200")
        val playlistBDir = File(downloadsRoot, "plex-playlist-300")

        // Same song (same canonical key) resolves to the exact same shared file for album and both playlists
        assertEquals(
            sharedSongFile.absolutePath,
            findDownloadedTrackFile(albumDir.absolutePath, trackIndex = 0, container = "flac", canonicalKey = "plex_part_9001")
        )
        assertEquals(
            sharedSongFile.absolutePath,
            findDownloadedTrackFile(playlistADir.absolutePath, trackIndex = 3, container = "flac", canonicalKey = "plex_part_9001")
        )
        assertEquals(
            sharedSongFile.absolutePath,
            findDownloadedTrackFile(playlistBDir.absolutePath, trackIndex = 11, container = null, canonicalKey = "plex_part_9001")
        )

        // Same song title on a different album (different canonical key) does NOT resolve to the other album's file
        assertNull(
            findDownloadedTrackFile(playlistBDir.absolutePath, trackIndex = 0, container = "flac", canonicalKey = "plex_part_9002")
        )
    }

    @Test
    fun fallsBackToLegacyPerBookTrackFileAndIgnoresEmptyFiles() {
        val downloadsRoot = tempFolder.newFolder("downloads")
        val sharedDir = File(downloadsRoot, "shared_tracks").apply { mkdirs() }
        // Zero-byte partial shared file should be ignored
        File(sharedDir, "plex_part_1234.mp3").createNewFile()

        val legacyBookDir = File(downloadsRoot, "plex-500").apply { mkdirs() }
        val legacyTrackFile = File(legacyBookDir, "track_002.mp3").apply {
            writeBytes(byteArrayOf(9, 8, 7))
        }

        assertEquals(
            legacyTrackFile.absolutePath,
            findDownloadedTrackFile(legacyBookDir.absolutePath, trackIndex = 2, container = "mp3", canonicalKey = "plex_part_1234")
        )
    }
}
