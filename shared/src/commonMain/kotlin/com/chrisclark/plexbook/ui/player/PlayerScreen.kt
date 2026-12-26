package com.chrisclark.plexbook.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.MusicTrackDisplayInfo
import com.chrisclark.plexbook.domain.model.PlayerVisualMode
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.model.resolveMusicTrackDisplayInfo
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.domain.util.TimeFormatter
import com.chrisclark.plexbook.platform.PlatformVideoSurface
import com.chrisclark.plexbook.ui.adaptive.AdaptiveLayoutInfo
import com.chrisclark.plexbook.ui.components.ChapterSelectionSheet
import com.chrisclark.plexbook.ui.components.OfflineBanner
import com.chrisclark.plexbook.ui.components.SpectrumCanvas
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.WarmLightText
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun PlayerScreen(
    uiState: PlayerUiState,
    spectrumBandsFlow: StateFlow<SpectrumSnapshot>,
    layoutInfo: AdaptiveLayoutInfo,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onRewind30: () -> Unit,
    onForward30: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleSpectrum: () -> Unit,
    onToggleProgressScope: () -> Unit,
    onToggleTimeDisplayMode: () -> Unit,
    onDownloadBook: () -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDownloadTrack: (String) -> Unit = {},
    onCancelTrackDownload: (String) -> Unit = {},
    onDeleteTrackDownload: (String) -> Unit = {},
    onSwitchToBooks: () -> Unit = onBack,
    onSwitchToMusic: () -> Unit = onBack,
    onSwitchToPodcasts: () -> Unit = onBack,
    onSelectVisualMode: (PlayerVisualMode) -> Unit = { onToggleSpectrum() },
    isFullscreenVideoActive: Boolean = false,
    onEnterFullscreenVideo: () -> Unit = {}
) {
    val extendedColors = LocalPlexBookColors.current
    val playback = uiState.playbackState
    val book = playback.book
    val isMusicMode = book?.isMusicOrPlaylist == true
    val activeMode = uiState.activeMode
    val availableModes = uiState.availableModes
    val hasMultipleModes = uiState.hasMultipleModes
    val effectiveVisualMode = uiState.effectiveVisualMode
    val isVideoAvailable = uiState.isVideoAvailable

    var showChapterSheet by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showDeleteDownloadConfirm by remember { mutableStateOf(false) }
    var trackPendingDelete by remember { mutableStateOf<Track?>(null) }

    val backgroundBrush = if (isMusicMode) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to extendedColors.accent.copy(alpha = 0.13f),
                0.38f to extendedColors.playerBackground,
                1.0f to extendedColors.playerBackground
            )
        )
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (backgroundBrush != null) {
                    Modifier.background(backgroundBrush)
                } else {
                    Modifier.background(extendedColors.playerBackground)
                }
            )
    ) {
        // Player top bar with Library back button, Books/Music/Podcasts quick switcher & spectrum toggle
        Surface(
            color = extendedColors.panel,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                val compactTopBar = layoutInfo.widthDp < 430
                val hasThreeModes = availableModes.size >= 3
                val showLibraryLabel = !hasThreeModes || layoutInfo.widthDp >= 500
                val showSpectrumLabel = if (hasThreeModes) {
                    layoutInfo.widthDp >= 500
                } else {
                    !compactTopBar || !hasMultipleModes
                }
                val compactSwitcher = if (hasThreeModes) layoutInfo.widthDp < 500 else compactTopBar

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onBack,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, extendedColors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (!showLibraryLabel) 9.dp else if (compactTopBar) 10.dp else 12.dp,
                                vertical = 7.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Library",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            if (showLibraryLabel) {
                                Text(
                                    text = "Library",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasMultipleModes) {
                            PlayerModeSwitcher(
                                availableModes = availableModes,
                                activeMode = activeMode,
                                compact = compactSwitcher,
                                onSelectMode = { mode ->
                                    if (mode != activeMode) {
                                        when (mode) {
                                            PlayerMode.BOOKS -> onSwitchToBooks()
                                            PlayerMode.MUSIC -> onSwitchToMusic()
                                            PlayerMode.PODCASTS -> onSwitchToPodcasts()
                                        }
                                    }
                                }
                            )
                        } else {
                            Text(
                                text = "PlexBook",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = extendedColors.accentDark,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val isVisualAccentActive = effectiveVisualMode != PlayerVisualMode.ARTWORK
                    val visualToggleIcon = if (isVideoAvailable) {
                        when (effectiveVisualMode) {
                            PlayerVisualMode.ARTWORK -> Icons.Rounded.Album
                            PlayerVisualMode.SPECTRUM -> Icons.Rounded.GraphicEq
                            PlayerVisualMode.VIDEO -> Icons.Rounded.Videocam
                        }
                    } else if (effectiveVisualMode == PlayerVisualMode.SPECTRUM) {
                        Icons.Rounded.Album
                    } else {
                        Icons.Rounded.GraphicEq
                    }
                    val visualToggleLabel = if (isVideoAvailable) {
                        when (effectiveVisualMode) {
                            PlayerVisualMode.ARTWORK -> "Art"
                            PlayerVisualMode.SPECTRUM -> "Spectrum"
                            PlayerVisualMode.VIDEO -> "Video"
                        }
                    } else if (effectiveVisualMode == PlayerVisualMode.SPECTRUM) {
                        "Art"
                    } else {
                        "Spectrum"
                    }
                    val visualToggleDescription = if (isVideoAvailable) {
                        "Switch display mode (currently $visualToggleLabel)"
                    } else if (effectiveVisualMode == PlayerVisualMode.SPECTRUM) {
                        "Show album art"
                    } else {
                        "Show audio spectrum"
                    }

                    Surface(
                        onClick = onToggleSpectrum,
                        shape = RoundedCornerShape(8.dp),
                        color = if (isVisualAccentActive) {
                            extendedColors.accentLight
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isVisualAccentActive) extendedColors.accent else extendedColors.border
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (!showSpectrumLabel) 9.dp else 10.dp,
                                vertical = 7.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = visualToggleIcon,
                                contentDescription = visualToggleDescription,
                                tint = if (isVisualAccentActive) {
                                    extendedColors.accentDark
                                } else {
                                    extendedColors.muted
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            if (showSpectrumLabel) {
                                Text(
                                    text = visualToggleLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isVisualAccentActive) {
                                        extendedColors.accentDark
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
            }
        }

        OfflineBanner(visible = !uiState.isOnline)

        if (uiState.isLoadingBook && book == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = extendedColors.accent)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Loading...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extendedColors.muted
                    )
                }
            }
            return
        }

        if (book == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Select an item from the library to start listening.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extendedColors.muted
                )
            }
            return
        }

        val musicDisplayInfo = if (isMusicMode) {
            resolveMusicTrackDisplayInfo(
                book = book,
                track = playback.currentTrack,
                chapter = playback.currentChapter,
                trackIndex = playback.currentTrackIndex,
                totalTracks = uiState.effectiveTracks.size.coerceAtLeast(playback.chapters.size)
            )
        } else {
            null
        }

        // Adaptive Player Layout supporting Phone, Fold Cover, Fold Unfolded / Tablet, and Tabletop
        when {
            layoutInfo.useTabletopPlayer -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            modifier = Modifier.widthIn(max = 720.dp)
                        ) {
                            ArtworkOrSpectrumBox(
                                book = book,
                                visualMode = effectiveVisualMode,
                                isVideoAvailable = isVideoAvailable,
                                videoAspectRatio = playback.videoAspectRatio,
                                isFullscreenVideoActive = isFullscreenVideoActive,
                                spectrumBandsFlow = spectrumBandsFlow,
                                isPlaying = playback.isPlaying,
                                onCycleVisualMode = onToggleSpectrum,
                                onSelectVisualMode = onSelectVisualMode,
                                onEnterFullscreenVideo = onEnterFullscreenVideo,
                                cornerRadius = if (isMusicMode) 16.dp else 12.dp,
                                modifier = Modifier
                                    .fillMaxHeight(0.84f)
                                    .aspectRatio(
                                        if (effectiveVisualMode == PlayerVisualMode.VIDEO && playback.videoAspectRatio >= 1.15f) {
                                            playback.videoAspectRatio.coerceIn(1.2f, 2.0f)
                                        } else {
                                            1f
                                        }
                                    )
                            )
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                horizontalAlignment = Alignment.Start
                            ) {
                                if (musicDisplayInfo != null) {
                                    MusicHeaderMeta(
                                        book = book,
                                        musicInfo = musicDisplayInfo,
                                        downloadedTrackCount = uiState.downloadedTrackCount,
                                        totalTrackCount = uiState.effectiveTracks.size,
                                        areAllTracksDownloaded = uiState.areAllTracksDownloaded,
                                        isWide = true,
                                        onPromptDeleteDownload = { showDeleteDownloadConfirm = true },
                                        onOpenCollection = onBack
                                    )
                                } else {
                                    BookHeaderMeta(
                                        book = book,
                                        currentEpisodeTitle = if (book.isPodcastItem) playback.currentTrack?.title else null,
                                        currentEpisodeDownloaded = uiState.currentTrackWithLiveDownload?.isDownloaded == true,
                                        downloadedTrackCount = uiState.downloadedTrackCount,
                                        totalTrackCount = uiState.effectiveTracks.size,
                                        areAllTracksDownloaded = uiState.areAllTracksDownloaded,
                                        isWide = true,
                                        textAlign = TextAlign.Start,
                                        onPromptDeleteDownload = { showDeleteDownloadConfirm = true }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(layoutInfo.hingeSizeDp.coerceAtLeast(8).dp))

                    Surface(
                        color = extendedColors.panel,
                        border = BorderStroke(1.dp, extendedColors.border),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 600.dp)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (musicDisplayInfo != null) {
                                    MusicControlsSection(
                                        uiState = uiState,
                                        musicInfo = musicDisplayInfo,
                                        isWide = true,
                                        onTogglePlayPause = onTogglePlayPause,
                                        onPrevTrack = onPrevChapter,
                                        onNextTrack = onNextChapter,
                                        onSeekFraction = onSeekFraction,
                                        onToggleTimeDisplayMode = onToggleTimeDisplayMode,
                                        onOpenQueue = { showChapterSheet = true },
                                        onDownloadBook = onDownloadBook,
                                        onCancelDownload = { onCancelDownload(book.id) },
                                        onDownloadTrack = onDownloadTrack,
                                        onCancelTrackDownload = onCancelTrackDownload,
                                        onPromptDeleteTrack = { trackPendingDelete = it },
                                        onToggleSpectrum = onToggleSpectrum
                                    )
                                } else {
                                    PlayerControlsSection(
                                        uiState = uiState,
                                        isWide = true,
                                        onTogglePlayPause = onTogglePlayPause,
                                        onRewind30 = onRewind30,
                                        onForward30 = onForward30,
                                        onPrevChapter = onPrevChapter,
                                        onNextChapter = onNextChapter,
                                        onSeekFraction = onSeekFraction,
                                        onToggleProgressScope = onToggleProgressScope,
                                        onToggleTimeDisplayMode = onToggleTimeDisplayMode,
                                        onOpenChapters = { showChapterSheet = true },
                                        onOpenSpeed = { showSpeedDialog = true },
                                        onDownloadBook = onDownloadBook,
                                        onCancelDownload = { onCancelDownload(book.id) },
                                        onDownloadTrack = onDownloadTrack,
                                        onCancelTrackDownload = onCancelTrackDownload,
                                        onPromptDeleteTrack = { trackPendingDelete = it }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            layoutInfo.useTwoPanePlayer -> {
                // Open Pixel Fold / Book posture / Tablet (>= 700dp)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val spacerWidth = (layoutInfo.hingeSizeDp + 28).coerceAtLeast(28).dp
                    val rowMaxWidth = minOf(maxWidth, 1120.dp)
                    val leftPaneWidth = ((rowMaxWidth - spacerWidth) * 0.50f).coerceAtLeast(220.dp)
                    val twoPaneArtSize = minOf(
                        leftPaneWidth * 0.96f,
                        maxHeight * 0.78f,
                        460.dp
                    ).coerceAtLeast(220.dp)

                    Row(
                        modifier = Modifier
                            .widthIn(max = 1120.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            ArtworkOrSpectrumBox(
                                book = book,
                                visualMode = effectiveVisualMode,
                                isVideoAvailable = isVideoAvailable,
                                videoAspectRatio = playback.videoAspectRatio,
                                isFullscreenVideoActive = isFullscreenVideoActive,
                                spectrumBandsFlow = spectrumBandsFlow,
                                isPlaying = playback.isPlaying,
                                onCycleVisualMode = onToggleSpectrum,
                                onSelectVisualMode = onSelectVisualMode,
                                onEnterFullscreenVideo = onEnterFullscreenVideo,
                                cornerRadius = if (isMusicMode) 16.dp else 12.dp,
                                modifier = if (effectiveVisualMode == PlayerVisualMode.VIDEO && playback.videoAspectRatio >= 1.15f) {
                                    Modifier
                                        .widthIn(max = twoPaneArtSize * 1.25f)
                                        .fillMaxWidth()
                                        .aspectRatio(playback.videoAspectRatio.coerceIn(1.2f, 2.2f))
                                } else {
                                    Modifier.size(twoPaneArtSize)
                                }
                            )
                        }

                        Spacer(modifier = Modifier.width(spacerWidth))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            if (musicDisplayInfo != null) {
                                MusicHeaderMeta(
                                    book = book,
                                    musicInfo = musicDisplayInfo,
                                    downloadedTrackCount = uiState.downloadedTrackCount,
                                    totalTrackCount = uiState.effectiveTracks.size,
                                    areAllTracksDownloaded = uiState.areAllTracksDownloaded,
                                    isWide = true,
                                    onPromptDeleteDownload = { showDeleteDownloadConfirm = true },
                                    onOpenCollection = onBack
                                )
                                MusicControlsSection(
                                    uiState = uiState,
                                    musicInfo = musicDisplayInfo,
                                    isWide = true,
                                    sectionSpacing = 20.dp,
                                    playButtonSize = 68.dp,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onPrevTrack = onPrevChapter,
                                    onNextTrack = onNextChapter,
                                    onSeekFraction = onSeekFraction,
                                    onToggleTimeDisplayMode = onToggleTimeDisplayMode,
                                    onOpenQueue = { showChapterSheet = true },
                                    onDownloadBook = onDownloadBook,
                                    onCancelDownload = { onCancelDownload(book.id) },
                                    onDownloadTrack = onDownloadTrack,
                                    onCancelTrackDownload = onCancelTrackDownload,
                                    onPromptDeleteTrack = { trackPendingDelete = it },
                                    onToggleSpectrum = onToggleSpectrum
                                )
                            } else {
                                BookHeaderMeta(
                                    book = book,
                                    currentEpisodeTitle = if (book.isPodcastItem) playback.currentTrack?.title else null,
                                    currentEpisodeDownloaded = uiState.currentTrackWithLiveDownload?.isDownloaded == true,
                                    downloadedTrackCount = uiState.downloadedTrackCount,
                                    totalTrackCount = uiState.effectiveTracks.size,
                                    areAllTracksDownloaded = uiState.areAllTracksDownloaded,
                                    isWide = true,
                                    textAlign = TextAlign.Start,
                                    onPromptDeleteDownload = { showDeleteDownloadConfirm = true }
                                )
                                PlayerControlsSection(
                                    uiState = uiState,
                                    isWide = true,
                                    sectionSpacing = 20.dp,
                                    playButtonSize = 66.dp,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onRewind30 = onRewind30,
                                    onForward30 = onForward30,
                                    onPrevChapter = onPrevChapter,
                                    onNextChapter = onNextChapter,
                                    onSeekFraction = onSeekFraction,
                                    onToggleProgressScope = onToggleProgressScope,
                                    onToggleTimeDisplayMode = onToggleTimeDisplayMode,
                                    onOpenChapters = { showChapterSheet = true },
                                    onOpenSpeed = { showSpeedDialog = true },
                                    onDownloadBook = onDownloadBook,
                                    onCancelDownload = { onCancelDownload(book.id) },
                                    onDownloadTrack = onDownloadTrack,
                                    onCancelTrackDownload = onCancelTrackDownload,
                                    onPromptDeleteTrack = { trackPendingDelete = it }
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                // Phone / Closed Pixel Fold Cover screen
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val viewportWidth = maxWidth
                    val viewportHeight = maxHeight
                    val isLargePhone = viewportWidth >= 400.dp || viewportHeight >= 760.dp
                    val horizontalPadding = if (viewportWidth >= 400.dp) 22.dp else 18.dp
                    val verticalPadding = if (viewportHeight >= 760.dp) 18.dp else 12.dp
                    val contentWidth = (viewportWidth - horizontalPadding * 2).coerceAtLeast(180.dp)

                    val maxArtWidth = contentWidth * 0.94f
                    val maxArtHeight = minOf(
                        viewportHeight * 0.44f,
                        (viewportHeight - 350.dp).coerceAtLeast(172.dp)
                    )
                    val compactArtSize = minOf(maxArtWidth, maxArtHeight, 420.dp).coerceAtLeast(172.dp)

                    val controlSpacing = when {
                        viewportHeight >= 760.dp -> 20.dp
                        viewportHeight >= 660.dp -> 16.dp
                        else -> 12.dp
                    }
                    val minSectionGap = if (isLargePhone) 16.dp else 12.dp

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = viewportHeight)
                                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = spacedEvenlyAtLeast(minSectionGap)
                        ) {
                            ArtworkOrSpectrumBox(
                                book = book,
                                visualMode = effectiveVisualMode,
                                isVideoAvailable = isVideoAvailable,
                                videoAspectRatio = playback.videoAspectRatio,
                                isFullscreenVideoActive = isFullscreenVideoActive,
                                spectrumBandsFlow = spectrumBandsFlow,
                                isPlaying = playback.isPlaying,
                                onCycleVisualMode = onToggleSpectrum,
                                onSelectVisualMode = onSelectVisualMode,
                                onEnterFullscreenVideo = onEnterFullscreenVideo,
                                cornerRadius = if (isMusicMode) 16.dp else 12.dp,
                                modifier = if (effectiveVisualMode == PlayerVisualMode.VIDEO && playback.videoAspectRatio >= 1.15f) {
                                    Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 520.dp)
                                        .aspectRatio(playback.videoAspectRatio.coerceIn(1.2f, 2.2f))
                                } else {
                                    Modifier.size(compactArtSize)
                                }
                            )

                            if (musicDisplayInfo != null) {
                                MusicHeaderMeta(
                                    book = book,
                                    musicInfo = musicDisplayInfo,
                                    downloadedTrackCount = uiState.downloadedTrackCount,
                                    totalTrackCount = uiState.effectiveTracks.size,
                                    areAllTracksDownloaded = uiState.areAllTracksDownloaded,
                                    isWide = false,
                                    isLargePhone = isLargePhone,
                                    onPromptDeleteDownload = { showDeleteDownloadConfirm = true },
                                    onOpenCollection = onBack
                                )
                                MusicControlsSection(
                                    uiState = uiState,
                                    musicInfo = musicDisplayInfo,
                                    isWide = false,
                                    sectionSpacing = controlSpacing,
                                    playButtonSize = if (isLargePhone) 68.dp else 62.dp,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onPrevTrack = onPrevChapter,
                                    onNextTrack = onNextChapter,
                                    onSeekFraction = onSeekFraction,
                                    onToggleTimeDisplayMode = onToggleTimeDisplayMode,
                                    onOpenQueue = { showChapterSheet = true },
                                    onDownloadBook = onDownloadBook,
                                    onCancelDownload = { onCancelDownload(book.id) },
                                    onDownloadTrack = onDownloadTrack,
                                    onCancelTrackDownload = onCancelTrackDownload,
                                    onPromptDeleteTrack = { trackPendingDelete = it },
                                    onToggleSpectrum = onToggleSpectrum
                                )
                            } else {
                                BookHeaderMeta(
                                    book = book,
                                    currentEpisodeTitle = if (book.isPodcastItem) playback.currentTrack?.title else null,
                                    currentEpisodeDownloaded = uiState.currentTrackWithLiveDownload?.isDownloaded == true,
                                    downloadedTrackCount = uiState.downloadedTrackCount,
                                    totalTrackCount = uiState.effectiveTracks.size,
                                    areAllTracksDownloaded = uiState.areAllTracksDownloaded,
                                    isWide = false,
                                    isLargePhone = isLargePhone,
                                    textAlign = TextAlign.Center,
                                    onPromptDeleteDownload = { showDeleteDownloadConfirm = true }
                                )

                                PlayerControlsSection(
                                    uiState = uiState,
                                    isWide = false,
                                    sectionSpacing = controlSpacing,
                                    playButtonSize = if (isLargePhone) 66.dp else 60.dp,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onRewind30 = onRewind30,
                                    onForward30 = onForward30,
                                    onPrevChapter = onPrevChapter,
                                    onNextChapter = onNextChapter,
                                    onSeekFraction = onSeekFraction,
                                    onToggleProgressScope = onToggleProgressScope,
                                    onToggleTimeDisplayMode = onToggleTimeDisplayMode,
                                    onOpenChapters = { showChapterSheet = true },
                                    onOpenSpeed = { showSpeedDialog = true },
                                    onDownloadBook = onDownloadBook,
                                    onCancelDownload = { onCancelDownload(book.id) },
                                    onDownloadTrack = onDownloadTrack,
                                    onCancelTrackDownload = onCancelTrackDownload,
                                    onPromptDeleteTrack = { trackPendingDelete = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Chapter / Track Queue Modal
    if (showChapterSheet && book != null) {
        val isMusicOrPlaylist = book.isMusicOrPlaylist
        val allowTrackDownloads = book.source == BookSource.PLEX &&
            (isMusicOrPlaylist || uiState.effectiveTracks.size > 1)
        ChapterSelectionSheet(
            chapters = playback.chapters,
            currentChapterIndex = playback.currentChapterIndex,
            onSelectChapter = onSelectChapter,
            onDismiss = { showChapterSheet = false },
            title = if (isMusicOrPlaylist || book.isPodcastItem) book.title else "Select Chapter",
            tracks = uiState.effectiveTracks,
            trackDownloads = uiState.trackDownloads,
            allowTrackDownload = allowTrackDownloads,
            isMusicQueue = isMusicOrPlaylist,
            isPodcast = book.isPodcastItem,
            currentTrackIndex = playback.currentTrackIndex,
            isPodcastNowPlaying = book.isPodcastNowPlayingQueue,
            isOnline = uiState.isOnline,
            onDownloadTrack = onDownloadTrack,
            onCancelTrackDownload = onCancelTrackDownload,
            onDeleteTrackDownload = { trackId ->
                val target = uiState.effectiveTracks.firstOrNull { it.id == trackId }
                if (target != null) {
                    trackPendingDelete = target
                } else {
                    onDeleteTrackDownload(trackId)
                }
            }
        )
    }

    // Playback Speed Modal (0.25x to 3.0x in 0.25x increments)
    if (showSpeedDialog) {
        SpeedPickerDialog(
            currentSpeed = playback.playbackSpeed,
            onSelectSpeed = { speed ->
                onSetSpeed(speed)
                showSpeedDialog = false
            },
            onDismiss = { showSpeedDialog = false }
        )
    }

    // Permanent Deletion Confirmation Dialog for Single Downloaded Song
    val pendingTrack = trackPendingDelete
    if (pendingTrack != null) {
        AlertDialog(
            onDismissRequest = { trackPendingDelete = null },
            containerColor = extendedColors.panel,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Downloaded Song?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove the downloaded file for \"${pendingTrack.title}\" from this device? You can stream or re-download it from Plex while online.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        trackPendingDelete = null
                        onDeleteTrackDownload(pendingTrack.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete Song", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { trackPendingDelete = null }) {
                    Text("Cancel", color = extendedColors.muted)
                }
            }
        )
    }

    // Permanent Deletion Confirmation Dialog for Downloaded Plex Audiobook
    if (showDeleteDownloadConfirm && book != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDownloadConfirm = false },
            containerColor = extendedColors.panel,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Downloaded Files?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will permanently delete the downloaded audio files for \"${book.title}\" from this device. Your playback progress will be kept, and you can stream or re-download it from Plex while online.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDownloadConfirm = false
                        onDeleteDownload(book.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete Permanently", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDownloadConfirm = false }) {
                    Text("Cancel", color = extendedColors.muted)
                }
            }
        )
    }
}

@Composable
private fun PlayerModeSwitcher(
    availableModes: List<PlayerMode>,
    activeMode: PlayerMode?,
    compact: Boolean,
    onSelectMode: (PlayerMode) -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val threeModes = availableModes.size >= 3
    val hPad = when {
        compact && threeModes -> 8.dp
        compact -> 9.dp
        else -> 12.dp
    }
    val iconSize = if (compact && threeModes) 13.dp else 14.dp
    val innerSpacing = if (compact && threeModes) 3.dp else 4.dp

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, extendedColors.border)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            availableModes.forEach { mode ->
                val isSelected = mode == activeMode
                val label = when (mode) {
                    PlayerMode.BOOKS -> "Books"
                    PlayerMode.MUSIC -> "Music"
                    PlayerMode.PODCASTS -> "Podcasts"
                }
                val icon = when (mode) {
                    PlayerMode.BOOKS -> Icons.Rounded.Headphones
                    PlayerMode.MUSIC -> Icons.Rounded.LibraryMusic
                    PlayerMode.PODCASTS -> Icons.Rounded.Podcasts
                }
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) extendedColors.accentLight else androidx.compose.ui.graphics.Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, extendedColors.accent) else null
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = hPad, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(innerSpacing)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) extendedColors.accentDark else extendedColors.muted,
                            modifier = Modifier.size(iconSize)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) extendedColors.accentDark else extendedColors.muted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtworkOrSpectrumBox(
    book: Book,
    visualMode: PlayerVisualMode,
    isVideoAvailable: Boolean,
    videoAspectRatio: Float,
    isFullscreenVideoActive: Boolean,
    spectrumBandsFlow: StateFlow<SpectrumSnapshot>,
    isPlaying: Boolean,
    onCycleVisualMode: () -> Unit,
    onSelectVisualMode: (PlayerVisualMode) -> Unit,
    onEnterFullscreenVideo: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp
) {
    val extendedColors = LocalPlexBookColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val showingVideo = visualMode == PlayerVisualMode.VIDEO && isVideoAvailable

    Box(
        modifier = modifier
            .shadow(elevation = if (book.isMusicOrPlaylist) 12.dp else 8.dp, shape = shape, clip = false)
            .clip(shape)
            .background(if (showingVideo) androidx.compose.ui.graphics.Color.Black else extendedColors.artworkBackground)
            .border(1.dp, extendedColors.border.copy(alpha = 0.7f), shape)
            .clickable(
                onClick = {
                    if (showingVideo) onEnterFullscreenVideo() else onCycleVisualMode()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            showingVideo -> {
                if (!isFullscreenVideoActive) {
                    PlatformVideoSurface(
                        aspectRatio = videoAspectRatio,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            visualMode == PlayerVisualMode.SPECTRUM -> {
                val spectrumSnapshot by spectrumBandsFlow.collectAsState()
                SpectrumCanvas(
                    snapshot = spectrumSnapshot,
                    isPlaying = isPlaying,
                    showToggleHint = !isVideoAvailable,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                val art = book.displayArtwork
                if (art != null) {
                    AsyncImage(
                        model = art,
                        contentDescription = "${book.title} cover art (tap to switch view)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when {
                            book.isPodcastItem -> Icons.Rounded.Podcasts
                            book.isMusicOrPlaylist -> Icons.Rounded.MusicNote
                            else -> Icons.Rounded.Headphones
                        },
                        contentDescription = null,
                        tint = extendedColors.muted.copy(alpha = 0.45f),
                        modifier = Modifier.size(64.dp)
                    )
                }
            }
        }

        if (showingVideo) {
            Surface(
                onClick = onEnterFullscreenVideo,
                shape = CircleShape,
                color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.58f),
                border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fullscreen,
                    contentDescription = "Fullscreen video",
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(20.dp)
                )
            }
        }

        if (isVideoAvailable) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.64f),
                border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(
                        PlayerVisualMode.ARTWORK,
                        PlayerVisualMode.SPECTRUM,
                        PlayerVisualMode.VIDEO
                    ).forEach { mode ->
                        val label = when (mode) {
                            PlayerVisualMode.ARTWORK -> "Art"
                            PlayerVisualMode.SPECTRUM -> "Spectrum"
                            PlayerVisualMode.VIDEO -> "Video"
                        }
                        val icon = when (mode) {
                            PlayerVisualMode.ARTWORK -> Icons.Rounded.Album
                            PlayerVisualMode.SPECTRUM -> Icons.Rounded.GraphicEq
                            PlayerVisualMode.VIDEO -> Icons.Rounded.Videocam
                        }
                        val selected = mode == visualMode
                        Surface(
                            onClick = { onSelectVisualMode(mode) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) extendedColors.accent else androidx.compose.ui.graphics.Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (selected) WarmLightText else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) WarmLightText else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicHeaderMeta(
    book: Book,
    musicInfo: MusicTrackDisplayInfo,
    downloadedTrackCount: Int,
    totalTrackCount: Int,
    areAllTracksDownloaded: Boolean,
    isWide: Boolean,
    onPromptDeleteDownload: () -> Unit,
    onOpenCollection: () -> Unit,
    isLargePhone: Boolean = false
) {
    val extendedColors = LocalPlexBookColors.current

    Column(
        horizontalAlignment = Alignment.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = musicInfo.songTitle,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = when {
                    isWide -> 26.sp
                    isLargePhone -> 23.sp
                    else -> 20.sp
                },
                lineHeight = when {
                    isWide -> 32.sp
                    isLargePhone -> 28.sp
                    else -> 25.sp
                },
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Start,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = musicInfo.subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = when {
                    isWide -> 16.sp
                    isLargePhone -> 15.sp
                    else -> 14.sp
                },
                fontWeight = FontWeight.Medium
            ),
            color = extendedColors.accentDark,
            textAlign = TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onOpenCollection)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            musicInfo.trackPositionLabel?.let { trackLabel ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Text(
                        text = trackLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        color = extendedColors.muted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            PlayerSourceBadge(
                book = book,
                downloadedTrackCount = downloadedTrackCount,
                totalTrackCount = totalTrackCount,
                areAllTracksDownloaded = areAllTracksDownloaded,
                onPromptDeleteDownload = onPromptDeleteDownload
            )
        }
    }
}

@Composable
private fun MusicControlsSection(
    uiState: PlayerUiState,
    musicInfo: MusicTrackDisplayInfo,
    isWide: Boolean,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleTimeDisplayMode: () -> Unit,
    onOpenQueue: () -> Unit,
    onDownloadBook: () -> Unit,
    onCancelDownload: () -> Unit,
    onDownloadTrack: (String) -> Unit,
    onCancelTrackDownload: (String) -> Unit,
    onPromptDeleteTrack: (Track) -> Unit,
    onToggleSpectrum: () -> Unit,
    sectionSpacing: Dp = 16.dp,
    playButtonSize: Dp = if (isWide) 68.dp else 64.dp
) {
    val playback = uiState.playbackState
    val book = playback.book ?: return
    val extendedColors = LocalPlexBookColors.current
    val scrubber = ChapterTimeCalculator.computeScrubberDisplay(
        state = playback,
        scope = ProgressScope.CURRENT_CHAPTER,
        timeDisplayMode = uiState.preferences.timeDisplayMode
    )

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val displayFraction = if (isDragging) dragFraction else scrubber.fraction

    val displayElapsedMs = if (isDragging) {
        (scrubber.totalMs * dragFraction).toLong().coerceIn(0L, scrubber.totalMs)
    } else {
        scrubber.elapsedMs
    }
    val displayRemainingMs = (scrubber.totalMs - displayElapsedMs).coerceAtLeast(0L)
    val leftTimeLabel = TimeFormatter.formatDurationMs(displayElapsedMs)
    val rightTimeLabel = when (uiState.preferences.timeDisplayMode) {
        TimeDisplayMode.TOTAL -> TimeFormatter.formatDurationMs(scrubber.totalMs)
        TimeDisplayMode.REMAINING -> TimeFormatter.formatRemainingMs(displayRemainingMs)
    }

    val currentTrack = uiState.currentTrackWithLiveDownload
    val currentTrackDownload = currentTrack?.id?.let { uiState.trackDownloads[it] }
    val isTrackDownloading = currentTrackDownload?.status == DownloadStatus.DOWNLOADING ||
        currentTrackDownload?.status == DownloadStatus.QUEUED
    val isCurrentTrackDownloaded = !currentTrack?.localUri.isNullOrBlank()
    val isActiveAlbumDownload = uiState.activeDownload?.status == DownloadStatus.DOWNLOADING ||
        uiState.activeDownload?.status == DownloadStatus.QUEUED

    // Determine "Up Next" song title cleanly
    val nextTrackIndex = playback.currentTrackIndex + 1
    val nextTrack = uiState.effectiveTracks.getOrNull(nextTrackIndex)
    val nextChapter = playback.chapters.getOrNull(playback.currentChapterIndex + 1)
    val nextDisplayInfo = if (nextTrack != null || nextChapter != null) {
        resolveMusicTrackDisplayInfo(
            book = book,
            track = nextTrack,
            chapter = nextChapter,
            trackIndex = nextTrackIndex,
            totalTracks = musicInfo.totalTracks
        )
    } else {
        null
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Plexamp-inspired interactive waveform scrubber showing exact location within the current song
        MusicWaveformScrubber(
            seedKey = currentTrack?.id ?: "${book.id}-${playback.currentTrackIndex}",
            fraction = displayFraction,
            isDragging = isDragging,
            onScrub = { newFraction ->
                isDragging = true
                dragFraction = newFraction
            },
            onScrubFinished = { finalFraction ->
                isDragging = false
                onSeekFraction(finalFraction)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Song position timestamps: elapsed on left, live song indicator in center, total/remaining on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = leftTimeLabel,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (isDragging) extendedColors.accentDark else MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = if (isDragging) {
                    "Seeking in song"
                } else {
                    val pct = (displayFraction * 100f).toInt().coerceIn(0, 100)
                    "$pct%"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = if (isDragging) extendedColors.accentDark else extendedColors.muted
            )

            Text(
                text = rightTimeLabel,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = extendedColors.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleTimeDisplayMode)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(sectionSpacing))

        // Plexamp-style music transport bar: Queue | Previous | Play/Pause | Next | Song Download/Spectrum
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isWide) {
                Arrangement.spacedBy(16.dp, Alignment.Start)
            } else {
                Arrangement.SpaceEvenly
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenQueue,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "Open track queue",
                    tint = extendedColors.muted,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = onPrevTrack,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous song",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(34.dp)
                )
            }

            FilledIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .size(playButtonSize)
                    .shadow(elevation = 6.dp, shape = CircleShape),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = extendedColors.accent,
                    contentColor = WarmLightText
                )
            ) {
                if (playback.isBuffering) {
                    CircularProgressIndicator(
                        color = WarmLightText,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            IconButton(
                onClick = onNextTrack,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next song",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(34.dp)
                )
            }

            // Secondary right action: quick download/saved toggle for current song (or spectrum toggle for local)
            if (book.source == BookSource.PLEX && currentTrack != null) {
                when {
                    isTrackDownloading -> {
                        IconButton(
                            onClick = { onCancelTrackDownload(currentTrack.id) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = extendedColors.accent
                            )
                        }
                    }

                    isCurrentTrackDownloaded -> {
                        IconButton(
                            onClick = { onPromptDeleteTrack(currentTrack) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OfflinePin,
                                contentDescription = "Current song saved offline",
                                tint = extendedColors.downloadedText,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }

                    uiState.isOnline -> {
                        IconButton(
                            onClick = { onDownloadTrack(currentTrack.id) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Download current song",
                                tint = extendedColors.muted,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }

                    else -> {
                        IconButton(
                            onClick = onToggleSpectrum,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Toggle spectrum",
                                tint = if (uiState.preferences.spectrumEnabled) extendedColors.accentDark else extendedColors.muted,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }
            } else {
                IconButton(
                    onClick = onToggleSpectrum,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Toggle spectrum",
                        tint = if (uiState.preferences.spectrumEnabled) extendedColors.accentDark else extendedColors.muted,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(sectionSpacing))

        // Plexamp-style "Up Next" queue preview bar
        Surface(
            onClick = onOpenQueue,
            shape = RoundedCornerShape(12.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = extendedColors.accentDark,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (nextDisplayInfo != null) "UP NEXT" else "TRACK LIST",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = extendedColors.muted
                    )
                    Text(
                        text = if (nextDisplayInfo != null) {
                            if (book.isPlaylistItem && nextDisplayInfo.artistName.isNotBlank() &&
                                !nextDisplayInfo.artistName.equals(book.author, ignoreCase = true)
                            ) {
                                "${nextDisplayInfo.songTitle} \u2022 ${nextDisplayInfo.artistName}"
                            } else {
                                nextDisplayInfo.songTitle
                            }
                        } else {
                            "End of ${if (book.isPlaylistItem) "playlist" else "album"} \u2022 View all tracks"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (musicInfo.totalTracks > 0) {
                    Text(
                        text = "${musicInfo.trackNumber}/${musicInfo.totalTracks}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = extendedColors.accentDark
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Open queue",
                    tint = extendedColors.muted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Compact Album/Playlist Download bar or progress when applicable
        if (book.source == BookSource.PLEX && (!uiState.areAllTracksDownloaded || isActiveAlbumDownload)) {
            if (isActiveAlbumDownload) {
                Spacer(modifier = Modifier.height(10.dp))
                val dl = uiState.activeDownload!!
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val pct = (dl.progressFraction * 100).toInt()
                            Text(
                                text = if (dl.status == DownloadStatus.QUEUED) {
                                    "Download queued..."
                                } else {
                                    "Downloading ${if (book.isPlaylistItem) "playlist" else "album"}... $pct%"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = extendedColors.accentDark
                            )
                            IconButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = "Cancel download",
                                    tint = extendedColors.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { dl.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = extendedColors.accent,
                            trackColor = extendedColors.seekTrack
                        )
                    }
                }
            } else if (uiState.isOnline) {
                Spacer(modifier = Modifier.height(10.dp))
                val label = when {
                    book.isPlaylistItem && uiState.downloadedTrackCount > 0 -> "Download Remaining Songs"
                    book.isPlaylistItem -> "Download Playlist"
                    uiState.downloadedTrackCount > 0 -> "Download Remaining Songs"
                    else -> "Download Album"
                }
                Surface(
                    onClick = onDownloadBook,
                    shape = RoundedCornerShape(50),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = extendedColors.accentDark,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * Plexamp-inspired interactive waveform scrubber for music playback.
 * Supports tap-to-seek and smooth horizontal drag scrubbing within the current song.
 */
@Composable
private fun MusicWaveformScrubber(
    seedKey: String,
    fraction: Float,
    isDragging: Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val clampedFraction = fraction.coerceIn(0f, 1f)
    val bars = remember(seedKey) { generateSongWaveformBars(seedKey, barCount = 56) }
    var latestDragFraction by remember { mutableFloatStateOf(clampedFraction) }

    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = "Song progress scrubber"
                progressBarRangeInfo = ProgressBarRangeInfo(clampedFraction, 0f..1f)
                setProgress { target ->
                    onScrubFinished(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(seedKey) {
                detectTapGestures { offset ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val target = (offset.x / width).coerceIn(0f, 1f)
                    onScrubFinished(target)
                }
            }
            .pointerInput(seedKey) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val target = (offset.x / width).coerceIn(0f, 1f)
                        latestDragFraction = target
                        onScrub(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val target = (change.position.x / width).coerceIn(0f, 1f)
                        latestDragFraction = target
                        onScrub(target)
                    },
                    onDragEnd = {
                        onScrubFinished(latestDragFraction)
                    },
                    onDragCancel = {
                        onScrubFinished(latestDragFraction)
                    }
                )
            }
    ) {
        val barCount = bars.size
        if (barCount == 0 || size.width <= 0f || size.height <= 0f) return@Canvas

        val totalWidth = size.width
        val centerY = size.height / 2f
        val maxBarHeight = size.height * 0.86f
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.58f).coerceAtLeast(2f)
        val playheadX = totalWidth * clampedFraction

        for (i in 0 until barCount) {
            val barCenterX = (i + 0.5f) * slotWidth
            val barHeight = (bars[i] * maxBarHeight).coerceAtLeast(4f)
            val top = centerY - barHeight / 2f
            val isPlayed = barCenterX <= playheadX
            val color = when {
                isPlayed -> extendedColors.accent
                else -> extendedColors.seekTrack.copy(alpha = 0.85f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(barCenterX - barWidth / 2f, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }

        // Crisp vertical playhead cursor
        val headWidth = if (isDragging) 3.5.dp.toPx() else 2.5.dp.toPx()
        val headHeight = if (isDragging) size.height else size.height * 0.92f
        val clampedHeadX = playheadX.coerceIn(headWidth / 2f, (totalWidth - headWidth / 2f).coerceAtLeast(headWidth / 2f))
        drawRoundRect(
            color = extendedColors.accentDark,
            topLeft = Offset(clampedHeadX - headWidth / 2f, centerY - headHeight / 2f),
            size = Size(headWidth, headHeight),
            cornerRadius = CornerRadius(headWidth / 2f, headWidth / 2f)
        )
    }
}

private fun generateSongWaveformBars(seedKey: String, barCount: Int): FloatArray {
    val result = FloatArray(barCount)
    var state = seedKey.hashCode().toLong() * 6364136223846793005L + 1442695040888963407L
    for (i in 0 until barCount) {
        state = state * 6364136223846793005L + 1442695040888963407L
        val rand = ((state ushr 33) and 0x7FFFFFFFL).toFloat() / Int.MAX_VALUE.toFloat()
        val position = i.toFloat() / (barCount - 1).coerceAtLeast(1).toFloat()
        // Gentle intro/outro taper + musical verse/chorus contour
        val envelope = 0.45f + 0.55f * sin(position * kotlin.math.PI).toFloat()
        val phrase = 0.72f + 0.28f * abs(sin(position * kotlin.math.PI * 3.5).toFloat())
        result[i] = (0.22f + rand * 0.78f * envelope * phrase).coerceIn(0.18f, 1.0f)
    }
    return result
}

@Composable
private fun BookHeaderMeta(
    book: Book,
    downloadedTrackCount: Int,
    totalTrackCount: Int,
    areAllTracksDownloaded: Boolean,
    isWide: Boolean,
    textAlign: TextAlign,
    onPromptDeleteDownload: () -> Unit,
    isLargePhone: Boolean = false,
    currentEpisodeTitle: String? = null,
    currentEpisodeDownloaded: Boolean = false
) {
    val extendedColors = LocalPlexBookColors.current
    val alignment = if (textAlign == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start
    val isPodcastEpisode = book.isPodcastItem && !currentEpisodeTitle.isNullOrBlank()
    val headline = if (isPodcastEpisode) currentEpisodeTitle else book.title
    val subheadline = if (isPodcastEpisode) book.title else book.author

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = when {
                    isWide -> 24.sp
                    isLargePhone -> 21.sp
                    else -> 19.sp
                },
                lineHeight = when {
                    isWide -> 30.sp
                    isLargePhone -> 26.sp
                    else -> 24.sp
                },
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = textAlign,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subheadline,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = when {
                    isWide -> 16.sp
                    isLargePhone -> 15.sp
                    else -> 14.sp
                }
            ),
            color = if (isPodcastEpisode) extendedColors.accentDark else extendedColors.muted,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        PlayerSourceBadge(
            book = book,
            downloadedTrackCount = downloadedTrackCount,
            totalTrackCount = totalTrackCount,
            areAllTracksDownloaded = areAllTracksDownloaded,
            currentEpisodeDownloaded = currentEpisodeDownloaded,
            onPromptDeleteDownload = onPromptDeleteDownload
        )
    }
}

/**
 * Matches `.player-source-badge` in plexbook_capacitor:
 * - Downloaded Plex: green translucent pill ("DOWNLOADED • PLAYING LOCALLY" or "X/Y SONGS DOWNLOADED"), clickable to delete
 * - Streaming Plex: amber translucent pill ("STREAMING FROM PLEX")
 * - Podcast: green ("PODCAST • OFFLINE") or amber ("PODCAST • STREAMING")
 * - Local file: subtle neutral pill ("LOCAL FILE")
 */
@Composable
private fun PlayerSourceBadge(
    book: Book,
    downloadedTrackCount: Int,
    totalTrackCount: Int,
    areAllTracksDownloaded: Boolean,
    onPromptDeleteDownload: () -> Unit,
    currentEpisodeDownloaded: Boolean = false
) {
    val extendedColors = LocalPlexBookColors.current
    val hasPartialDownloads = totalTrackCount > 1 &&
        downloadedTrackCount > 0 &&
        !areAllTracksDownloaded

    when {
        book.source == BookSource.PODCAST -> {
            val isOffline = currentEpisodeDownloaded
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isOffline) extendedColors.downloadedBadgeBg else extendedColors.accentLight,
                border = BorderStroke(
                    1.dp,
                    if (isOffline) extendedColors.downloadedBadgeBorder else extendedColors.accent
                )
            ) {
                Text(
                    text = if (isOffline) "PODCAST • OFFLINE" else "PODCAST • STREAMING",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = if (isOffline) extendedColors.downloadedText else extendedColors.accentDark,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        book.source == BookSource.LOCAL -> {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = extendedColors.localBadgeBg,
                border = BorderStroke(1.dp, extendedColors.localBadgeBorder)
            ) {
                Text(
                    text = "LOCAL FILE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = extendedColors.muted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        areAllTracksDownloaded || downloadedTrackCount > 0 -> {
            Surface(
                onClick = onPromptDeleteDownload,
                shape = RoundedCornerShape(20.dp),
                color = extendedColors.downloadedBadgeBg,
                border = BorderStroke(1.dp, extendedColors.downloadedBadgeBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OfflinePin,
                        contentDescription = null,
                        tint = extendedColors.downloadedText,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (hasPartialDownloads) {
                            "$downloadedTrackCount/$totalTrackCount SONGS DOWNLOADED"
                        } else {
                            "DOWNLOADED • PLAYING LOCALLY"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        color = extendedColors.downloadedText
                    )
                }
            }
        }

        else -> {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = extendedColors.streamingBadgeBg,
                border = BorderStroke(1.dp, extendedColors.streamingBadgeBorder)
            ) {
                Text(
                    text = "STREAMING FROM PLEX",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    ),
                    color = extendedColors.accentDark,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun PlayerControlsSection(
    uiState: PlayerUiState,
    isWide: Boolean,
    onTogglePlayPause: () -> Unit,
    onRewind30: () -> Unit,
    onForward30: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleProgressScope: () -> Unit,
    onToggleTimeDisplayMode: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenSpeed: () -> Unit,
    onDownloadBook: () -> Unit,
    onCancelDownload: () -> Unit,
    onDownloadTrack: (String) -> Unit,
    onCancelTrackDownload: (String) -> Unit,
    onPromptDeleteTrack: (Track) -> Unit,
    sectionSpacing: Dp = 16.dp,
    playButtonSize: Dp = if (isWide) 64.dp else 60.dp
) {
    val playback = uiState.playbackState
    val book = playback.book
    val extendedColors = LocalPlexBookColors.current
    val scrubber = ChapterTimeCalculator.computeScrubberDisplay(
        state = playback,
        scope = uiState.preferences.progressScope,
        timeDisplayMode = uiState.preferences.timeDisplayMode
    )
    val isPodcast = book?.isPodcastItem == true
    val currentTrackChapters = remember(playback.chapters, playback.currentTrackIndex) {
        playback.chapters.filter { it.trackIndex == playback.currentTrackIndex }
    }
    val hasPodcastIntraChapters = isPodcast && currentTrackChapters.size > 1

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val sliderValue = if (isDragging) dragFraction else scrubber.fraction

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isWide) Alignment.Start else Alignment.CenterHorizontally
    ) {
        // Scrubber slider matching `.player-progress` (with subtle chapter tick marks for podcast chapters)
        Box(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = sliderValue,
                onValueChange = {
                    isDragging = true
                    dragFraction = it
                },
                onValueChangeFinished = {
                    isDragging = false
                    onSeekFraction(dragFraction)
                },
                colors = SliderDefaults.colors(
                    thumbColor = extendedColors.accent,
                    activeTrackColor = extendedColors.seekFill,
                    inactiveTrackColor = extendedColors.seekTrack
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (hasPodcastIntraChapters && scrubber.totalMs > 0L) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp)
                ) {
                    val y = size.height / 2f
                    val activeChapterId = playback.currentChapter?.id
                    currentTrackChapters.forEach { ch ->
                        if (ch.startOffsetMs > 0L && ch.startOffsetMs < scrubber.totalMs) {
                            val frac = (ch.startOffsetMs.toFloat() / scrubber.totalMs.toFloat())
                                .coerceIn(0f, 1f)
                            val x = size.width * frac
                            val isActiveTick = ch.id == activeChapterId
                            drawCircle(
                                color = if (isActiveTick) {
                                    extendedColors.accent
                                } else {
                                    extendedColors.muted.copy(alpha = 0.55f)
                                },
                                radius = if (isActiveTick) 2.6.dp.toPx() else 2.0.dp.toPx(),
                                center = Offset(x, y)
                            )
                        }
                    }
                }
            }
        }

        // Tappable left (#currentTime -> toggles Chapter / Full Book for audiobooks) & right (#totalTime -> Total / Remaining)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .then(
                        if (!isPodcast) Modifier.clickable(onClick = onToggleProgressScope) else Modifier
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = scrubber.leftLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        isPodcast -> "EPISODE"
                        uiState.preferences.progressScope == ProgressScope.CURRENT_CHAPTER -> "CHAPTER"
                        else -> "BOOK"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = extendedColors.accentDark
                )
            }

            Text(
                text = scrubber.rightLabel,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = extendedColors.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleTimeDisplayMode)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height((sectionSpacing - 2.dp).coerceAtLeast(12.dp)))

        // Transport Controls matching `.player-controls`:
        // subtle prev/next chapter icons flanking pill `-30s`, prominent Plex gold Play/Pause circle, pill `+30s`
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isWide) {
                Arrangement.spacedBy(14.dp, Alignment.Start)
            } else {
                Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevChapter,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous chapter",
                    tint = extendedColors.muted,
                    modifier = Modifier.size(24.dp)
                )
            }

            SkipPillButton(
                label = "-30s",
                contentDescription = "Rewind 30 seconds",
                onClick = onRewind30
            )

            FilledIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .size(playButtonSize)
                    .shadow(elevation = 4.dp, shape = CircleShape),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = extendedColors.accent,
                    contentColor = WarmLightText
                )
            ) {
                if (playback.isBuffering) {
                    CircularProgressIndicator(
                        color = WarmLightText,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(26.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            SkipPillButton(
                label = "+30s",
                contentDescription = "Forward 30 seconds",
                onClick = onForward30
            )

            IconButton(
                onClick = onNextChapter,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next chapter",
                    tint = extendedColors.muted,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(sectionSpacing))

        // Extras Row matching `.player-extras`: SPEED dropdown + CHAPTER modal button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            // SPEED control
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "SPEED",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = extendedColors.muted
                )
                Surface(
                    onClick = onOpenSpeed,
                    shape = RoundedCornerShape(8.dp),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = TimeFormatter.formatSpeed(playback.playbackSpeed),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Select speed",
                            tint = extendedColors.muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // CHAPTER / EPISODE / TRACK picker button
            val isMusicOrPlaylist = book != null && (book.isMusicLibraryItem || book.isPlaylistItem)
            val pickerHeaderLabel = when {
                hasPodcastIntraChapters -> {
                    val localChapterIdx = currentTrackChapters
                        .indexOfFirst { it.id == playback.currentChapter?.id }
                        .coerceAtLeast(0)
                    "CHAPTER (${localChapterIdx + 1}/${currentTrackChapters.size})"
                }
                isPodcast -> {
                    val prefix = if (book.isPodcastNowPlayingQueue) "UP NEXT" else "EPISODE"
                    if (playback.tracks.isNotEmpty()) {
                        "$prefix (${playback.currentTrackIndex + 1}/${playback.tracks.size})"
                    } else {
                        prefix
                    }
                }
                isMusicOrPlaylist -> {
                    if (playback.chapters.isNotEmpty()) {
                        "TRACK (${playback.currentChapterIndex + 1}/${playback.chapters.size})"
                    } else {
                        "TRACK"
                    }
                }
                else -> {
                    if (playback.chapters.isNotEmpty()) {
                        "CHAPTER (${playback.currentChapterIndex + 1}/${playback.chapters.size})"
                    } else {
                        "CHAPTER"
                    }
                }
            }
            val pickerButtonTitle = when {
                hasPodcastIntraChapters -> playback.currentChapter?.title ?: "Select Chapter"
                isPodcast -> playback.currentTrack?.title ?: playback.currentChapter?.title ?: "Select Episode"
                isMusicOrPlaylist -> playback.currentChapter?.title ?: "Select Track"
                else -> playback.currentChapter?.title ?: "Select Chapter"
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = pickerHeaderLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = extendedColors.muted
                )
                Surface(
                    onClick = onOpenChapters,
                    shape = RoundedCornerShape(8.dp),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = pickerButtonTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (isMusicOrPlaylist) "Open track list" else "Open chapter list",
                            tint = extendedColors.muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Download CTA / Progress for Plex books, albums, playlists & individual songs
        val currentTrack = uiState.currentTrackWithLiveDownload
        val currentTrackDownload = currentTrack?.id?.let { uiState.trackDownloads[it] }
        val isActiveBookDownload = uiState.activeDownload?.status == DownloadStatus.DOWNLOADING ||
            uiState.activeDownload?.status == DownloadStatus.QUEUED
        val isActiveTrackDownload = currentTrackDownload?.status == DownloadStatus.DOWNLOADING ||
            currentTrackDownload?.status == DownloadStatus.QUEUED
        val shouldShowDownloadSection = book != null &&
            book.source == BookSource.PLEX &&
            (!uiState.areAllTracksDownloaded || isActiveBookDownload || isActiveTrackDownload)

        if (shouldShowDownloadSection) {
            Spacer(modifier = Modifier.height(14.dp))
            PlayerDownloadAction(
                book = book,
                downloadedTrackCount = uiState.downloadedTrackCount,
                totalTrackCount = uiState.effectiveTracks.size,
                downloadProgress = uiState.activeDownload,
                currentTrack = currentTrack,
                currentTrackDownload = currentTrackDownload,
                isOnline = uiState.isOnline,
                isWide = isWide,
                onDownload = onDownloadBook,
                onCancelDownload = onCancelDownload,
                onDownloadTrack = onDownloadTrack,
                onCancelTrackDownload = onCancelTrackDownload,
                onPromptDeleteTrack = onPromptDeleteTrack
            )
        }
    }
}

@Composable
private fun SkipPillButton(
    label: String,
    contentDescription: String,
    onClick: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = extendedColors.panel,
        border = BorderStroke(1.dp, extendedColors.border),
        modifier = Modifier.semantics { this.contentDescription = contentDescription }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun PlayerDownloadAction(
    book: Book,
    downloadedTrackCount: Int,
    totalTrackCount: Int,
    downloadProgress: DownloadProgress?,
    currentTrack: Track?,
    currentTrackDownload: DownloadProgress?,
    isOnline: Boolean,
    isWide: Boolean,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDownloadTrack: (String) -> Unit,
    onCancelTrackDownload: (String) -> Unit,
    onPromptDeleteTrack: (Track) -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val isDownloading = downloadProgress != null &&
        (downloadProgress.status == DownloadStatus.DOWNLOADING || downloadProgress.status == DownloadStatus.QUEUED)
    val isTrackDownloading = currentTrackDownload != null &&
        (currentTrackDownload.status == DownloadStatus.DOWNLOADING || currentTrackDownload.status == DownloadStatus.QUEUED)
    val showIndividualSongButton = (book.isMusicLibraryItem || book.isPlaylistItem) &&
        totalTrackCount > 1 &&
        currentTrack != null
    val isCurrentTrackDownloaded = !currentTrack?.localUri.isNullOrBlank()

    val fullDownloadLabel = when {
        book.isPlaylistItem && downloadedTrackCount > 0 -> "Download All Songs"
        book.isPlaylistItem -> "Download Playlist"
        book.isMusicLibraryItem && downloadedTrackCount > 0 -> "Download All Songs"
        book.isMusicLibraryItem -> "Download Album"
        else -> "Download"
    }

    if (isDownloading) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val pct = (downloadProgress.progressFraction * 100).toInt()
                    Text(
                        text = if (downloadProgress.status == DownloadStatus.QUEUED) {
                            "Download queued..."
                        } else {
                            "Downloading for offline... $pct%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = extendedColors.accentDark
                    )
                    IconButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = "Cancel download",
                            tint = extendedColors.muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { downloadProgress.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = extendedColors.accent,
                    trackColor = extendedColors.seekTrack
                )
            }
        }
    } else if (isOnline || isTrackDownloading || isCurrentTrackDownloaded) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isWide) {
                Arrangement.spacedBy(10.dp, Alignment.Start)
            } else {
                Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isOnline) {
                // Plex Gold pill Download button matching `.btn-download`
                Button(
                    onClick = onDownload,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extendedColors.accent,
                        contentColor = WarmLightText
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = fullDownloadLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (showIndividualSongButton) {
                when {
                    isTrackDownloading -> {
                        Surface(
                            onClick = { onCancelTrackDownload(currentTrack.id) },
                            shape = RoundedCornerShape(50),
                            color = extendedColors.panel,
                            border = BorderStroke(1.dp, extendedColors.accent)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = extendedColors.accent
                                )
                                val pct = (currentTrackDownload.progressFraction * 100).toInt()
                                Text(
                                    text = if (currentTrackDownload.status == DownloadStatus.QUEUED) {
                                        "Queued..."
                                    } else {
                                        "Song $pct%"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = extendedColors.accentDark
                                )
                            }
                        }
                    }

                    isCurrentTrackDownloaded -> {
                        Surface(
                            onClick = { onPromptDeleteTrack(currentTrack) },
                            shape = RoundedCornerShape(50),
                            color = extendedColors.downloadedBadgeBg,
                            border = BorderStroke(1.dp, extendedColors.downloadedBadgeBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflinePin,
                                    contentDescription = "Manage downloaded song",
                                    tint = extendedColors.downloadedText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Song Saved",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = extendedColors.downloadedText
                                )
                            }
                        }
                    }

                    isOnline -> {
                        Surface(
                            onClick = { onDownloadTrack(currentTrack.id) },
                            shape = RoundedCornerShape(50),
                            color = extendedColors.panel,
                            border = BorderStroke(1.dp, extendedColors.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download current song",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "This Song",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedPickerDialog(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 380.dp),
            shape = RoundedCornerShape(12.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Playback Speed",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = extendedColors.accent
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close speed picker",
                            tint = extendedColors.muted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
                Spacer(modifier = Modifier.height(12.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(PlayerViewModel.SPEED_STEPS) { speed ->
                        val isSelected = kotlin.math.abs(speed - currentSpeed) < 0.05f
                        Surface(
                            onClick = { onSelectSpeed(speed) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) extendedColors.accent else MaterialTheme.colorScheme.background,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) extendedColors.accent else extendedColors.border
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = TimeFormatter.formatSpeed(speed),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) WarmLightText else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Distributes children evenly across the available height (including top/bottom breathing room)
 * while guaranteeing at least [minSpace] between adjacent items and degrading cleanly to
 * top-aligned fixed spacing when the content needs to scroll on compact screens.
 */
private fun spacedEvenlyAtLeast(minSpace: Dp): Arrangement.Vertical =
    object : Arrangement.Vertical {
        override val spacing: Dp = minSpace

        override fun Density.arrange(
            totalSize: Int,
            sizes: IntArray,
            outPositions: IntArray
        ) {
            if (sizes.isEmpty()) return
            val minSpacePx = minSpace.roundToPx()
            val contentSize = sizes.sum()
            val minInnerTotal = contentSize + minSpacePx * (sizes.size - 1)
            val minOuterTotal = contentSize + minSpacePx * (sizes.size + 1)

            when {
                totalSize <= minInnerTotal -> {
                    var y = 0
                    for (i in sizes.indices) {
                        outPositions[i] = y
                        y += sizes[i] + minSpacePx
                    }
                }

                totalSize <= minOuterTotal -> {
                    var y = (totalSize - minInnerTotal) / 2
                    for (i in sizes.indices) {
                        outPositions[i] = y
                        y += sizes[i] + minSpacePx
                    }
                }

                else -> {
                    val gap = (totalSize - contentSize).toFloat() / (sizes.size + 1)
                    var y = gap
                    for (i in sizes.indices) {
                        outPositions[i] = y.toInt()
                        y += sizes[i] + gap
                    }
                }
            }
        }
    }
