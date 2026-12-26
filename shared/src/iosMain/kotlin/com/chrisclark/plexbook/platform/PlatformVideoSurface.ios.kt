package com.chrisclark.plexbook.platform

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

@Composable
actual fun PlatformVideoSurface(
    aspectRatio: Float,
    modifier: Modifier
) {
    Box(modifier = modifier.background(Color.Black))
}

@Composable
actual fun PlatformFullscreenVideoEffect(
    isFullscreen: Boolean,
    orientation: FullscreenOrientation
) {
    // No-op on iOS stub
}
