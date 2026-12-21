package com.chrisclark.plexbook.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.chrisclark.plexbook.domain.model.ThemeMode

// Official Plex-inspired amber/gold accents & PlexBook warm charcoal/parchment surfaces
val PlexGold = Color(0xFFE5A00D)
val PlexGoldDark = Color(0xFFC4880A)
val PlexGoldBright = Color(0xFFF0B830)
val PlexGoldLightTint = Color(0xFFFDF0D0)
val PlexGoldDarkTint = Color(0xFF3D3020)

// Light mode tokens (--bg, --panel, --player-bg, --art-bg, --text, --muted, --border)
val WarmLightBg = Color(0xFFF4F0EB)
val WarmLightPanel = Color(0xFFFFFFFF)
val WarmLightPlayerBg = Color(0xFFFAF7F3)
val WarmLightArtBg = Color(0xFFE8E0D6)
val WarmLightText = Color(0xFF1B1510)
val WarmLightMuted = Color(0xFF7A6E62)
val WarmLightBorder = Color(0xFFD9D0C7)

// Dark mode tokens matching Plex & plexbook_capacitor dark theme
val WarmDarkBg = Color(0xFF1A1410)
val WarmDarkPanel = Color(0xFF2A2218)
val WarmDarkPlayerBg = Color(0xFF221C14)
val WarmDarkArtBg = Color(0xFF3D3428)
val WarmDarkText = Color(0xFFE8E0D6)
val WarmDarkMuted = Color(0xFF94887A)
val WarmDarkBorder = Color(0xFF3D3428)

@Immutable
data class PlexBookExtendedColors(
    val panel: Color,
    val border: Color,
    val muted: Color,
    val accent: Color,
    val accentDark: Color,
    val accentLight: Color,
    val playerBackground: Color,
    val artworkBackground: Color,
    val seekTrack: Color,
    val seekFill: Color,
    val offlineBannerBg: Color,
    val offlineBannerText: Color,
    val downloadedText: Color,
    val downloadedBadgeBg: Color,
    val downloadedBadgeBorder: Color,
    val streamingBadgeBg: Color,
    val streamingBadgeBorder: Color,
    val localBadgeBg: Color,
    val localBadgeBorder: Color
)

val LocalPlexBookColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = PlexGold,
    onPrimary = WarmLightText,
    primaryContainer = PlexGoldLightTint,
    onPrimaryContainer = WarmLightText,
    secondary = PlexGoldDark,
    onSecondary = Color.White,
    secondaryContainer = WarmLightArtBg,
    onSecondaryContainer = WarmLightText,
    background = WarmLightBg,
    onBackground = WarmLightText,
    surface = WarmLightPanel,
    onSurface = WarmLightText,
    surfaceVariant = WarmLightPlayerBg,
    onSurfaceVariant = WarmLightMuted,
    outline = WarmLightBorder,
    outlineVariant = WarmLightArtBg,
    error = Color(0xFFB3261E),
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = PlexGold,
    onPrimary = WarmLightText,
    primaryContainer = PlexGoldDarkTint,
    onPrimaryContainer = WarmDarkText,
    secondary = PlexGoldBright,
    onSecondary = WarmLightText,
    secondaryContainer = WarmDarkArtBg,
    onSecondaryContainer = WarmDarkText,
    background = WarmDarkBg,
    onBackground = WarmDarkText,
    surface = WarmDarkPanel,
    onSurface = WarmDarkText,
    surfaceVariant = WarmDarkPlayerBg,
    onSurfaceVariant = WarmDarkMuted,
    outline = WarmDarkBorder,
    outlineVariant = WarmDarkArtBg,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

private val LightExtendedColors = PlexBookExtendedColors(
    panel = WarmLightPanel,
    border = WarmLightBorder,
    muted = WarmLightMuted,
    accent = PlexGold,
    accentDark = PlexGoldDark,
    accentLight = PlexGoldLightTint,
    playerBackground = WarmLightPlayerBg,
    artworkBackground = WarmLightArtBg,
    seekTrack = WarmLightBorder,
    seekFill = PlexGold,
    offlineBannerBg = PlexGoldLightTint,
    offlineBannerText = PlexGoldDark,
    downloadedText = Color(0xFF2E7D32),
    downloadedBadgeBg = Color(0x1F2E7D32),
    downloadedBadgeBorder = Color(0x4D2E7D32),
    streamingBadgeBg = Color(0x1AE65100),
    streamingBadgeBorder = Color(0x40E65100),
    localBadgeBg = Color(0x1A646464),
    localBadgeBorder = Color(0x33646464)
)

private val DarkExtendedColors = PlexBookExtendedColors(
    panel = WarmDarkPanel,
    border = WarmDarkBorder,
    muted = WarmDarkMuted,
    accent = PlexGold,
    accentDark = PlexGoldBright,
    accentLight = PlexGoldDarkTint,
    playerBackground = WarmDarkPlayerBg,
    artworkBackground = WarmDarkArtBg,
    seekTrack = WarmDarkBorder,
    seekFill = PlexGold,
    offlineBannerBg = PlexGoldDarkTint,
    offlineBannerText = PlexGoldBright,
    downloadedText = Color(0xFF81C784),
    downloadedBadgeBg = Color(0x264CAF50),
    downloadedBadgeBorder = Color(0x594CAF50),
    streamingBadgeBg = Color(0x1FE5A00D),
    streamingBadgeBorder = Color(0x4DE5A00D),
    localBadgeBg = Color(0x26A0968A),
    localBadgeBorder = Color(0x40A0968A)
)

@Composable
fun PlexBookTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val extendedColors = if (isDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalPlexBookColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content
        )
    }
}
