package com.chrisclark.plexbook.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.PlexGold
import com.chrisclark.plexbook.ui.theme.PlexGoldBright
import com.chrisclark.plexbook.ui.theme.PlexGoldDark

@Composable
fun SpectrumCanvas(
    bands: FloatArray,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(extendedColors.artworkBackground),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 18.dp)
        ) {
            val count = bands.size.coerceAtLeast(1)
            val gap = size.width * 0.012f
            val totalGap = gap * (count - 1)
            val barWidth = ((size.width - totalGap) / count).coerceAtLeast(2f)
            val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

            val brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFFE082),
                    PlexGoldBright,
                    PlexGold,
                    PlexGoldDark
                )
            )

            val baselineY = size.height
            for (i in 0 until count) {
                val amp = bands[i].coerceIn(0f, 1f)
                val barHeight = (amp * size.height).coerceAtLeast(barWidth * 0.9f)
                val left = i * (barWidth + gap)
                val top = baselineY - barHeight

                // Subtle background track bar
                drawRoundRect(
                    color = mutedColor.copy(alpha = 0.14f),
                    topLeft = Offset(left, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = corner
                )

                // Active spectrum bar
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = corner
                )
            }
        }

        if (!isPlaying) {
            Text(
                text = "Tap to show album art",
                style = MaterialTheme.typography.labelMedium,
                color = mutedColor.copy(alpha = 0.8f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
            )
        }
    }
}
