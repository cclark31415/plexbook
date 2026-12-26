package com.chrisclark.plexbook.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.domain.util.TimeFormatter
import com.chrisclark.plexbook.ui.adaptive.AdaptiveLayoutInfo
import com.chrisclark.plexbook.ui.components.ChapterSelectionSheet
import com.chrisclark.plexbook.ui.components.OfflineBanner
import com.chrisclark.plexbook.ui.components.SpectrumCanvas
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.WarmLightText
import kotlinx.coroutines.flow.StateFlow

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
    onDeleteTrackDownload: (String) -> Unit = {}
) {
    val extendedColors = LocalPlexBookColors.current
    val playback = uiState.playbackState
    val book = playback.book

    var showChapterSheet by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showDeleteDownloadConfirm by remember { mutableStateOf(false) }
    var trackPendingDelete by remember { mutableStateOf<Track?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(extendedColors.playerBackground)
    ) {
        // Compact PlexBook player top bar with "← Library" ghost button & spectrum toggle
        Surface(
            color = extendedColors.panel,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        onClick = onBack,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, extendedColors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Library",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Library",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Text(
                        text = "PlexBook",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = extendedColors.accentDark
                    )

                    Surface(
                        onClick = onToggleSpectrum,
                        shape = RoundedCornerShape(8.dp),
                        color = if (uiState.preferences.spectrumEnabled) {
                            extendedColors.accentLight
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        border = BorderStroke(
                            1.dp,
                            if (uiState.preferences.spectrumEnabled) extendedColors.accent else extendedColors.border
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.preferences.spectrumEnabled) {
                                    Icons.Rounded.Album
                                } else {
                                    Icons.Rounded.GraphicEq
                                },
                                contentDescription = if (uiState.preferences.spectrumEnabled) {
                                    "Show album art"
                                } else {
                                    "Show audio spectrum"
                                },
                                tint = if (uiState.preferences.spectrumEnabled) {
                                    extendedColors.accentDark
                                } else {
                                    extendedColors.muted
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (uiState.preferences.spectrumEnabled) "Art" else "Spectrum",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (uiState.preferences.spectrumEnabled) {
                                    extendedColors.accentDark
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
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
                        text = "Loading audiobook...",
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
                    text = "Select an audiobook from the library to start listening.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extendedColors.muted
                )
            }
            return
        }

        // Adaptive Player Layout matching plexbook_capacitor CSS media queries & Fold postures
        when {
            layoutInfo.useTabletopPlayer -> {
                // Tabletop / Flex posture: Art constrained to upper half, centered controls below hinge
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
                                showSpectrum = uiState.preferences.spectrumEnabled,
                                spectrumBandsFlow = spectrumBandsFlow,
                                isPlaying = playback.isPlaying,
                                onToggleSpectrum = onToggleSpectrum,
                                modifier = Modifier
                                    .fillMaxHeight(0.84f)
                                    .aspectRatio(1f)
                            )
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                horizontalAlignment = Alignment.Start
                            ) {
                                BookHeaderMeta(
                                    book = book,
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

            layoutInfo.useTwoPanePlayer -> {
                // Open Pixel Fold / Book posture / Tablet (>= 700dp):
                // 2-column grid — Left: generously sized square art/spectrum; Right: meta, progress, controls & extras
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
                                showSpectrum = uiState.preferences.spectrumEnabled,
                                spectrumBandsFlow = spectrumBandsFlow,
                                isPlaying = playback.isPlaying,
                                onToggleSpectrum = onToggleSpectrum,
                                modifier = Modifier.size(twoPaneArtSize)
                            )
                        }

                        Spacer(modifier = Modifier.width(spacerWidth))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(22.dp)
                        ) {
                            BookHeaderMeta(
                                book = book,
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

            else -> {
                // Phone / Closed Pixel Fold Cover screen:
                // Scales artwork/spectrum generously in both X & Y on larger phones and distributes sections evenly vertically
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
                        viewportHeight >= 760.dp -> 22.dp
                        viewportHeight >= 660.dp -> 18.dp
                        else -> 14.dp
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
                                showSpectrum = uiState.preferences.spectrumEnabled,
                                spectrumBandsFlow = spectrumBandsFlow,
                                isPlaying = playback.isPlaying,
                                onToggleSpectrum = onToggleSpectrum,
                                modifier = Modifier.size(compactArtSize)
                            )

                            BookHeaderMeta(
                                book = book,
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

    // Chapter / Track Selection Modal (`#chapterModal`)
    if (showChapterSheet && book != null) {
        val isMusicOrPlaylist = book.isMusicLibraryItem || book.isPlaylistItem
        val allowTrackDownloads = book.source == BookSource.PLEX &&
            (isMusicOrPlaylist || uiState.effectiveTracks.size > 1)
        ChapterSelectionSheet(
            chapters = playback.chapters,
            currentChapterIndex = playback.currentChapterIndex,
            onSelectChapter = onSelectChapter,
            onDismiss = { showChapterSheet = false },
            title = if (isMusicOrPlaylist) "Tracks" else "Select Chapter",
            tracks = uiState.effectiveTracks,
            trackDownloads = uiState.trackDownloads,
            allowTrackDownload = allowTrackDownloads,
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
private fun ArtworkOrSpectrumBox(
    book: Book,
    showSpectrum: Boolean,
    spectrumBandsFlow: StateFlow<SpectrumSnapshot>,
    isPlaying: Boolean,
    onToggleSpectrum: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = shape, clip = false)
            .clip(shape)
            .background(extendedColors.artworkBackground)
            .border(1.dp, extendedColors.border.copy(alpha = 0.7f), shape)
            .clickable(onClick = onToggleSpectrum),
        contentAlignment = Alignment.Center
    ) {
        if (showSpectrum) {
            val spectrumSnapshot by spectrumBandsFlow.collectAsState()
            SpectrumCanvas(
                snapshot = spectrumSnapshot,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val art = book.displayArtwork
            if (art != null) {
                AsyncImage(
                    model = art,
                    contentDescription = "${book.title} cover art (tap to toggle spectrum)",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = extendedColors.muted.copy(alpha = 0.45f),
                    modifier = Modifier.size(64.dp)
                )
            }
        }
    }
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
    isLargePhone: Boolean = false
) {
    val extendedColors = LocalPlexBookColors.current
    val alignment = if (textAlign == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = book.title,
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
            text = book.author,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = when {
                    isWide -> 16.sp
                    isLargePhone -> 15.sp
                    else -> 14.sp
                }
            ),
            color = extendedColors.muted,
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
            onPromptDeleteDownload = onPromptDeleteDownload
        )
    }
}

/**
 * Matches `.player-source-badge` in plexbook_capacitor:
 * - Downloaded Plex: green translucent pill ("DOWNLOADED • PLAYING LOCALLY" or "X/Y SONGS DOWNLOADED"), clickable to delete
 * - Streaming Plex: amber translucent pill ("STREAMING FROM PLEX")
 * - Local file: subtle neutral pill ("LOCAL FILE")
 */
@Composable
private fun PlayerSourceBadge(
    book: Book,
    downloadedTrackCount: Int,
    totalTrackCount: Int,
    areAllTracksDownloaded: Boolean,
    onPromptDeleteDownload: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val hasPartialDownloads = totalTrackCount > 1 &&
        downloadedTrackCount > 0 &&
        !areAllTracksDownloaded

    when {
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

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val sliderValue = if (isDragging) dragFraction else scrubber.fraction

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isWide) Alignment.Start else Alignment.CenterHorizontally
    ) {
        // Scrubber slider matching `.player-progress`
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

        // Tappable left (#currentTime -> toggles Chapter / Full Book) & right (#totalTime -> Total / Remaining)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleProgressScope)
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
                    text = if (uiState.preferences.progressScope == ProgressScope.CURRENT_CHAPTER) {
                        "CHAPTER"
                    } else {
                        "BOOK"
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

            // CHAPTER / TRACK picker button
            val isMusicOrPlaylist = book != null && (book.isMusicLibraryItem || book.isPlaylistItem)
            val pickerHeaderPrefix = if (isMusicOrPlaylist) "TRACK" else "CHAPTER"
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (playback.chapters.isNotEmpty()) {
                        "$pickerHeaderPrefix (${playback.currentChapterIndex + 1}/${playback.chapters.size})"
                    } else {
                        pickerHeaderPrefix
                    },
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
                            text = playback.currentChapter?.title
                                ?: if (isMusicOrPlaylist) "Select Track" else "Select Chapter",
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
