package com.chrisclark.plexbook.platform

import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.Chapter
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.LocalImportType
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

class IosNetworkMonitor : NetworkMonitor {
    private val _isOnline = MutableStateFlow(true)
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()
}

class IosExternalBrowserLauncher : ExternalBrowserLauncher {
    override fun openUrl(url: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(nsUrl, emptyMap<Any?, Any?>(), null)
    }
}

class IosLocalFileByteReader : LocalFileByteReader {
    override suspend fun readHeaderBytes(uri: String, maxBytes: Int): ByteArray? = null
    override suspend fun readTailBytes(uri: String, maxBytes: Int): Pair<ByteArray, Long>? = null
}

class IosLocalFileImporter : LocalFileImporter {
    override suspend fun importFiles(uris: List<String>, importType: LocalImportType): Int = 0
    override suspend fun importFolder(treeUri: String, importType: LocalImportType): Book? = null
}

class IosDownloadController : DownloadController {
    private val _downloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val downloads: StateFlow<Map<String, DownloadProgress>> = _downloads.asStateFlow()
    private val _trackDownloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    override val trackDownloads: StateFlow<Map<String, DownloadProgress>> = _trackDownloads.asStateFlow()
    override fun enqueueDownload(bookId: String) {}
    override fun enqueueTrackDownload(bookId: String, trackId: String) {}
    override fun cancelDownload(bookId: String) {}
    override fun cancelTrackDownload(trackId: String) {}
    override suspend fun deleteDownload(bookId: String) {}
    override suspend fun deleteTrackDownload(bookId: String, trackId: String) {}
}

class IosAudioPlayerController : AudioPlayerController {
    private val _playbackState = MutableStateFlow(PlaybackState())
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _spectrumBands = MutableStateFlow(SpectrumSnapshot.empty())
    override val spectrumBands: StateFlow<SpectrumSnapshot> = _spectrumBands.asStateFlow()

    override suspend fun loadBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        startTrackIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean,
        localOnly: Boolean
    ) {
        _playbackState.value = PlaybackState(
            book = book,
            tracks = tracks,
            chapters = chapters,
            currentTrackIndex = startTrackIndex,
            currentPositionMs = startPositionMs,
            isPlaying = autoPlay
        )
    }

    override fun play() {
        _playbackState.value = _playbackState.value.copy(isPlaying = true)
    }

    override fun pause() {
        _playbackState.value = _playbackState.value.copy(isPlaying = false)
    }

    override fun togglePlayPause() {
        _playbackState.value = _playbackState.value.copy(isPlaying = !_playbackState.value.isPlaying)
    }

    override fun seekTo(trackIndex: Int, positionMs: Long) {
        _playbackState.value = _playbackState.value.copy(
            currentTrackIndex = trackIndex,
            currentPositionMs = positionMs
        )
    }

    override fun seekBy(deltaMs: Long) {
        val next = (_playbackState.value.currentPositionMs + deltaMs).coerceAtLeast(0L)
        _playbackState.value = _playbackState.value.copy(currentPositionMs = next)
    }

    override fun skipToNextChapter() {}
    override fun skipToPreviousChapter() {}
    override fun selectChapter(chapterIndex: Int) {}
    override fun setPlaybackSpeed(speed: Float) {
        _playbackState.value = _playbackState.value.copy(playbackSpeed = speed)
    }

    override fun persistCurrentPositionNow() {}
    override fun stopAndClear() {
        _playbackState.value = PlaybackState()
    }
    override fun release() {}
}
