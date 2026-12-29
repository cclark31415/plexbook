package com.chrisclark.plexbook.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chrisclark.plexbook.domain.model.PODCAST_AUTO_DOWNLOAD_OPTIONS
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.SIMULTANEOUS_DOWNLOAD_OPTIONS
import com.chrisclark.plexbook.domain.model.ThemeMode
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.ui.components.OfflineBanner
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.WarmLightText

@Composable
fun PreferencesScreen(
    uiState: PreferencesUiState,
    onBack: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetSpectrumEnabled: (Boolean) -> Unit,
    onSetProgressScope: (ProgressScope) -> Unit,
    onSetTimeDisplayMode: (TimeDisplayMode) -> Unit,
    onConnectPlex: () -> Unit,
    onChangePlexLibraries: () -> Unit,
    onDisconnectPlex: () -> Unit,
    onOpenGitHubIssues: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSetMaxSimultaneousDownloads: (Int) -> Unit = {},
    onSetBackgroundDownloadsEnabled: (Boolean) -> Unit = {},
    onSetDownloadOnWifiOnly: (Boolean) -> Unit = {},
    onSetPodcastAutoDownloadEnabled: (Boolean) -> Unit = {},
    onSetPodcastAutoDownloadCount: (Int) -> Unit = {},
    onSetPodcastAutoArchiveFinished: (Boolean) -> Unit = {},
    onSetPodcastAutoDeleteFinished: (Boolean) -> Unit = {}
) {
    val extendedColors = LocalPlexBookColors.current
    val prefs = uiState.preferences

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // `.topbar`-style Preferences header
        Surface(
            color = extendedColors.panel,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Preferences",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = extendedColors.accentDark
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
            }
        }

        OfflineBanner(visible = !uiState.isOnline)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Display & Playback section (matches `#prefsModal`)
                PrefsSectionCard(title = "DISPLAY & PLAYBACK") {
                    Text(
                        text = "Theme",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            PlexOptionChip(
                                label = when (mode) {
                                    ThemeMode.SYSTEM -> "System"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                },
                                selected = prefs.themeMode == mode,
                                onClick = { onSetThemeMode(mode) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Show audio spectrum",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Display real-time 32-band visualizer instead of album art",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                        Switch(
                            checked = prefs.spectrumEnabled,
                            onCheckedChange = onSetSpectrumEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = WarmLightText,
                                checkedTrackColor = extendedColors.accent,
                                uncheckedBorderColor = extendedColors.border
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Progress Bar Scope",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlexOptionChip(
                            label = "Current Chapter",
                            selected = prefs.progressScope == ProgressScope.CURRENT_CHAPTER,
                            onClick = { onSetProgressScope(ProgressScope.CURRENT_CHAPTER) }
                        )
                        PlexOptionChip(
                            label = "Full Book",
                            selected = prefs.progressScope == ProgressScope.TOTAL_BOOK,
                            onClick = { onSetProgressScope(ProgressScope.TOTAL_BOOK) }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Time Display Mode",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlexOptionChip(
                            label = "Total Time",
                            selected = prefs.timeDisplayMode == TimeDisplayMode.TOTAL,
                            onClick = { onSetTimeDisplayMode(TimeDisplayMode.TOTAL) }
                        )
                        PlexOptionChip(
                            label = "Remaining (-1:32:26)",
                            selected = prefs.timeDisplayMode == TimeDisplayMode.REMAINING,
                            onClick = { onSetTimeDisplayMode(TimeDisplayMode.REMAINING) }
                        )
                    }
                }

                // Downloads section (concurrent & background downloads)
                PrefsSectionCard(title = "DOWNLOADS") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Allow background downloads",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Continue downloading playlists, albums, and audiobooks when the app is in the background or the screen is off",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                        Switch(
                            checked = prefs.backgroundDownloadsEnabled,
                            onCheckedChange = onSetBackgroundDownloadsEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = WarmLightText,
                                checkedTrackColor = extendedColors.accent,
                                uncheckedBorderColor = extendedColors.border
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Download on Wi-Fi only",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Only download audiobooks, music, playlists, and podcast episodes when connected to an unmetered Wi-Fi network",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                        Switch(
                            checked = prefs.downloadOnWifiOnly,
                            onCheckedChange = onSetDownloadOnWifiOnly,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = WarmLightText,
                                checkedTrackColor = extendedColors.accent,
                                uncheckedBorderColor = extendedColors.border
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Simultaneous downloads",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (prefs.maxSimultaneousDownloads == 1) {
                            "Download 1 item at a time; additional items wait in a queue"
                        } else {
                            "Download up to ${prefs.maxSimultaneousDownloads} items at a time; additional items wait in a queue"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.muted
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SIMULTANEOUS_DOWNLOAD_OPTIONS.forEach { count ->
                            PlexOptionChip(
                                label = if (count == 1) "1" else "$count",
                                selected = prefs.maxSimultaneousDownloads == count,
                                onClick = { onSetMaxSimultaneousDownloads(count) }
                            )
                        }
                    }
                }

                // Podcasts section (auto-download 1..5, auto-archive, auto-delete)
                PrefsSectionCard(title = "PODCASTS") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Auto-download episodes",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Automatically check subscribed feeds every 4 hours and download the newest unarchived episodes",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                        Switch(
                            checked = prefs.podcastAutoDownloadEnabled,
                            onCheckedChange = onSetPodcastAutoDownloadEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = WarmLightText,
                                checkedTrackColor = extendedColors.accent,
                                uncheckedBorderColor = extendedColors.border
                            )
                        )
                    }

                    if (prefs.podcastAutoDownloadEnabled) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Episodes to auto-download per podcast",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (prefs.podcastAutoDownloadCount == 1) {
                                "Keep the latest 1 active episode downloaded offline"
                            } else {
                                "Keep up to ${prefs.podcastAutoDownloadCount} newest active episodes downloaded offline"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extendedColors.muted
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            PODCAST_AUTO_DOWNLOAD_OPTIONS.forEach { count ->
                                PlexOptionChip(
                                    label = "$count",
                                    selected = prefs.podcastAutoDownloadCount == count,
                                    onClick = { onSetPodcastAutoDownloadCount(count) }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Auto-archive finished episodes",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Move completed episodes out of the active RSS list automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                        Switch(
                            checked = prefs.podcastAutoArchiveFinished,
                            onCheckedChange = onSetPodcastAutoArchiveFinished,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = WarmLightText,
                                checkedTrackColor = extendedColors.accent,
                                uncheckedBorderColor = extendedColors.border
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border.copy(alpha = 0.6f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Auto-delete finished episodes",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Remove downloaded episode audio files automatically after playback finishes",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                        Switch(
                            checked = prefs.podcastAutoDeleteFinished,
                            onCheckedChange = onSetPodcastAutoDeleteFinished,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = WarmLightText,
                                checkedTrackColor = extendedColors.accent,
                                uncheckedBorderColor = extendedColors.border
                            )
                        )
                    }
                }

                // Plex Connection section
                PrefsSectionCard(title = "PLEX CONNECTION") {
                    if (prefs.isPlexConnected) {
                        Text(
                            text = "Connected to ${prefs.plexServerName ?: "Plex Server"}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${prefs.selectedLibraryKeys.size} library section(s) selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = extendedColors.muted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onChangePlexLibraries,
                                enabled = uiState.isOnline,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, extendedColors.border)
                            ) {
                                Text("Change Libraries", color = MaterialTheme.colorScheme.onSurface)
                            }
                            OutlinedButton(
                                onClick = onDisconnectPlex,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, extendedColors.border)
                            ) {
                                Text("Disconnect Plex", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    } else {
                        Text(
                            text = "Not connected to a Plex Media Server.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = extendedColors.muted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = onConnectPlex,
                            enabled = uiState.isOnline,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extendedColors.accent,
                                contentColor = WarmLightText
                            )
                        ) {
                            Text("Connect Plex", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Feedback & Issues + Updates section
                PrefsSectionCard(title = "FEEDBACK & ISSUES") {
                    Text(
                        text = "Found a bug or have a feature request? Report it on GitHub or check for the latest release.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.muted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onOpenGitHubIssues,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extendedColors.accent,
                                contentColor = WarmLightText
                            )
                        ) {
                            Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("GitHub Issues Page", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onCheckForUpdates,
                            enabled = !uiState.isCheckingUpdate,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, extendedColors.border),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            if (uiState.isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = extendedColors.accent
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Check Updates", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }

                    uiState.updateStatusMessage?.let { msg ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = extendedColors.accentDark
                        )
                        uiState.latestRelease?.let { rel ->
                            TextButton(
                                onClick = { onOpenReleaseUrl(rel.htmlUrl) },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Open ${rel.name} on GitHub",
                                    color = extendedColors.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // About PlexBook & Features (matching `#prefsModal` About & Features)
                PrefsSectionCard(title = "ABOUT PLEXBOOK") {
                    Text(
                        text = "PlexBook v2.4.2 — Audiobook, Music & Podcast Player",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Stream non-DRM audiobooks from your Plex Media Server or play local files with full chapter support, offline downloads, and hardware audio visualization.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.muted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "FEATURES",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = extendedColors.accent
                    )
                    val features = listOf(
                        "Plex Media Server OAuth & multi-library streaming",
                        "Local audio file & persistent folder import (MP3, M4B, M4A, FLAC, OGG)",
                        "Embedded M4B/MP4 chapter parsing & custom chapter picker",
                        "Full-book offline downloads with automatic local playback",
                        "Real-time 32-band PCM audio spectrum visualizer",
                        "Android Auto & foldable (Pixel Fold) adaptive layouts"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        features.forEach { feature ->
                            Text(
                                text = "•  $feature",
                                style = MaterialTheme.typography.bodySmall,
                                color = extendedColors.muted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PrefsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = extendedColors.panel,
        border = BorderStroke(1.dp, extendedColors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                ),
                color = extendedColors.accent
            )
            content()
        }
    }
}

@Composable
private fun PlexOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) extendedColors.accent else MaterialTheme.colorScheme.background,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) extendedColors.accent else extendedColors.border
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) WarmLightText else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
