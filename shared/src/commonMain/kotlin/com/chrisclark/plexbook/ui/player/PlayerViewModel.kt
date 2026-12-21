package com.chrisclark.plexbook.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.AppPreferences
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.platform.AudioPlayerController
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.NetworkMonitor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlayerUiState(
    val playbackState: PlaybackState = PlaybackState(),
    val preferences: AppPreferences = AppPreferences(),
    val downloads: Map<String, DownloadProgress> = emptyMap(),
    val isOnline: Boolean = true,
    val isLoadingBook: Boolean = false
) {
    val activeDownload: DownloadProgress?
        get() = playbackState.book?.id?.let { downloads[it] }
}

class PlayerViewModel(
    private val libraryRepository: LibraryRepository,
    private val audioPlayerController: AudioPlayerController,
    private val downloadController: DownloadController,
    private val preferencesRepository: PreferencesRepository,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    companion object {
        val SPEED_STEPS: List<Float> = (1..12).map { it * 0.25f } // 0.25x .. 3.0x
    }

    private val _isLoadingBook = MutableStateFlow(false)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _navigateToLibrary = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateToLibrary: SharedFlow<Unit> = _navigateToLibrary.asSharedFlow()

    val spectrumBands: StateFlow<FloatArray> = audioPlayerController.spectrumBands

    val uiState: StateFlow<PlayerUiState> = combine(
        audioPlayerController.playbackState,
        preferencesRepository.preferences,
        downloadController.downloads,
        networkMonitor.isOnline,
        _isLoadingBook
    ) { playback, prefs, downloads, online, loading ->
        PlayerUiState(
            playbackState = playback,
            preferences = prefs,
            downloads = downloads,
            isOnline = online,
            isLoadingBook = loading
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(isOnline = networkMonitor.isOnline.value)
    )

    fun openBook(bookId: String, autoPlay: Boolean = true) {
        val currentBook = audioPlayerController.playbackState.value.book
        if (currentBook?.id == bookId) {
            if (!networkMonitor.isOnline.value && !currentBook.isLocallyAvailable) {
                _messages.tryEmit("Offline mode: only locally stored books can be played.")
                _navigateToLibrary.tryEmit(Unit)
                return
            }
            if (autoPlay && !audioPlayerController.playbackState.value.isPlaying) {
                audioPlayerController.play()
            }
            return
        }
        viewModelScope.launch {
            _isLoadingBook.value = true
            runCatching {
                val bookMeta = libraryRepository.getBookById(bookId)
                    ?: throw IllegalStateException("Book not found")
                if (!networkMonitor.isOnline.value && !bookMeta.isLocallyAvailable) {
                    _navigateToLibrary.tryEmit(Unit)
                    throw IllegalStateException("Offline mode: only locally stored books can be played.")
                }
                val details = libraryRepository.loadBookDetails(bookId)
                    ?: throw IllegalStateException("Book not found")
                if (details.tracks.isEmpty()) {
                    throw IllegalStateException("No playable audio tracks available")
                }
                val startTrack = details.position?.trackIndex ?: 0
                val startPos = details.position?.positionMs ?: 0L
                audioPlayerController.loadBook(
                    book = details.book,
                    tracks = details.tracks,
                    chapters = details.chapters,
                    startTrackIndex = startTrack,
                    startPositionMs = startPos,
                    autoPlay = autoPlay
                )
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Unable to open audiobook")
            }
            _isLoadingBook.value = false
        }
    }

    fun togglePlayPause() = audioPlayerController.togglePlayPause()

    fun rewind30Seconds() = audioPlayerController.seekBy(-30_000L)

    fun forward30Seconds() = audioPlayerController.seekBy(30_000L)

    fun previousChapter() = audioPlayerController.skipToPreviousChapter()

    fun nextChapter() = audioPlayerController.skipToNextChapter()

    fun selectChapter(chapterIndex: Int) = audioPlayerController.selectChapter(chapterIndex)

    fun seekToFraction(fraction: Float) {
        val current = uiState.value
        val target = ChapterTimeCalculator.resolveSeekTarget(
            state = current.playbackState,
            scope = current.preferences.progressScope,
            fraction = fraction
        )
        audioPlayerController.seekTo(target.trackIndex, target.positionMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        audioPlayerController.setPlaybackSpeed(speed)
        viewModelScope.launch {
            preferencesRepository.setPlaybackSpeed(speed)
        }
    }

    fun toggleSpectrum() {
        viewModelScope.launch {
            val current = preferencesRepository.preferences.first().spectrumEnabled
            preferencesRepository.setSpectrumEnabled(!current)
        }
    }

    fun toggleProgressScope() {
        viewModelScope.launch {
            val current = preferencesRepository.preferences.first().progressScope
            val next = if (current == ProgressScope.CURRENT_CHAPTER) {
                ProgressScope.TOTAL_BOOK
            } else {
                ProgressScope.CURRENT_CHAPTER
            }
            preferencesRepository.setProgressScope(next)
            _messages.tryEmit(
                if (next == ProgressScope.CURRENT_CHAPTER) "Progress bar: Current Chapter"
                else "Progress bar: Total Book"
            )
        }
    }

    fun toggleTimeDisplayMode() {
        viewModelScope.launch {
            val current = preferencesRepository.preferences.first().timeDisplayMode
            val next = if (current == TimeDisplayMode.TOTAL) {
                TimeDisplayMode.REMAINING
            } else {
                TimeDisplayMode.TOTAL
            }
            preferencesRepository.setTimeDisplayMode(next)
            _messages.tryEmit(
                if (next == TimeDisplayMode.REMAINING) "Time display: Remaining"
                else "Time display: Total"
            )
        }
    }

    fun downloadCurrentBook() {
        val book = uiState.value.playbackState.book ?: return
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Cannot download while offline")
            return
        }
        downloadController.enqueueDownload(book.id)
        _messages.tryEmit("Downloading \"${book.title}\"...")
    }

    fun cancelDownload(bookId: String) {
        downloadController.cancelDownload(bookId)
        _messages.tryEmit("Download cancelled")
    }

    fun deleteDownloadedBook(bookId: String) {
        viewModelScope.launch {
            val current = audioPlayerController.playbackState.value
            val isDeletingActiveBook = current.book?.id == bookId
            if (isDeletingActiveBook) {
                audioPlayerController.persistCurrentPositionNow()
            }
            downloadController.deleteDownload(bookId)
            _messages.tryEmit("Downloaded files permanently removed")

            if (isDeletingActiveBook) {
                if (networkMonitor.isOnline.value) {
                    // Online: seamlessly fall back to streaming from Plex
                    val details = libraryRepository.loadBookDetails(bookId)
                    if (details != null && details.tracks.isNotEmpty()) {
                        audioPlayerController.loadBook(
                            book = details.book,
                            tracks = details.tracks,
                            chapters = details.chapters,
                            startTrackIndex = current.currentTrackIndex,
                            startPositionMs = current.currentPositionMs,
                            autoPlay = current.isPlaying
                        )
                    } else {
                        audioPlayerController.stopAndClear()
                        _navigateToLibrary.tryEmit(Unit)
                    }
                } else {
                    // Offline: stop local playback of deleted file and return to library
                    audioPlayerController.stopAndClear()
                    _navigateToLibrary.tryEmit(Unit)
                }
            }
        }
    }

    fun persistPositionNow() {
        audioPlayerController.persistCurrentPositionNow()
    }
}
