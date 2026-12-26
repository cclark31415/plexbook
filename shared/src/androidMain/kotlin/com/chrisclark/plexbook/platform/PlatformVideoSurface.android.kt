package com.chrisclark.plexbook.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.chrisclark.plexbook.playback.VideoPlayerRegistry

@Composable
actual fun PlatformVideoSurface(
    aspectRatio: Float,
    modifier: Modifier
) {
    val exoPlayer by VideoPlayerRegistry.player.collectAsState()
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(exoPlayer, textureViewRef) {
        val player = exoPlayer
        val view = textureViewRef
        if (player != null && view != null) {
            player.setVideoTextureView(view)
        }
        onDispose {
            if (player != null && view != null) {
                runCatching { player.clearVideoTextureView(view) }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val safeRatio = aspectRatio.coerceIn(0.4f, 3.0f)
        val containerRatio = if (maxHeight.value > 0f) {
            maxWidth.value / maxHeight.value
        } else {
            safeRatio
        }
        val videoModifier = if (containerRatio > safeRatio) {
            Modifier
                .fillMaxHeight()
                .aspectRatio(safeRatio, matchHeightConstraintsFirst = true)
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(safeRatio, matchHeightConstraintsFirst = false)
        }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    keepScreenOn = true
                    textureViewRef = this
                }
            },
            update = { view ->
                view.keepScreenOn = true
                if (textureViewRef !== view) {
                    textureViewRef = view
                }
            },
            modifier = videoModifier
        )
    }
}

@Composable
actual fun PlatformFullscreenVideoEffect(
    isFullscreen: Boolean,
    orientation: FullscreenOrientation
) {
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }

    DisposableEffect(activity, view, isFullscreen, orientation) {
        val window = activity?.window
        if (activity != null && window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (isFullscreen) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = when (orientation) {
                    FullscreenOrientation.SENSOR -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    FullscreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    FullscreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                }
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            if (isFullscreen && activity != null && window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
