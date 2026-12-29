package com.chrisclark.plexbook.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.AppPreferences
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.PODCAST_NOW_PLAYING_BOOK_ID
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.PlayerVisualMode
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.platform.AudioPlayerController
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.NetworkMonitor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class PlayerMode {
    BOOKS,
    MUSIC,
    PODCASTS
}

data class PlayerUiState(
    val playbackState: PlaybackState = PlaybackState(),
    val preferences: AppPreferences = AppPreferences(),
    val downloads: Map<String, DownloadProgress> = emptyMap(),
    val trackDownloads: Map<String, DownloadProgress> = emptyMap(),
    val liveTracks: List<Track> = emptyList(),
    val isOnline: Boolean = true,
    val isLoadingBook: Boolean = false,
    val hasAudiobooks: Boolean = false,
    val hasMusic: Boolean = false,
    val hasPodcasts: Boolean = false,
    val lastAudiobook: Book? = null,
    val lastMusicItem: Book? = null,
    val lastPodcast: Book? = null,
    val isVideoDisplayRequested: Boolean = false
) {
    val activeDownload: DownloadProgress?
        get() = playbackState.book?.id?.let { downloads[it] }

    val isVideoAvailable: Boolean
        get() = playbackState.isVideoAvailable

    val effectiveVisualMode: PlayerVisualMode
        get() = resolveEffectiveVisualMode(
            isVideoAvailable = isVideoAvailable,
            videoDisplayRequested = isVideoDisplayRequested,
            spectrumEnabled = preferences.spectrumEnabled
        )

    val activeMode: PlayerMode?
        get() = when {
            playbackState.book == null -> null
            playbackState.book.isPodcastItem -> PlayerMode.PODCASTS
            playbackState.book.isMusicOrPlaylist -> PlayerMode.MUSIC
            else -> PlayerMode.BOOKS
        }

    val availableModes: List<PlayerMode>
        get() = buildList {
            if (hasAudiobooks || activeMode == PlayerMode.BOOKS) add(PlayerMode.BOOKS)
            if (hasMusic || activeMode == PlayerMode.MUSIC) add(PlayerMode.MUSIC)
            if (hasPodcasts || activeMode == PlayerMode.PODCASTS) add(PlayerMode.PODCASTS)
        }

    val hasMultipleModes: Boolean
        get() = availableModes.size >= 2

    val effectiveTracks: List<Track>
        get() {
            if (playbackState.tracks.isEmpty()) return liveTracks
            if (liveTracks.isEmpty()) return playbackState.tracks
            val liveById = liveTracks.associateBy { it.id }
            return playbackState.tracks.map { track ->
                val live = liveById[track.id] ?: return@map track
                when {
                    !live.localUri.isNullOrBlank() -> live
                    !track.localUri.isNullOrBlank() -> live.copy(localUri = track.localUri)
                    else -> live
                }
            }
        }

    val downloadedTrackCount: Int
        get() = effectiveTracks.count { !it.localUri.isNullOrBlank() }

    val areAllTracksDownloaded: Boolean
        get() = if (effectiveTracks.isNotEmpty()) {
            downloadedTrackCount == effectiveTracks.size
        } else {
            playbackState.book?.isDownloaded == true
        }

    val currentTrackWithLiveDownload: Track?
        get() {
            val activeTrack = playbackState.currentTrack ?: return null
            val live = liveTracks.firstOrNull { it.id == activeTrack.id } ?: return activeTrack
            return when {
                !live.localUri.isNullOrBlank() -> live
                !activeTrack.localUri.isNullOrBlank() -> live.copy(localUri = activeTrack.localUri)
                else -> live
            }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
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
    private val _videoDisplayRequested = MutableStateFlow(false)
    private var suppressNextPodcastFinishNotice = false
    private var activeBookLocalOnly = false

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _navigateToLibrary = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateToLibrary: SharedFlow<Unit> = _navigateToLibrary.asSharedFlow()

    init {
        viewModelScope.launch {
            var previousBook: Book? = null
            audioPlayerController.playbackState.collect { state ->
                val currentBook = state.book
                if (previousBook?.isPodcastItem == true && currentBook == null && !_isLoadingBook.value) {
                    if (suppressNextPodcastFinishNotice) {
                        suppressNextPodcastFinishNotice = false
                    } else if (state.clearedByPodcastFinish) {
                        _messages.tryEmit("Episode finished — archived and removed.")
                        _navigateToLibrary.tryEmit(Unit)
                    } else {
                        _navigateToLibrary.tryEmit(Unit)
                    }
                }
                previousBook = currentBook
            }
        }
    }

    val spectrumBands: StateFlow<SpectrumSnapshot> = audioPlayerController.spectrumBands

    private val activeBookIdFlow = audioPlayerController.playbackState
        .map { it.book?.id }
        .distinctUntilChanged()

    private val liveBookFlow = activeBookIdFlow.flatMapLatest { bookId ->
        if (bookId == null) flowOf(null) else libraryRepository.observeBook(bookId).map { it?.book }
    }

    private val liveTracksFlow = activeBookIdFlow.flatMapLatest { bookId ->
        if (bookId == null) flowOf(emptyList()) else libraryRepository.observeTracksForBook(bookId)
    }

    private data class SwitchModeSummary(
        val hasAudiobooks: Boolean,
        val hasMusic: Boolean,
        val hasPodcasts: Boolean,
        val lastAudiobook: Book?,
        val lastMusicItem: Book?,
        val lastPodcast: Book?
    )

    private val switchModeSummaryFlow = combine(
        libraryRepository.observeAllBooks(),
        libraryRepository.observePodcastNowPlayingItems(),
        preferencesRepository.preferences,
        networkMonitor.isOnline
    ) { allBooks, podcastNowPlayingItems, prefs, online ->
        val audiobooks = allBooks.filter { it.book.isAudiobookLibraryItem }
        val musicItems = allBooks.filter { it.book.isMusicOrPlaylist }
        val podcasts = allBooks.filter { it.book.isPodcastItem }
        val availableAudiobooks = if (online) audiobooks else audiobooks.filter { it.book.isLocallyAvailable }
        val availableMusic = if (online) musicItems else musicItems.filter { it.book.isLocallyAvailable }
        val availablePodcasts = if (online) podcasts else podcasts.filter { it.book.isLocallyAvailable }

        val resolvedAudiobook = prefs.lastPlayedAudiobookId
            ?.let { id -> availableAudiobooks.firstOrNull { it.book.id == id }?.book }
            ?: availableAudiobooks
                .filter { it.position != null }
                .maxByOrNull { it.position?.updatedAt ?: 0L }
                ?.book

        val resolvedMusic = prefs.lastPlayedMusicId
            ?.let { id -> availableMusic.firstOrNull { it.book.id == id }?.book }
            ?: availableMusic
                .filter { it.position != null }
                .maxByOrNull { it.position?.updatedAt ?: 0L }
                ?.book

        val resolvedPodcast = resolveLastPodcastTarget(
            lastPlayedPodcastId = prefs.lastPlayedPodcastId,
            availablePodcasts = availablePodcasts,
            nowPlayingItems = podcastNowPlayingItems,
            isOnline = online
        )

        SwitchModeSummary(
            hasAudiobooks = audiobooks.isNotEmpty(),
            hasMusic = musicItems.isNotEmpty(),
            hasPodcasts = podcasts.isNotEmpty() || podcastNowPlayingItems.isNotEmpty(),
            lastAudiobook = resolvedAudiobook,
            lastMusicItem = resolvedMusic,
            lastPodcast = resolvedPodcast
        )
    }.distinctUntilChanged()

    private data class PlayerCoreSnapshot(
        val playback: PlaybackState,
        val liveTracks: List<Track>,
        val prefs: AppPreferences,
        val switchSummary: SwitchModeSummary
    )

    private data class PlayerFlagsSnapshot(
        val isOnline: Boolean,
        val isLoadingBook: Boolean,
        val isVideoDisplayRequested: Boolean
    )

    val uiState: StateFlow<PlayerUiState> = combine(
        combine(
            audioPlayerController.playbackState,
            liveBookFlow,
            liveTracksFlow,
            preferencesRepository.preferences,
            switchModeSummaryFlow
        ) { playback, liveBook, liveTracks, prefs, switchSummary ->
            val mergedPlayback = if (liveBook != null && playback.book?.id == liveBook.id) {
                playback.copy(book = liveBook)
            } else {
                playback
            }
            PlayerCoreSnapshot(mergedPlayback, liveTracks, prefs, switchSummary)
        },
        downloadController.downloads,
        downloadController.trackDownloads,
        combine(
            networkMonitor.isOnline,
            _isLoadingBook,
            _videoDisplayRequested
        ) { online, loading, videoRequested ->
            PlayerFlagsSnapshot(online, loading, videoRequested)
        }
    ) { core, downloads, trackDownloads, flags ->
        PlayerUiState(
            playbackState = core.playback,
            preferences = core.prefs,
            downloads = downloads,
            trackDownloads = trackDownloads,
            liveTracks = core.liveTracks,
            isOnline = flags.isOnline,
            isLoadingBook = flags.isLoadingBook,
            hasAudiobooks = core.switchSummary.hasAudiobooks,
            hasMusic = core.switchSummary.hasMusic,
            hasPodcasts = core.switchSummary.hasPodcasts,
            lastAudiobook = core.switchSummary.lastAudiobook,
            lastMusicItem = core.switchSummary.lastMusicItem,
            lastPodcast = core.switchSummary.lastPodcast,
            isVideoDisplayRequested = flags.isVideoDisplayRequested
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(isOnline = networkMonitor.isOnline.value)
    )

    suspend fun restoreLastPlayedBookIfAvailable(): Boolean {
        val currentBook = audioPlayerController.playbackState.value.book
        if (currentBook != null) {
            val hasLocalTrack = currentBook.isLocallyAvailable ||
                currentBook.isVirtualPlaylistAlbum ||
                audioPlayerController.playbackState.value.tracks.any { it.isDownloaded }
            return networkMonitor.isOnline.value || hasLocalTrack
        }
        val lastBookId = preferencesRepository.preferences.first().lastPlayedBookId
            ?.takeIf { it.isNotBlank() }
            ?: return false
        val bookMeta = libraryRepository.getBookById(lastBookId) ?: return false
        if (!networkMonitor.isOnline.value && !bookMeta.isLocallyAvailable && !bookMeta.isVirtualPlaylistAlbum) {
            val offlineDetails = libraryRepository.loadBookDetails(lastBookId, localOnly = true)
            if (offlineDetails == null || offlineDetails.tracks.none { it.isDownloaded }) {
                return false
            }
        }
        openBook(lastBookId, autoPlay = false, silentFailure = true)
        return true
    }

    fun openBook(
        bookId: String,
        autoPlay: Boolean = true,
        silentFailure: Boolean = false,
        startTrackIndex: Int? = null,
        localOnly: Boolean = false
    ) {
        val currentState = audioPlayerController.playbackState.value
        val currentBook = currentState.book
        if (currentBook?.id == bookId &&
            startTrackIndex == null &&
            !currentBook.isPodcastNowPlayingQueue &&
            activeBookLocalOnly == localOnly
        ) {
            val hasLocalTrack = currentBook.isLocallyAvailable ||
                currentBook.isVirtualPlaylistAlbum ||
                currentState.tracks.any { it.isDownloaded }
            if (!networkMonitor.isOnline.value && !hasLocalTrack) {
                if (!silentFailure) {
                    _messages.tryEmit("Offline mode: only locally stored items can be played.")
                }
                _navigateToLibrary.tryEmit(Unit)
                return
            }
            if (autoPlay && !currentState.isPlaying) {
                audioPlayerController.play()
            }
            return
        }
        _isLoadingBook.value = true
        viewModelScope.launch {
            runCatching {
                val bookMeta = libraryRepository.getBookById(bookId)
                    ?: throw IllegalStateException("Item not found")
                val details = libraryRepository.loadBookDetails(bookId, localOnly = localOnly)
                    ?: throw IllegalStateException("Item not found")
                if (details.tracks.isEmpty()) {
                    throw IllegalStateException("No playable audio tracks available")
                }
                val startTrack = (startTrackIndex ?: details.position?.trackIndex ?: 0)
                    .coerceIn(0, details.tracks.lastIndex)
                val targetTrack = details.tracks[startTrack]
                val isTargetOfflineAvailable = bookMeta.isLocallyAvailable || targetTrack.isDownloaded
                if (!networkMonitor.isOnline.value && !isTargetOfflineAvailable) {
                    _navigateToLibrary.tryEmit(Unit)
                    throw IllegalStateException("Offline mode: only locally stored items can be played.")
                }
                preferencesRepository.setLastPlayedBookId(bookId)
                when {
                    details.book.isPodcastItem -> preferencesRepository.setLastPlayedPodcastId(bookId)
                    details.book.isMusicOrPlaylist -> preferencesRepository.setLastPlayedMusicId(bookId)
                    else -> preferencesRepository.setLastPlayedAudiobookId(bookId)
                }
                val startPos = if (details.book.isPodcastNowPlayingQueue || (startTrackIndex != null && details.book.isPodcastItem)) {
                    targetTrack.positionMs.coerceAtLeast(0L)
                } else if (startTrackIndex != null) {
                    0L
                } else {
                    details.position?.positionMs ?: 0L
                }
                activeBookLocalOnly = localOnly
                audioPlayerController.loadBook(
                    book = details.book,
                    tracks = details.tracks,
                    chapters = details.chapters,
                    startTrackIndex = startTrack,
                    startPositionMs = startPos,
                    autoPlay = autoPlay,
                    localOnly = localOnly
                )
            }.onFailure { err ->
                if (!silentFailure) {
                    _messages.tryEmit(err.message ?: "Unable to open item")
                    if (audioPlayerController.playbackState.value.book == null) {
                        _navigateToLibrary.tryEmit(Unit)
                    }
                }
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
        val scope = ChapterTimeCalculator.effectiveProgressScope(
            state = current.playbackState,
            preferredScope = current.preferences.progressScope
        )
        val target = ChapterTimeCalculator.resolveSeekTarget(
            state = current.playbackState,
            scope = scope,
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

    fun selectVisualMode(mode: PlayerVisualMode) {
        when (mode) {
            PlayerVisualMode.VIDEO -> {
                _videoDisplayRequested.value = true
            }
            PlayerVisualMode.SPECTRUM -> {
                _videoDisplayRequested.value = false
                viewModelScope.launch {
                    preferencesRepository.setSpectrumEnabled(true)
                }
            }
            PlayerVisualMode.ARTWORK -> {
                _videoDisplayRequested.value = false
                viewModelScope.launch {
                    preferencesRepository.setSpectrumEnabled(false)
                }
            }
        }
    }

    fun toggleSpectrum() {
        val current = uiState.value
        val next = nextVisualMode(
            current = current.effectiveVisualMode,
            isVideoAvailable = current.isVideoAvailable
        )
        selectVisualMode(next)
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
        if (book.isVirtualPlaylistAlbum) return
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Cannot download while offline")
            return
        }
        downloadController.enqueueDownload(book.id)
        _messages.tryEmit("Downloading \"${book.title}\"...")
    }

    fun downloadTrack(trackId: String) {
        val book = uiState.value.playbackState.book ?: return
        if (book.isVirtualPlaylistAlbum) return
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Cannot download while offline")
            return
        }
        val track = uiState.value.effectiveTracks.firstOrNull { it.id == trackId }
        downloadController.enqueueTrackDownload(book.id, trackId)
        val label = track?.title?.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: "song"
        _messages.tryEmit("Downloading $label...")
    }

    fun cancelDownload(bookId: String) {
        downloadController.cancelDownload(bookId)
        _messages.tryEmit("Download cancelled")
    }

    fun cancelTrackDownload(trackId: String) {
        downloadController.cancelTrackDownload(trackId)
        _messages.tryEmit("Song download cancelled")
    }

    fun deleteDownloadedTrack(trackId: String) {
        val book = uiState.value.playbackState.book ?: return
        if (book.isVirtualPlaylistAlbum ||
            (book.isMusicLibraryItem && uiState.value.liveTracks.firstOrNull { it.id == trackId }?.isDownloaded != true)
        ) {
            _messages.tryEmit("Track is stored via a downloaded playlist")
            return
        }
        viewModelScope.launch {
            val current = audioPlayerController.playbackState.value
            val isDeletingActiveTrack = current.currentTrack?.id == trackId
            if (isDeletingActiveTrack) {
                audioPlayerController.persistCurrentPositionNow()
            }
            downloadController.deleteTrackDownload(book.id, trackId)
            _messages.tryEmit("Downloaded song removed")

            if (!networkMonitor.isOnline.value) {
                val details = libraryRepository.loadBookDetails(book.id, localOnly = activeBookLocalOnly)
                if (details == null || details.tracks.isEmpty()) {
                    suppressNextPodcastFinishNotice = true
                    audioPlayerController.stopAndClear()
                    _navigateToLibrary.tryEmit(Unit)
                } else if (isDeletingActiveTrack) {
                    audioPlayerController.loadBook(
                        book = details.book,
                        tracks = details.tracks,
                        chapters = details.chapters,
                        startTrackIndex = 0,
                        startPositionMs = 0L,
                        autoPlay = false,
                        localOnly = activeBookLocalOnly
                    )
                }
            } else if (isDeletingActiveTrack) {
                val details = libraryRepository.loadBookDetails(book.id, localOnly = activeBookLocalOnly)
                if (details != null && details.tracks.isNotEmpty()) {
                    audioPlayerController.loadBook(
                        book = details.book,
                        tracks = details.tracks,
                        chapters = details.chapters,
                        startTrackIndex = current.currentTrackIndex.coerceIn(0, details.tracks.lastIndex),
                        startPositionMs = current.currentPositionMs,
                        autoPlay = current.isPlaying,
                        localOnly = activeBookLocalOnly
                    )
                }
            }
        }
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
                    val details = libraryRepository.loadBookDetails(bookId, localOnly = activeBookLocalOnly)
                    if (details != null && details.tracks.isNotEmpty()) {
                        audioPlayerController.loadBook(
                            book = details.book,
                            tracks = details.tracks,
                            chapters = details.chapters,
                            startTrackIndex = current.currentTrackIndex.coerceIn(0, details.tracks.lastIndex),
                            startPositionMs = current.currentPositionMs,
                            autoPlay = current.isPlaying,
                            localOnly = activeBookLocalOnly
                        )
                    } else {
                        suppressNextPodcastFinishNotice = true
                        audioPlayerController.stopAndClear()
                        _navigateToLibrary.tryEmit(Unit)
                    }
                } else {
                    // Offline: stop local playback of deleted file and return to library
                    suppressNextPodcastFinishNotice = true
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

/**
 * Resolves which podcast playback target should be opened when switching to Podcasts from the
 * player mode switcher. Respects the virtual [PODCAST_NOW_PLAYING_BOOK_ID] queue as well as
 * individual podcast feeds and offline availability.
 */
internal fun resolveLastPodcastTarget(
    lastPlayedPodcastId: String?,
    availablePodcasts: List<BookWithProgress>,
    nowPlayingItems: List<PodcastNowPlayingItem>,
    isOnline: Boolean
): Book? {
    val playableNowPlaying = if (isOnline) {
        nowPlayingItems
    } else {
        nowPlayingItems.filter { it.isDownloaded }
    }
    val virtualNowPlayingBook = playableNowPlaying.firstOrNull()?.let { first ->
        Book(
            id = PODCAST_NOW_PLAYING_BOOK_ID,
            source = BookSource.PODCAST,
            title = "Now Playing",
            sortTitle = "now playing",
            author = first.podcastTitle,
            thumbUrl = first.podcastThumbUrl,
            cachedThumbPath = first.podcastCachedThumbPath,
            totalDurationMs = playableNowPlaying.sumOf { it.durationMs.coerceAtLeast(0L) },
            isDownloaded = playableNowPlaying.all { it.isDownloaded },
            librarySectionTitle = "Podcasts"
        )
    }

    return when (lastPlayedPodcastId) {
        PODCAST_NOW_PLAYING_BOOK_ID -> virtualNowPlayingBook
        null -> null
        else -> availablePodcasts.firstOrNull { it.book.id == lastPlayedPodcastId }?.book
    } ?: virtualNowPlayingBook
        ?: availablePodcasts
            .filter { it.position != null }
            .maxByOrNull { it.position?.updatedAt ?: 0L }
            ?.book
}

internal fun availableVisualModes(isVideoAvailable: Boolean): List<PlayerVisualMode> =
    if (isVideoAvailable) {
        listOf(
            PlayerVisualMode.ARTWORK,
            PlayerVisualMode.SPECTRUM,
            PlayerVisualMode.VIDEO
        )
    } else {
        listOf(
            PlayerVisualMode.ARTWORK,
            PlayerVisualMode.SPECTRUM
        )
    }

internal fun resolveEffectiveVisualMode(
    isVideoAvailable: Boolean,
    videoDisplayRequested: Boolean,
    spectrumEnabled: Boolean
): PlayerVisualMode = when {
    isVideoAvailable && videoDisplayRequested -> PlayerVisualMode.VIDEO
    spectrumEnabled -> PlayerVisualMode.SPECTRUM
    else -> PlayerVisualMode.ARTWORK
}

internal fun nextVisualMode(
    current: PlayerVisualMode,
    isVideoAvailable: Boolean
): PlayerVisualMode = if (isVideoAvailable) {
    when (current) {
        PlayerVisualMode.ARTWORK -> PlayerVisualMode.SPECTRUM
        PlayerVisualMode.SPECTRUM -> PlayerVisualMode.VIDEO
        PlayerVisualMode.VIDEO -> PlayerVisualMode.ARTWORK
    }
} else {
    when (current) {
        PlayerVisualMode.ARTWORK -> PlayerVisualMode.SPECTRUM
        PlayerVisualMode.SPECTRUM, PlayerVisualMode.VIDEO -> PlayerVisualMode.ARTWORK
    }
}
