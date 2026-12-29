package com.chrisclark.plexbook.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.request.crossfade
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.LocalImportType
import com.chrisclark.plexbook.domain.model.PODCAST_NOW_PLAYING_BOOK_ID
import com.chrisclark.plexbook.domain.model.PlayerVisualMode
import com.chrisclark.plexbook.domain.model.SavedAppRoute
import com.chrisclark.plexbook.domain.model.SourceFilter
import com.chrisclark.plexbook.platform.FullscreenOrientation
import com.chrisclark.plexbook.platform.PlatformFullscreenVideoEffect
import com.chrisclark.plexbook.ui.adaptive.AdaptiveLayoutInfo
import com.chrisclark.plexbook.ui.library.LibraryScreen
import com.chrisclark.plexbook.ui.library.LibraryViewModel
import com.chrisclark.plexbook.ui.player.FullscreenVideoPlayerOverlay
import com.chrisclark.plexbook.ui.player.PlayerScreen
import com.chrisclark.plexbook.ui.player.PlayerViewModel
import com.chrisclark.plexbook.ui.settings.PreferencesScreen
import com.chrisclark.plexbook.ui.settings.PreferencesViewModel
import com.chrisclark.plexbook.ui.theme.PlexBookTheme
import okio.FileSystem
import org.koin.compose.viewmodel.koinViewModel

typealias PlexBookRoute = SavedAppRoute

@Composable
fun PlexBookApp(
    layoutInfo: AdaptiveLayoutInfo = AdaptiveLayoutInfo(),
    onPickLocalFiles: (LocalImportType) -> Unit = {},
    onPickLocalFolder: (LocalImportType) -> Unit = {},
    onPickOpmlFile: () -> Unit = {},
    onThemeChanged: (isDark: Boolean) -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> }
) {
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .crossfade(true)
            .diskCache {
                DiskCache.Builder()
                    .directory(FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "plexbook_art_cache")
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .build()
    }

    val libraryViewModel: LibraryViewModel = koinViewModel()
    val playerViewModel: PlayerViewModel = koinViewModel()
    val preferencesViewModel: PreferencesViewModel = koinViewModel()

    val libraryState by libraryViewModel.uiState.collectAsState()
    val playerState by playerViewModel.uiState.collectAsState()
    val prefsState by preferencesViewModel.uiState.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var activeRoute by rememberSaveable { mutableStateOf(PlexBookRoute.LIBRARY) }
    var startupRestored by rememberSaveable { mutableStateOf(false) }
    var isCheckingStartupRestore by remember { mutableStateOf(!startupRestored) }
    var isVideoFullscreen by rememberSaveable { mutableStateOf(false) }
    var fullscreenOrientation by remember { mutableStateOf(FullscreenOrientation.SENSOR) }

    val showFullscreenVideo = isVideoFullscreen &&
        activeRoute == PlexBookRoute.PLAYER &&
        playerState.effectiveVisualMode == PlayerVisualMode.VIDEO

    LaunchedEffect(activeRoute, playerState.effectiveVisualMode) {
        if (isVideoFullscreen && (activeRoute != PlexBookRoute.PLAYER || playerState.effectiveVisualMode != PlayerVisualMode.VIDEO)) {
            isVideoFullscreen = false
            fullscreenOrientation = FullscreenOrientation.SENSOR
        }
    }

    PlatformFullscreenVideoEffect(
        isFullscreen = showFullscreenVideo,
        orientation = fullscreenOrientation
    )

    LaunchedEffect(Unit) {
        if (!startupRestored) {
            val savedRoute = libraryViewModel.restoreSavedViewState()
            val restoredPlayback = playerViewModel.restoreLastPlayedBookIfAvailable()
            activeRoute = when (savedRoute) {
                PlexBookRoute.PLAYER -> if (restoredPlayback) PlexBookRoute.PLAYER else PlexBookRoute.LIBRARY
                PlexBookRoute.LIBRARY -> PlexBookRoute.LIBRARY
                PlexBookRoute.PREFERENCES -> PlexBookRoute.PREFERENCES
            }
            startupRestored = true
            isCheckingStartupRestore = false
        }
    }

    LaunchedEffect(activeRoute, startupRestored) {
        if (startupRestored) {
            libraryViewModel.persistAppRoute(activeRoute)
        }
    }

    backHandler(
        showFullscreenVideo ||
            activeRoute != PlexBookRoute.LIBRARY ||
            libraryState.selectedArtistName != null ||
            libraryState.selectedPodcast != null ||
            libraryState.showPodcastNowPlaying
    ) {
        when {
            showFullscreenVideo -> {
                isVideoFullscreen = false
                fullscreenOrientation = FullscreenOrientation.SENSOR
            }
            activeRoute != PlexBookRoute.LIBRARY -> activeRoute = PlexBookRoute.LIBRARY
            libraryState.showPodcastNowPlaying -> libraryViewModel.closePodcastNowPlaying()
            libraryState.selectedPodcast != null && libraryState.isPodcastSelectionMode ->
                libraryViewModel.exitPodcastSelectionMode()
            libraryState.selectedPodcast != null -> libraryViewModel.selectPodcast(null)
            libraryState.selectedArtistName != null -> libraryViewModel.selectArtist(null)
        }
    }

    LaunchedEffect(libraryViewModel) {
        libraryViewModel.messages.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
        }
    }

    LaunchedEffect(playerViewModel) {
        playerViewModel.messages.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    LaunchedEffect(playerViewModel) {
        playerViewModel.navigateToLibrary.collect {
            activeRoute = PlexBookRoute.LIBRARY
        }
    }

    PlexBookTheme(themeMode = prefsState.preferences.themeMode) {
        val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
        val effectiveDark = when (prefsState.preferences.themeMode) {
            com.chrisclark.plexbook.domain.model.ThemeMode.SYSTEM -> isSystemDark
            com.chrisclark.plexbook.domain.model.ThemeMode.LIGHT -> false
            com.chrisclark.plexbook.domain.model.ThemeMode.DARK -> true
        }
        LaunchedEffect(effectiveDark) {
            onThemeChanged(effectiveDark)
        }

        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (!isCheckingStartupRestore) {
                Crossfade(targetState = activeRoute, label = "route") { route ->
                    when (route) {
                        PlexBookRoute.LIBRARY -> {
                            LibraryScreen(
                                uiState = libraryState,
                                playbackState = playerState.playbackState,
                                layoutInfo = layoutInfo,
                                onSearchChange = libraryViewModel::updateSearchQuery,
                                onSourceFilterChange = libraryViewModel::updateSourceFilter,
                                onRefresh = { libraryViewModel.refreshLibrary(silent = false) },
                                onBookClick = { bookId ->
                                    startupRestored = true
                                    playerViewModel.openBook(
                                        bookId = bookId,
                                        autoPlay = true,
                                        localOnly = libraryState.sourceFilter == SourceFilter.LOCAL
                                    )
                                    activeRoute = PlexBookRoute.PLAYER
                                },
                                onMiniPlayerClick = {
                                    startupRestored = true
                                    activeRoute = PlexBookRoute.PLAYER
                                },
                                onMiniPlayerTogglePlayPause = playerViewModel::togglePlayPause,
                                onMiniPlayerNextTrack = playerViewModel::nextChapter,
                                onConnectPlex = libraryViewModel::startPlexSignIn,
                                onOpenSettings = { activeRoute = PlexBookRoute.PREFERENCES },
                                onPickLocalFiles = onPickLocalFiles,
                                onPickLocalFolder = onPickLocalFolder,
                                onSelectPlexServer = libraryViewModel::selectPlexServer,
                                onTogglePlexLibrary = libraryViewModel::toggleLibrarySelection,
                                onConfirmPlexLibraries = libraryViewModel::confirmPlexLibrarySelection,
                                onDismissPlexAuth = libraryViewModel::dismissPlexAuth,
                                onContentFilterChange = libraryViewModel::updateContentFilter,
                                onMusicViewModeChange = libraryViewModel::selectMusicViewMode,
                                onSelectArtist = libraryViewModel::selectArtist,
                                onReopenPlexAuthBrowser = libraryViewModel::reopenPlexAuthBrowser,
                                onDownloadBook = libraryViewModel::downloadBook,
                                onCancelDownload = libraryViewModel::cancelDownload,
                                onDeleteDownload = libraryViewModel::deleteDownloadedBook,
                                onDownloadArtist = libraryViewModel::downloadArtist,
                                onCancelArtistDownloads = libraryViewModel::cancelArtistDownloads,
                                onDeleteArtistDownloads = libraryViewModel::deleteArtistDownloads,
                                onSelectPodcast = libraryViewModel::selectPodcast,
                                onToggleShowArchivedEpisodes = libraryViewModel::setShowArchivedPodcastEpisodes,
                                onPlayPodcastEpisode = { bookId, trackIndex ->
                                    startupRestored = true
                                    playerViewModel.openBook(
                                        bookId = bookId,
                                        autoPlay = true,
                                        startTrackIndex = trackIndex
                                    )
                                    activeRoute = PlexBookRoute.PLAYER
                                },
                                onAddPodcastByUrl = { url, user, pass, onSuccess ->
                                    libraryViewModel.addPodcastByUrl(url, user, pass) {
                                        onSuccess()
                                    }
                                },
                                onPickOpmlFile = onPickOpmlFile,
                                onImportPodcastText = { content, user, pass, onComplete ->
                                    libraryViewModel.importPodcastOpmlText(content, user, pass, onComplete)
                                },
                                onClearPodcastActionState = libraryViewModel::clearPodcastActionState,
                                onRefreshPodcast = libraryViewModel::refreshPodcast,
                                onUnsubscribePodcast = libraryViewModel::unsubscribePodcast,
                                onDownloadPodcastEpisode = libraryViewModel::downloadPodcastEpisode,
                                onCancelPodcastEpisodeDownload = libraryViewModel::cancelPodcastEpisodeDownload,
                                onDeletePodcastEpisodeDownload = libraryViewModel::deletePodcastEpisodeDownload,
                                onTogglePodcastEpisodeArchived = libraryViewModel::setPodcastEpisodeArchived,
                                onMarkPodcastEpisodeFinished = libraryViewModel::markPodcastEpisodeFinished,
                                onEnterPodcastSelectionMode = libraryViewModel::enterPodcastSelectionMode,
                                onExitPodcastSelectionMode = libraryViewModel::exitPodcastSelectionMode,
                                onTogglePodcastEpisodeSelection = libraryViewModel::togglePodcastEpisodeSelection,
                                onSelectAllPodcastEpisodes = libraryViewModel::selectAllVisiblePodcastEpisodes,
                                onUnselectAllPodcastEpisodes = libraryViewModel::unselectAllPodcastEpisodes,
                                onArchiveSelectedPodcastEpisodes = libraryViewModel::archiveSelectedPodcastEpisodes,
                                onOpenPodcastNowPlaying = libraryViewModel::openPodcastNowPlaying,
                                onClosePodcastNowPlaying = libraryViewModel::closePodcastNowPlaying,
                                onPlayPodcastNowPlaying = { startIndex ->
                                    startupRestored = true
                                    playerViewModel.openBook(
                                        bookId = PODCAST_NOW_PLAYING_BOOK_ID,
                                        autoPlay = true,
                                        startTrackIndex = startIndex
                                    )
                                    activeRoute = PlexBookRoute.PLAYER
                                },
                                onReorderPodcastNowPlaying = libraryViewModel::reorderPodcastNowPlaying,
                                onRemovePodcastNowPlayingItem = libraryViewModel::removePodcastNowPlayingItem,
                                onResetPodcastNowPlayingOrder = libraryViewModel::resetPodcastNowPlayingOrder
                            )
                        }

                        PlexBookRoute.PLAYER -> {
                            PlayerScreen(
                                uiState = playerState,
                                spectrumBandsFlow = playerViewModel.spectrumBands,
                                layoutInfo = layoutInfo,
                                onBack = {
                                    val activeBook = playerState.playbackState.book
                                    if (activeBook?.isPodcastNowPlayingQueue == true) {
                                        libraryViewModel.updateContentFilter(LibraryContentFilter.PODCASTS)
                                        libraryViewModel.openPodcastNowPlaying()
                                    } else if (activeBook?.isPodcastItem == true) {
                                        libraryViewModel.updateContentFilter(LibraryContentFilter.PODCASTS)
                                        libraryViewModel.selectPodcast(activeBook.id)
                                    } else if (playerState.hasMultipleModes) {
                                        val isMusic = activeBook?.isMusicOrPlaylist == true
                                        libraryViewModel.updateContentFilter(
                                            if (isMusic) LibraryContentFilter.MUSIC else LibraryContentFilter.AUDIOBOOKS
                                        )
                                    }
                                    activeRoute = PlexBookRoute.LIBRARY
                                },
                                onTogglePlayPause = playerViewModel::togglePlayPause,
                                onRewind30 = playerViewModel::rewind30Seconds,
                                onForward30 = playerViewModel::forward30Seconds,
                                onPrevChapter = playerViewModel::previousChapter,
                                onNextChapter = playerViewModel::nextChapter,
                                onSelectChapter = playerViewModel::selectChapter,
                                onSeekFraction = playerViewModel::seekToFraction,
                                onSetSpeed = playerViewModel::setPlaybackSpeed,
                                onToggleSpectrum = playerViewModel::toggleSpectrum,
                                onToggleProgressScope = playerViewModel::toggleProgressScope,
                                onToggleTimeDisplayMode = playerViewModel::toggleTimeDisplayMode,
                                onDownloadBook = playerViewModel::downloadCurrentBook,
                                onCancelDownload = playerViewModel::cancelDownload,
                                onDeleteDownload = playerViewModel::deleteDownloadedBook,
                                onDownloadTrack = playerViewModel::downloadTrack,
                                onCancelTrackDownload = playerViewModel::cancelTrackDownload,
                                onDeleteTrackDownload = playerViewModel::deleteDownloadedTrack,
                                onSwitchToBooks = {
                                    val target = playerState.lastAudiobook
                                    if (target != null) {
                                        playerViewModel.openBook(
                                            bookId = target.id,
                                            autoPlay = playerState.playbackState.isPlaying
                                        )
                                    } else {
                                        libraryViewModel.updateContentFilter(LibraryContentFilter.AUDIOBOOKS)
                                        activeRoute = PlexBookRoute.LIBRARY
                                    }
                                },
                                onSwitchToMusic = {
                                    val target = playerState.lastMusicItem
                                    if (target != null) {
                                        playerViewModel.openBook(
                                            bookId = target.id,
                                            autoPlay = playerState.playbackState.isPlaying
                                        )
                                    } else {
                                        libraryViewModel.updateContentFilter(LibraryContentFilter.MUSIC)
                                        activeRoute = PlexBookRoute.LIBRARY
                                    }
                                },
                                onSwitchToPodcasts = {
                                    val target = playerState.lastPodcast
                                    if (target != null) {
                                        playerViewModel.openBook(
                                            bookId = target.id,
                                            autoPlay = playerState.playbackState.isPlaying
                                        )
                                    } else {
                                        libraryViewModel.updateContentFilter(LibraryContentFilter.PODCASTS)
                                        activeRoute = PlexBookRoute.LIBRARY
                                    }
                                },
                                onSelectVisualMode = playerViewModel::selectVisualMode,
                                isFullscreenVideoActive = showFullscreenVideo,
                                onEnterFullscreenVideo = {
                                    fullscreenOrientation = FullscreenOrientation.SENSOR
                                    isVideoFullscreen = true
                                }
                            )
                        }

                        PlexBookRoute.PREFERENCES -> {
                            PreferencesScreen(
                                uiState = prefsState,
                                onBack = { activeRoute = PlexBookRoute.LIBRARY },
                                onSetThemeMode = preferencesViewModel::setThemeMode,
                                onSetSpectrumEnabled = preferencesViewModel::setSpectrumEnabled,
                                onSetProgressScope = preferencesViewModel::setProgressScope,
                                onSetTimeDisplayMode = preferencesViewModel::setTimeDisplayMode,
                                onConnectPlex = {
                                    activeRoute = PlexBookRoute.LIBRARY
                                    libraryViewModel.startPlexSignIn()
                                },
                                onChangePlexLibraries = {
                                    activeRoute = PlexBookRoute.LIBRARY
                                    libraryViewModel.openExistingLibraryPicker()
                                },
                                onDisconnectPlex = preferencesViewModel::disconnectPlex,
                                onOpenGitHubIssues = preferencesViewModel::openGitHubIssues,
                                onCheckForUpdates = { preferencesViewModel.checkForUpdates() },
                                onOpenReleaseUrl = preferencesViewModel::openReleaseUrl,
                                onSetMaxSimultaneousDownloads = preferencesViewModel::setMaxSimultaneousDownloads,
                                onSetBackgroundDownloadsEnabled = { enabled ->
                                    if (enabled) {
                                        onRequestNotificationPermission()
                                    }
                                    preferencesViewModel.setBackgroundDownloadsEnabled(enabled)
                                },
                                onSetDownloadOnWifiOnly = preferencesViewModel::setDownloadOnWifiOnly,
                                onSetPodcastAutoDownloadEnabled = preferencesViewModel::setPodcastAutoDownloadEnabled,
                                onSetPodcastAutoDownloadCount = preferencesViewModel::setPodcastAutoDownloadCount,
                                onSetPodcastAutoArchiveFinished = preferencesViewModel::setPodcastAutoArchiveFinished,
                                onSetPodcastAutoDeleteFinished = preferencesViewModel::setPodcastAutoDeleteFinished
                            )
                        }
                    }
                }
                }
            }
        }

        if (showFullscreenVideo) {
            FullscreenVideoPlayerOverlay(
                uiState = playerState,
                onTogglePlayPause = playerViewModel::togglePlayPause,
                onRewind30 = playerViewModel::rewind30Seconds,
                onForward30 = playerViewModel::forward30Seconds,
                onPrevChapter = playerViewModel::previousChapter,
                onNextChapter = playerViewModel::nextChapter,
                onSeekFraction = playerViewModel::seekToFraction,
                onToggleTimeDisplayMode = playerViewModel::toggleTimeDisplayMode,
                onToggleRotation = {
                    val currentlyLandscape = layoutInfo.widthDp > layoutInfo.heightDp
                    fullscreenOrientation = if (currentlyLandscape) {
                        FullscreenOrientation.PORTRAIT
                    } else {
                        FullscreenOrientation.LANDSCAPE
                    }
                },
                onSelectVisualMode = { mode ->
                    isVideoFullscreen = false
                    fullscreenOrientation = FullscreenOrientation.SENSOR
                    playerViewModel.selectVisualMode(mode)
                },
                onExitFullscreen = {
                    isVideoFullscreen = false
                    fullscreenOrientation = FullscreenOrientation.SENSOR
                }
            )
        }
        }
    }
}
