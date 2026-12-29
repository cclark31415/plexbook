package com.chrisclark.plexbook.platform

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.LocalImportType
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.domain.model.Track
import kotlinx.coroutines.flow.StateFlow

interface AudioPlayerController {
    val playbackState: StateFlow<PlaybackState>
    val spectrumBands: StateFlow<SpectrumSnapshot>

    suspend fun loadBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        startTrackIndex: Int = 0,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        localOnly: Boolean = false
    )

    fun play()
    fun pause()
    fun togglePlayPause()
    fun seekTo(trackIndex: Int, positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun skipToNextChapter()
    fun skipToPreviousChapter()
    fun selectChapter(chapterIndex: Int)
    fun setPlaybackSpeed(speed: Float)
    fun persistCurrentPositionNow()
    fun stopAndClear()
    fun release()
}

interface DownloadController {
    val downloads: StateFlow<Map<String, DownloadProgress>>
    val trackDownloads: StateFlow<Map<String, DownloadProgress>>

    fun enqueueDownload(bookId: String)
    fun enqueueTrackDownload(bookId: String, trackId: String)
    fun cancelDownload(bookId: String)
    fun cancelTrackDownload(trackId: String)
    suspend fun deleteDownload(bookId: String)
    suspend fun deleteTrackDownload(bookId: String, trackId: String)
}

interface NetworkMonitor {
    val isOnline: StateFlow<Boolean>
}

interface ExternalBrowserLauncher {
    fun openUrl(url: String)
}

interface LocalFileImporter {
    /**
     * Imports selected audio file URIs (each becomes an audiobook or music item).
     * Returns the number of imported items.
     */
    suspend fun importFiles(
        uris: List<String>,
        importType: LocalImportType = LocalImportType.AUDIOBOOK
    ): Int

    /**
     * Imports a selected folder tree URI as a single audiobook or music album.
     * Returns the imported Book if successful.
     */
    suspend fun importFolder(
        treeUri: String,
        importType: LocalImportType = LocalImportType.AUDIOBOOK
    ): Book?
}

interface LocalFileByteReader {
    suspend fun readHeaderBytes(uri: String, maxBytes: Int): ByteArray?
    suspend fun readTailBytes(uri: String, maxBytes: Int): Pair<ByteArray, Long>?
    suspend fun readText(uri: String): String? = null
}

expect fun currentEpochMillis(): Long

expect fun findDownloadedTrackFile(
    folderPath: String,
    trackIndex: Int,
    container: String?,
    canonicalKey: String? = null
): String?
