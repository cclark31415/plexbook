package com.chrisclark.plexbook.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

enum class FullscreenOrientation {
    SENSOR,
    LANDSCAPE,
    PORTRAIT
}

/**
 * Renders the currently playing media's video stream onto a platform video surface,
 * preserving [aspectRatio] with clean letterboxing/pillarboxing. Detaches automatically
 * when removed from composition so audio playback continues uninterrupted.
 */
@Composable
expect fun PlatformVideoSurface(
    aspectRatio: Float,
    modifier: Modifier = Modifier
)

/**
 * Manages immersive system-bar hiding and orientation changes while fullscreen video mode
 * is active, restoring defaults automatically when exiting fullscreen.
 */
@Composable
expect fun PlatformFullscreenVideoEffect(
    isFullscreen: Boolean,
    orientation: FullscreenOrientation
)
