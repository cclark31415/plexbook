package com.chrisclark.plexbook.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chrisclark.plexbook.domain.model.PlayerVisualMode
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.domain.util.TimeFormatter
import com.chrisclark.plexbook.platform.PlatformVideoSurface
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import kotlinx.coroutines.delay

@Composable
fun FullscreenVideoPlayerOverlay(
    uiState: PlayerUiState,
    onTogglePlayPause: () -> Unit,
    onRewind30: () -> Unit,
    onForward30: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleTimeDisplayMode: () -> Unit,
    onToggleRotation: () -> Unit,
    onSelectVisualMode: (PlayerVisualMode) -> Unit,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val playback = uiState.playbackState
    val book = playback.book
    val isSpokenWord = book?.isSpokenWord ?: true

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(controlsVisible, playback.isPlaying, isScrubbing, interactionTick) {
        if (controlsVisible && playback.isPlaying && !isScrubbing) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    val effectiveScope = ChapterTimeCalculator.effectiveProgressScope(
        state = playback,
        preferredScope = uiState.preferences.progressScope
    )
    val scrubber = ChapterTimeCalculator.computeScrubberDisplay(
        state = playback,
        scope = effectiveScope,
        timeDisplayMode = uiState.preferences.timeDisplayMode
    )
    val displayFraction = if (isScrubbing) scrubFraction else scrubber.fraction
    val displayElapsedMs = if (isScrubbing) {
        (scrubber.totalMs * scrubFraction).toLong()
    } else {
        scrubber.elapsedMs
    }
    val displayRemainingMs = (scrubber.totalMs - displayElapsedMs).coerceAtLeast(0L)
    val leftTimeLabel = TimeFormatter.formatDurationMs(displayElapsedMs)
    val rightTimeLabel = when (uiState.preferences.timeDisplayMode) {
        TimeDisplayMode.TOTAL -> TimeFormatter.formatDurationMs(scrubber.totalMs)
        TimeDisplayMode.REMAINING -> TimeFormatter.formatRemainingMs(displayRemainingMs)
    }

    val headline = playback.currentTrack?.title?.takeIf { it.isNotBlank() }
        ?: book?.title
        ?: "Video"
    val currentTrackChapters = remember(playback.chapters, playback.currentTrackIndex) {
        playback.chapters.filter { it.trackIndex == playback.currentTrackIndex }
    }
    val hasIntraChapters = book?.isPodcastItem == true && currentTrackChapters.size > 1
    val activeChapterTitle = if (hasIntraChapters) {
        playback.currentChapter?.title?.takeIf { it.isNotBlank() && it != headline }
    } else {
        null
    }
    val baseSubheadline = if (book?.isPodcastItem == true) book.title else book?.author.orEmpty()
    val subheadline = when {
        activeChapterTitle != null && baseSubheadline.isNotBlank() && baseSubheadline != headline ->
            "$baseSubheadline • $activeChapterTitle"
        activeChapterTitle != null -> activeChapterTitle
        else -> baseSubheadline
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controlsVisible = !controlsVisible
                if (controlsVisible) interactionTick++
            }
    ) {
        PlatformVideoSurface(
            aspectRatio = playback.videoAspectRatio,
            modifier = Modifier.fillMaxSize()
        )

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.72f),
                                0.28f to Color.Black.copy(alpha = 0.18f),
                                0.72f to Color.Black.copy(alpha = 0.18f),
                                1.0f to Color.Black.copy(alpha = 0.78f)
                            )
                        )
                    )
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Top bar: Exit fullscreen, title, Art/Spectrum switchers, Rotate
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FullscreenExit,
                            contentDescription = "Exit fullscreen video",
                            tint = Color.White
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subheadline.isNotBlank() && subheadline != headline) {
                            Text(
                                text = subheadline,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            onExitFullscreen()
                            onSelectVisualMode(PlayerVisualMode.ARTWORK)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = "Switch to album art",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Art",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            onExitFullscreen()
                            onSelectVisualMode(PlayerVisualMode.SPECTRUM)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Switch to spectrum analyzer",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Spectrum",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            onToggleRotation()
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = "Rotate fullscreen video",
                            tint = Color.White
                        )
                    }
                }

                // Center playback controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    IconButton(
                        onClick = {
                            interactionTick++
                            if (isSpokenWord) onRewind30() else onPrevChapter()
                        },
                        modifier = Modifier
                            .size(52.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isSpokenWord) Icons.Rounded.Replay30 else Icons.Rounded.SkipPrevious,
                            contentDescription = if (isSpokenWord) "Rewind 30 seconds" else "Previous track",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            onTogglePlayPause()
                        },
                        modifier = Modifier
                            .size(68.dp)
                            .background(extendedColors.accent, CircleShape)
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            interactionTick++
                            if (isSpokenWord) onForward30() else onNextChapter()
                        },
                        modifier = Modifier
                            .size(52.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isSpokenWord) Icons.Rounded.Forward30 else Icons.Rounded.SkipNext,
                            contentDescription = if (isSpokenWord) "Forward 30 seconds" else "Next track",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Bottom seek scrubber & episode/chapter navigation
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = displayFraction.coerceIn(0f, 1f),
                            onValueChange = { value ->
                                isScrubbing = true
                                scrubFraction = value
                                interactionTick++
                            },
                            onValueChangeFinished = {
                                isScrubbing = false
                                onSeekFraction(scrubFraction)
                                interactionTick++
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = extendedColors.accent,
                                activeTrackColor = extendedColors.accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (hasIntraChapters && scrubber.totalMs > 0L) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 10.dp)
                            ) {
                                val y = size.height / 2f
                                currentTrackChapters.forEach { ch ->
                                    if (ch.startOffsetMs > 0L && ch.startOffsetMs < scrubber.totalMs) {
                                        val frac = (ch.startOffsetMs.toFloat() / scrubber.totalMs.toFloat())
                                            .coerceIn(0f, 1f)
                                        val x = size.width * frac
                                        drawCircle(
                                            color = Color.White.copy(alpha = 0.72f),
                                            radius = 2.2.dp.toPx(),
                                            center = Offset(x, y)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = leftTimeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )

                        if (playback.tracks.size > 1 || hasIntraChapters) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        interactionTick++
                                        onPrevChapter()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipPrevious,
                                        contentDescription = if (hasIntraChapters) "Previous chapter" else "Previous episode",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    text = TimeFormatter.formatSpeed(playback.playbackSpeed),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                                IconButton(
                                    onClick = {
                                        interactionTick++
                                        onNextChapter()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = if (hasIntraChapters) "Next chapter" else "Next episode",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Text(
                            text = rightTimeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.clickable {
                                interactionTick++
                                onToggleTimeDisplayMode()
                            }
                        )
                    }
                }
            }
        }
    }
}
