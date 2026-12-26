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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.PlexGold
import com.chrisclark.plexbook.ui.theme.PlexGoldBright
import com.chrisclark.plexbook.ui.theme.PlexGoldDark

private val PeakMarkerColor = Color(0xFFFFF3C4)

@Composable
fun SpectrumCanvas(
    snapshot: SpectrumSnapshot,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    showToggleHint: Boolean = true
) {
    val extendedColors = LocalPlexBookColors.current
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val barBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFE082),
                PlexGoldBright,
                PlexGold,
                PlexGoldDark
            )
        )
    }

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
            val bars = snapshot.bars
            val peaks = snapshot.peaks
            val peakAlphas = snapshot.peakAlphas
            val count = bars.size.coerceAtLeast(1)
            val gap = size.width * 0.012f
            val totalGap = gap * (count - 1)
            val barWidth = ((size.width - totalGap) / count).coerceAtLeast(2f)
            val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
            val markerHeight = (barWidth * 0.55f).coerceIn(2.5.dp.toPx(), 4.5.dp.toPx())
            val markerCorner = CornerRadius(markerHeight / 2f, markerHeight / 2f)

            val baselineY = size.height
            for (i in 0 until count) {
                val amp = bars[i].coerceIn(0f, 1f)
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
                    brush = barBrush,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = corner
                )

                // Disappearing peak-hold marker
                val peakAlpha = if (i < peakAlphas.size) peakAlphas[i].coerceIn(0f, 1f) else 0f
                val peakLevel = if (i < peaks.size) peaks[i].coerceIn(0f, 1f) else 0f
                if (peakAlpha > 0.03f && peakLevel > 0.02f) {
                    val peakY = (baselineY - peakLevel * size.height)
                        .coerceIn(0f, (baselineY - markerHeight).coerceAtLeast(0f))
                    drawRoundRect(
                        color = PeakMarkerColor.copy(alpha = peakAlpha),
                        topLeft = Offset(left, peakY),
                        size = Size(barWidth, markerHeight),
                        cornerRadius = markerCorner
                    )
                }
            }
        }

        if (showToggleHint && !isPlaying) {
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
