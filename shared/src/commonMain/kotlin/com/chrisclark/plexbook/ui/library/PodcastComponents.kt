package com.chrisclark.plexbook.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.PodcastFeed
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.repository.PodcastNowPlayingReorder
import com.chrisclark.plexbook.domain.util.TimeFormatter
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.WarmLightText
import kotlinx.coroutines.launch

data class PodcastActionState(
    val isSubmitting: Boolean = false,
    val error: String? = null
)

@Composable
fun PodcastAddByUrlDialog(
    actionState: PodcastActionState,
    onSubmit: (feedUrl: String, username: String?, password: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    var feedUrl by remember { mutableStateOf("") }
    var useAuth by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (!actionState.isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 480.dp),
            shape = RoundedCornerShape(14.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RssFeed,
                            contentDescription = null,
                            tint = extendedColors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Add Podcast by RSS URL",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !actionState.isSubmitting,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = extendedColors.muted
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "RSS FEED URL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = extendedColors.muted
                    )
                    StyledTextField(
                        value = feedUrl,
                        onValueChange = { feedUrl = it },
                        placeholder = "https://feeds.example.com/podcast.xml",
                        enabled = !actionState.isSubmitting
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (useAuth) extendedColors.accent else extendedColors.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = "Feed Authentication",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Optional HTTP Basic username & password",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extendedColors.muted
                                    )
                                }
                            }
                            Switch(
                                checked = useAuth,
                                onCheckedChange = { useAuth = it },
                                enabled = !actionState.isSubmitting,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = WarmLightText,
                                    checkedTrackColor = extendedColors.accent,
                                    uncheckedBorderColor = extendedColors.border
                                )
                            )
                        }

                        if (useAuth) {
                            StyledTextField(
                                value = username,
                                onValueChange = { username = it },
                                placeholder = "Username",
                                enabled = !actionState.isSubmitting
                            )
                            StyledTextField(
                                value = password,
                                onValueChange = { password = it },
                                placeholder = "Password",
                                enabled = !actionState.isSubmitting,
                                visualTransformation = if (passwordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingContent = {
                                    IconButton(
                                        onClick = { passwordVisible = !passwordVisible },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (passwordVisible) {
                                                Icons.Rounded.VisibilityOff
                                            } else {
                                                Icons.Rounded.Visibility
                                            },
                                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                            tint = extendedColors.muted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }

                if (!actionState.error.isNullOrBlank()) {
                    Text(
                        text = actionState.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !actionState.isSubmitting
                    ) {
                        Text("Cancel", color = extendedColors.muted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSubmit(
                                feedUrl.trim(),
                                if (useAuth) username.trim().takeIf { it.isNotBlank() } else null,
                                if (useAuth) password.takeIf { it.isNotEmpty() } else null
                            )
                        },
                        enabled = feedUrl.isNotBlank() && !actionState.isSubmitting,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extendedColors.accent,
                            contentColor = WarmLightText
                        )
                    ) {
                        if (actionState.isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = WarmLightText
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Adding...", fontWeight = FontWeight.Bold)
                        } else {
                            Text("Add Podcast", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastImportDialog(
    actionState: PodcastActionState,
    onPickOpmlFile: () -> Unit,
    onImportText: (content: String, username: String?, password: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    var pastedContent by remember { mutableStateOf("") }
    var useAuth by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (!actionState.isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp),
            shape = RoundedCornerShape(14.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = null,
                            tint = extendedColors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Import Podcasts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !actionState.isSubmitting,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = extendedColors.muted
                        )
                    }
                }

                Text(
                    text = "Import subscriptions from an OPML file exported by another podcast app, or paste OPML XML / RSS URLs below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extendedColors.muted
                )

                Button(
                    onClick = {
                        onDismiss()
                        onPickOpmlFile()
                    },
                    enabled = !actionState.isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extendedColors.accent,
                        contentColor = WarmLightText
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose OPML / XML File", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "OR PASTE OPML / RSS URLS (ONE PER LINE)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = extendedColors.muted
                    )
                    StyledTextField(
                        value = pastedContent,
                        onValueChange = { pastedContent = it },
                        placeholder = "https://feeds.example.com/show1.xml\nhttps://feeds.example.com/show2.xml",
                        enabled = !actionState.isSubmitting,
                        singleLine = false,
                        minHeightDp = 96
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Use shared username & password",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = useAuth,
                        onCheckedChange = { useAuth = it },
                        enabled = !actionState.isSubmitting,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = WarmLightText,
                            checkedTrackColor = extendedColors.accent,
                            uncheckedBorderColor = extendedColors.border
                        )
                    )
                }

                if (useAuth) {
                    StyledTextField(
                        value = username,
                        onValueChange = { username = it },
                        placeholder = "Username",
                        enabled = !actionState.isSubmitting
                    )
                    StyledTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "Password",
                        enabled = !actionState.isSubmitting,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingContent = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                    tint = extendedColors.muted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    )
                }

                if (!actionState.error.isNullOrBlank()) {
                    Text(
                        text = actionState.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !actionState.isSubmitting
                    ) {
                        Text("Cancel", color = extendedColors.muted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            onImportText(
                                pastedContent,
                                if (useAuth) username.trim().takeIf { it.isNotBlank() } else null,
                                if (useAuth) password.takeIf { it.isNotEmpty() } else null
                            )
                        },
                        enabled = pastedContent.isNotBlank() && !actionState.isSubmitting,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, extendedColors.accent)
                    ) {
                        if (actionState.isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = extendedColors.accent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Importing...", color = extendedColors.accentDark, fontWeight = FontWeight.Bold)
                        } else {
                            Text("Import Text", color = extendedColors.accentDark, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastShowDetailView(
    podcast: Book,
    feed: PodcastFeed?,
    episodes: List<Track>,
    showArchived: Boolean,
    isOnline: Boolean,
    isRefreshing: Boolean,
    playbackState: PlaybackState,
    trackDownloads: Map<String, DownloadProgress>,
    horizontalPaddingDp: Int,
    onBack: () -> Unit,
    onRefreshPodcast: () -> Unit,
    onUnsubscribePodcast: () -> Unit,
    onToggleShowArchived: (Boolean) -> Unit,
    onPlayEpisode: (trackIndex: Int) -> Unit,
    onDownloadEpisode: (trackId: String) -> Unit,
    onCancelEpisodeDownload: (trackId: String) -> Unit,
    onDeleteEpisodeDownload: (trackId: String) -> Unit,
    onToggleEpisodeArchived: (trackId: String, archived: Boolean) -> Unit,
    onMarkEpisodeFinished: (trackId: String) -> Unit,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectedEpisodeIds: Set<String> = emptySet(),
    onEnterSelectionMode: (initialTrackId: String?) -> Unit = {},
    onExitSelectionMode: () -> Unit = {},
    onToggleEpisodeSelection: (trackId: String) -> Unit = {},
    onSelectAllEpisodes: () -> Unit = {},
    onUnselectAllEpisodes: () -> Unit = {},
    onArchiveSelectedEpisodes: () -> Unit = {}
) {
    val extendedColors = LocalPlexBookColors.current
    var showUnsubscribeConfirm by remember { mutableStateOf(false) }

    val activeEpisodes = remember(episodes) { episodes.filter { !it.isArchived } }
    val archivedEpisodes = remember(episodes) { episodes.filter { it.isArchived } }
    val displayedEpisodes = if (showArchived) archivedEpisodes else activeEpisodes

    val visibleSelectedIds = remember(displayedEpisodes, selectedEpisodeIds) {
        val visibleIdSet = displayedEpisodes.mapTo(HashSet()) { it.id }
        selectedEpisodeIds.intersect(visibleIdSet)
    }
    val selectedCount = visibleSelectedIds.size
    val allVisibleSelected = displayedEpisodes.isNotEmpty() && selectedCount == displayedEpisodes.size
    val selectedDownloadedCount = remember(displayedEpisodes, visibleSelectedIds) {
        displayedEpisodes.count { it.id in visibleSelectedIds && it.isDownloaded }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (isSelectionMode) {
            // Sticky selection action bar with Select All / Unselect All and batch Archive/Restore
            Surface(
                color = extendedColors.panel,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPaddingDp.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onExitSelectionMode,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Exit selection mode",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$selectedCount of ${displayedEpisodes.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!showArchived && selectedDownloadedCount > 0) {
                                Text(
                                    text = "$selectedDownloadedCount downloaded ${if (selectedDownloadedCount == 1) "file" else "files"} will be deleted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extendedColors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Button(
                            onClick = onArchiveSelectedEpisodes,
                            enabled = selectedCount > 0,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = extendedColors.accent,
                                contentColor = WarmLightText
                            )
                        ) {
                            Icon(
                                imageVector = if (showArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    showArchived && selectedCount > 0 -> "Restore ($selectedCount)"
                                    showArchived -> "Restore"
                                    selectedCount > 0 -> "Archive ($selectedCount)"
                                    else -> "Archive"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = horizontalPaddingDp.dp,
                                end = horizontalPaddingDp.dp,
                                bottom = 8.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = onSelectAllEpisodes,
                            enabled = displayedEpisodes.isNotEmpty() && !allVisibleSelected,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(
                                1.dp,
                                if (displayedEpisodes.isNotEmpty() && !allVisibleSelected) {
                                    extendedColors.accent
                                } else {
                                    extendedColors.border
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SelectAll,
                                    contentDescription = null,
                                    tint = if (displayedEpisodes.isNotEmpty() && !allVisibleSelected) {
                                        extendedColors.accentDark
                                    } else {
                                        extendedColors.muted
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Select all",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (displayedEpisodes.isNotEmpty() && !allVisibleSelected) {
                                        extendedColors.accentDark
                                    } else {
                                        extendedColors.muted
                                    }
                                )
                            }
                        }

                        Surface(
                            onClick = onUnselectAllEpisodes,
                            enabled = selectedCount > 0,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(1.dp, extendedColors.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Deselect,
                                    contentDescription = null,
                                    tint = if (selectedCount > 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        extendedColors.muted
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Unselect all",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selectedCount > 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        extendedColors.muted
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
                }
            }
        } else {
            // Top navigation & podcast action row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPaddingDp.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(8.dp),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Podcasts",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Podcasts",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isOnline) {
                    Surface(
                        onClick = onRefreshPodcast,
                        enabled = !isRefreshing,
                        shape = RoundedCornerShape(8.dp),
                        color = extendedColors.panel,
                        border = BorderStroke(1.dp, extendedColors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 2.dp,
                                    color = extendedColors.accent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh RSS feed",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = "Refresh RSS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { showUnsubscribeConfirm = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Unsubscribe from podcast",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = horizontalPaddingDp.dp,
                end = horizontalPaddingDp.dp,
                bottom = if (playbackState.book != null) 16.dp else 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Show summary header card
            item(key = "podcast_header") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extendedColors.panel,
                    border = BorderStroke(1.dp, extendedColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(extendedColors.artworkBackground),
                                contentAlignment = Alignment.Center
                            ) {
                                val art = podcast.displayArtwork
                                if (art != null) {
                                    AsyncImage(
                                        model = art,
                                        contentDescription = podcast.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Podcasts,
                                        contentDescription = null,
                                        tint = extendedColors.accent,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = podcast.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = podcast.author,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extendedColors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val downloadedCount = episodes.count { it.isDownloaded }
                                    Text(
                                        text = "${episodes.size} episodes • $downloadedCount offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extendedColors.accentDark,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (feed?.hasCredentials == true) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = "Authenticated feed",
                                                tint = extendedColors.muted,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "Auth",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extendedColors.muted
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!feed?.description.isNullOrBlank()) {
                            Text(
                                text = feed.description.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Active vs Archived toggle pills + Select button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                false to "Active (${activeEpisodes.size})",
                                true to "Archived (${archivedEpisodes.size})"
                            ).forEach { (archivedTab, label) ->
                                val selected = showArchived == archivedTab
                                Surface(
                                    onClick = { onToggleShowArchived(archivedTab) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (selected) extendedColors.accent else MaterialTheme.colorScheme.background,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) extendedColors.accent else extendedColors.border
                                    )
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) WarmLightText else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            if (!isSelectionMode && displayedEpisodes.isNotEmpty()) {
                                Surface(
                                    onClick = { onEnterSelectionMode(null) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.background,
                                    border = BorderStroke(1.dp, extendedColors.border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Checklist,
                                            contentDescription = "Select episodes",
                                            tint = extendedColors.accentDark,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Select",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = extendedColors.accentDark
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (displayedEpisodes.isEmpty()) {
                item(key = "empty_episodes") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (showArchived) {
                                "No archived episodes yet."
                            } else {
                                "All episodes are archived. Switch to Archived or refresh the RSS feed."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = extendedColors.muted
                        )
                    }
                }
            } else {
                items(displayedEpisodes, key = { it.id }) { episode ->
                    val isPlayingThis = playbackState.book?.id == podcast.id &&
                        playbackState.currentTrackIndex == episode.trackIndex
                    val dlProgress = trackDownloads[episode.id]
                    val isSelected = episode.id in visibleSelectedIds
                    PodcastEpisodeRow(
                        episode = episode,
                        isCurrentlyPlaying = isPlayingThis,
                        downloadProgress = dlProgress,
                        isOnline = isOnline,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onPlay = { onPlayEpisode(episode.trackIndex) },
                        onDownload = { onDownloadEpisode(episode.id) },
                        onCancelDownload = { onCancelEpisodeDownload(episode.id) },
                        onDeleteDownload = { onDeleteEpisodeDownload(episode.id) },
                        onToggleArchived = { onToggleEpisodeArchived(episode.id, !episode.isArchived) },
                        onMarkFinished = { onMarkEpisodeFinished(episode.id) },
                        onToggleSelected = { onToggleEpisodeSelection(episode.id) },
                        onLongPress = { onEnterSelectionMode(episode.id) }
                    )
                }
            }
        }
    }

    if (showUnsubscribeConfirm) {
        AlertDialog(
            onDismissRequest = { showUnsubscribeConfirm = false },
            containerColor = extendedColors.panel,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Unsubscribe from Podcast?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove \"${podcast.title}\" and delete any downloaded episodes from this device?",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnsubscribeConfirm = false
                        onUnsubscribePodcast()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Unsubscribe", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnsubscribeConfirm = false }) {
                    Text("Cancel", color = extendedColors.muted)
                }
            }
        )
    }
}

@Composable
private fun PodcastEpisodeRow(
    episode: Track,
    isCurrentlyPlaying: Boolean,
    downloadProgress: DownloadProgress?,
    isOnline: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    onToggleArchived: () -> Unit,
    onMarkFinished: () -> Unit,
    onToggleSelected: () -> Unit,
    onLongPress: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val isDownloading = downloadProgress != null &&
        (downloadProgress.status == DownloadStatus.DOWNLOADING || downloadProgress.status == DownloadStatus.QUEUED)
    val canPlay = episode.isDownloaded || isOnline

    val metaParts = buildList {
        if (episode.isVideoMedia) add("Video")
        if (episode.publishedAt > 0L) add(formatEpisodeDate(episode.publishedAt))
        if (episode.durationMs > 0L) add(TimeFormatter.formatDurationMs(episode.durationMs))
        if (episode.isFinished) add("Finished")
        else if (episode.positionMs > 0L) add("In progress")
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelected()
                    } else if (canPlay) {
                        onPlay()
                    }
                },
                onLongClick = {
                    if (isSelectionMode) {
                        onToggleSelected()
                    } else {
                        onLongPress()
                    }
                }
            ),
        shape = RoundedCornerShape(10.dp),
        color = if (isSelectionMode && isSelected) {
            extendedColors.accentLight.copy(alpha = 0.28f)
        } else {
            extendedColors.panel
        },
        border = BorderStroke(
            width = if ((isSelectionMode && isSelected) || (!isSelectionMode && isCurrentlyPlaying)) 1.5.dp else 1.dp,
            color = if ((isSelectionMode && isSelected) || (!isSelectionMode && isCurrentlyPlaying)) {
                extendedColors.accent
            } else {
                extendedColors.border
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isSelectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelected() },
                        modifier = Modifier.size(36.dp),
                        colors = CheckboxDefaults.colors(
                            checkedColor = extendedColors.accent,
                            checkmarkColor = WarmLightText,
                            uncheckedColor = extendedColors.muted
                        )
                    )
                } else {
                    FilledIconButton(
                        onClick = onPlay,
                        enabled = canPlay,
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isCurrentlyPlaying) extendedColors.accent else extendedColors.accentLight,
                            contentColor = if (isCurrentlyPlaying) WarmLightText else extendedColors.accentDark
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play ${episode.title}",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isCurrentlyPlaying) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isCurrentlyPlaying) extendedColors.accentDark else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = extendedColors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isSelectionMode) {
                    if (episode.isDownloaded) {
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
                            contentDescription = "Downloaded",
                            tint = extendedColors.downloadedText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    // Download / Downloaded / Cancel button
                    when {
                        isDownloading -> {
                            IconButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.size(32.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = extendedColors.accent
                                )
                            }
                        }

                        episode.isDownloaded -> {
                            IconButton(
                                onClick = onDeleteDownload,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OfflinePin,
                                    contentDescription = "Delete episode download",
                                    tint = extendedColors.downloadedText,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        isOnline -> {
                            IconButton(
                                onClick = onDownload,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download episode",
                                    tint = extendedColors.muted,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    // Mark Finished (applies auto-archive + auto-delete)
                    if (!episode.isFinished) {
                        IconButton(
                            onClick = onMarkFinished,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircleOutline,
                                contentDescription = "Mark episode finished",
                                tint = extendedColors.muted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Finished",
                            tint = extendedColors.downloadedText,
                            modifier = Modifier
                                .padding(horizontal = 6.dp)
                                .size(17.dp)
                        )
                    }

                    // Archive / Unarchive
                    IconButton(
                        onClick = onToggleArchived,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (episode.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = if (episode.isArchived) "Unarchive episode" else "Archive episode",
                            tint = extendedColors.muted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            if (!episode.description.isNullOrBlank()) {
                Text(
                    text = episode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = extendedColors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { downloadProgress.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = extendedColors.accent,
                    trackColor = extendedColors.seekTrack
                )
            } else if (episode.positionMs > 0L && episode.durationMs > 0L && !episode.isFinished) {
                val frac = (episode.positionMs.toFloat() / episode.durationMs.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { frac },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = extendedColors.seekFill,
                    trackColor = extendedColors.seekTrack
                )
            }
        }
    }
}

@Composable
fun PodcastNowPlayingHeaderButton(
    items: List<PodcastNowPlayingItem>,
    isCurrentlyPlaying: Boolean,
    onOpen: () -> Unit,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val nextEpisode = items.firstOrNull()
    val countLabel = when (items.size) {
        0 -> "Empty"
        1 -> "1 episode"
        else -> "${items.size} episodes"
    }

    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = extendedColors.panel,
        shadowElevation = 2.dp,
        border = BorderStroke(
            width = if (isCurrentlyPlaying) 1.5.dp else 1.dp,
            color = if (isCurrentlyPlaying) extendedColors.accent else extendedColors.border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(extendedColors.accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "Now Playing",
                    tint = extendedColors.accent,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Now Playing",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (items.isNotEmpty()) {
                            extendedColors.accent
                        } else {
                            extendedColors.border.copy(alpha = 0.6f)
                        }
                    ) {
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (items.isNotEmpty()) WarmLightText else extendedColors.muted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = if (nextEpisode != null) {
                        "Up next: ${nextEpisode.episodeTitle}"
                    } else {
                        "Downloaded episodes queue here automatically"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extendedColors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (items.isNotEmpty()) {
                FilledIconButton(
                    onClick = onPlayNext,
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = extendedColors.accent,
                        contentColor = WarmLightText
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play Now Playing queue",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open Now Playing playlist",
                tint = extendedColors.muted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun PodcastNowPlayingView(
    items: List<PodcastNowPlayingItem>,
    playbackState: PlaybackState,
    isOnline: Boolean,
    horizontalPaddingDp: Int,
    onBack: () -> Unit,
    onPlayAtIndex: (Int) -> Unit,
    onReorder: (List<String>) -> Unit,
    onRemoveItem: (String) -> Unit,
    onResetOrderByDownloadTime: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val horizontalPadding = horizontalPaddingDp.dp
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var localItems by remember { mutableStateOf(items) }
    var draggedTrackId by remember { mutableStateOf<String?>(null) }
    var draggedOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(items, draggedTrackId) {
        if (draggedTrackId == null) {
            localItems = items
        }
    }

    val latestOnReorder by rememberUpdatedState(onReorder)

    Column(modifier = modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onBack,
                shape = RoundedCornerShape(8.dp),
                color = extendedColors.panel,
                border = BorderStroke(1.dp, extendedColors.border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Podcasts",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Podcasts",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Now Playing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (localItems.isEmpty()) {
                        "No episodes queued"
                    } else {
                        "${localItems.size} queued • Drag handle to reorder"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = extendedColors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (localItems.size > 1) {
                IconButton(
                    onClick = onResetOrderByDownloadTime,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = "Sort by download time (oldest first)",
                        tint = extendedColors.muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (localItems.isNotEmpty()) {
                Button(
                    onClick = { onPlayAtIndex(0) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extendedColors.accent,
                        contentColor = WarmLightText
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Play",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = extendedColors.border)

        if (localItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = extendedColors.muted,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Now Playing is empty",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "New podcast episodes are added here automatically when downloaded, with the oldest downloaded episode ready to play next.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.muted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 10.dp,
                    bottom = if (playbackState.book != null) 16.dp else 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(
                    items = localItems,
                    key = { _, item -> item.trackId }
                ) { index, item ->
                    val isDragging = draggedTrackId == item.trackId
                    val isCurrentlyPlaying = playbackState.book?.isPodcastNowPlayingQueue == true &&
                        playbackState.currentTrack?.id == item.trackId
                    val canPlay = item.isDownloaded || isOnline

                    val metaParts = buildList {
                    if (item.isVideoMedia) add("Video")
                    if (item.podcastTitle.isNotBlank()) add(item.podcastTitle)
                    if (item.durationMs > 0L) add(TimeFormatter.formatDurationMs(item.durationMs))
                    if (item.positionMs > 0L) add("In progress")
                }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationY = draggedOffsetY
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = 12f
                                }
                            }
                            .clickable(enabled = canPlay && draggedTrackId == null) {
                                val currentIdx = localItems.indexOfFirst { it.trackId == item.trackId }
                                if (currentIdx >= 0) {
                                    onPlayAtIndex(currentIdx)
                                }
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDragging) {
                            extendedColors.accentLight.copy(alpha = 0.35f)
                        } else {
                            extendedColors.panel
                        },
                        border = BorderStroke(
                            width = if (isDragging || isCurrentlyPlaying) 1.5.dp else 1.dp,
                            color = if (isDragging || isCurrentlyPlaying) {
                                extendedColors.accent
                            } else {
                                extendedColors.border
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Position indicator (#1 highlighted as Up Next)
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (index == 0) extendedColors.accent
                                        else extendedColors.border.copy(alpha = 0.55f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (index == 0) WarmLightText else extendedColors.muted
                                )
                            }

                            // Podcast artwork thumbnail
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(extendedColors.artworkBackground),
                                contentAlignment = Alignment.Center
                            ) {
                                val art = item.displayArtwork
                                if (art != null) {
                                    AsyncImage(
                                        model = art,
                                        contentDescription = item.podcastTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Podcasts,
                                        contentDescription = null,
                                        tint = extendedColors.accent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            // Episode & show metadata
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = item.episodeTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrentlyPlaying || index == 0) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isCurrentlyPlaying) extendedColors.accentDark else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        text = metaParts.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extendedColors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Archive & delete from queue
                            IconButton(
                                onClick = { onRemoveItem(item.trackId) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Archive and delete episode",
                                    tint = extendedColors.muted,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            // Drag handle
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .pointerInput(item.trackId) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggedTrackId = item.trackId
                                                draggedOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                val orderedIds = localItems.map { it.trackId }
                                                draggedTrackId = null
                                                draggedOffsetY = 0f
                                                latestOnReorder(orderedIds)
                                            },
                                            onDragCancel = {
                                                val orderedIds = localItems.map { it.trackId }
                                                draggedTrackId = null
                                                draggedOffsetY = 0f
                                                latestOnReorder(orderedIds)
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                draggedOffsetY += dragAmount.y

                                                val visible = listState.layoutInfo.visibleItemsInfo
                                                val currentInfo = visible.firstOrNull { it.key == item.trackId }
                                                    ?: return@detectDragGestures
                                                val currentIndex = localItems.indexOfFirst { it.trackId == item.trackId }
                                                if (currentIndex < 0) return@detectDragGestures

                                                val draggedCenter = currentInfo.offset + currentInfo.size / 2f + draggedOffsetY
                                                val targetInfo = when {
                                                    draggedOffsetY > 0f -> {
                                                        val nextItem = localItems.getOrNull(currentIndex + 1)
                                                        val nextVisible = nextItem?.let { ni ->
                                                            visible.firstOrNull { it.key == ni.trackId }
                                                        }
                                                        if (nextVisible != null && draggedCenter > nextVisible.offset + nextVisible.size / 2f) {
                                                            nextVisible
                                                        } else {
                                                            null
                                                        }
                                                    }
                                                    draggedOffsetY < 0f -> {
                                                        val prevItem = localItems.getOrNull(currentIndex - 1)
                                                        val prevVisible = prevItem?.let { pi ->
                                                            visible.firstOrNull { it.key == pi.trackId }
                                                        }
                                                        if (prevVisible != null && draggedCenter < prevVisible.offset + prevVisible.size / 2f) {
                                                            prevVisible
                                                        } else {
                                                            null
                                                        }
                                                    }
                                                    else -> null
                                                }

                                                if (targetInfo != null) {
                                                    val targetIndex = localItems.indexOfFirst { it.trackId == targetInfo.key }
                                                    if (targetIndex in localItems.indices && targetIndex != currentIndex) {
                                                        localItems = PodcastNowPlayingReorder.moveItem(
                                                            localItems,
                                                            currentIndex,
                                                            targetIndex
                                                        )
                                                        draggedOffsetY -= (targetInfo.offset - currentInfo.offset)
                                                    }
                                                }

                                                // Gentle auto-scroll near viewport top/bottom
                                                val viewportStart = listState.layoutInfo.viewportStartOffset
                                                val viewportEnd = listState.layoutInfo.viewportEndOffset
                                                val edgeThreshold = 90f
                                                val itemTop = currentInfo.offset + draggedOffsetY
                                                val itemBottom = itemTop + currentInfo.size
                                                if (itemBottom > viewportEnd - edgeThreshold) {
                                                    coroutineScope.launch { listState.scrollBy(18f) }
                                                } else if (itemTop < viewportStart + edgeThreshold) {
                                                    coroutineScope.launch { listState.scrollBy(-18f) }
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Drag to reorder",
                                    tint = if (isDragging) extendedColors.accent else extendedColors.muted,
                                    modifier = Modifier.size(22.dp)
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
private fun StyledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minHeightDp: Int = 44,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val extendedColors = LocalPlexBookColors.current
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) extendedColors.accent else extendedColors.border,
                shape = shape
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .then(if (!singleLine) Modifier.height(minHeightDp.dp) else Modifier),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = extendedColors.muted,
                    maxLines = if (singleLine) 1 else 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp
                ),
                cursorBrush = SolidColor(extendedColors.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Formats a UTC epoch millisecond timestamp as "Jan 15, 2025" in pure Kotlin.
 */
internal fun formatEpisodeDate(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val days = epochMs / 86_400_000L
    val z = days + 719468L
    val era = (if (z >= 0L) z else z - 146096L) / 146097L
    val doe = z - era * 146097L
    val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = (doy - (153L * mp + 2L) / 5L + 1L).toInt()
    val m = (mp + if (mp < 10L) 3L else -9L).toInt()
    val year = (y + if (m <= 2) 1L else 0L).toInt()
    val monthNames = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )
    val monthLabel = monthNames.getOrElse(m - 1) { "Jan" }
    return "$monthLabel $d, $year"
}
