package com.chrisclark.plexbook.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.PlexServer
import com.chrisclark.plexbook.domain.model.SourceFilter
import com.chrisclark.plexbook.ui.adaptive.AdaptiveLayoutInfo
import com.chrisclark.plexbook.ui.components.BookCard
import com.chrisclark.plexbook.ui.components.OfflineBanner
import com.chrisclark.plexbook.ui.theme.LocalPlexBookColors
import com.chrisclark.plexbook.ui.theme.WarmLightText

@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    playbackState: PlaybackState,
    layoutInfo: AdaptiveLayoutInfo,
    onSearchChange: (String) -> Unit,
    onSourceFilterChange: (SourceFilter) -> Unit,
    onRefresh: () -> Unit,
    onBookClick: (String) -> Unit,
    onMiniPlayerClick: () -> Unit,
    onMiniPlayerTogglePlayPause: () -> Unit,
    onConnectPlex: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickLocalFiles: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onSelectPlexServer: (PlexServer) -> Unit,
    onTogglePlexLibrary: (String) -> Unit,
    onConfirmPlexLibraries: () -> Unit,
    onDismissPlexAuth: () -> Unit,
    modifier: Modifier = Modifier,
    onContentFilterChange: (LibraryContentFilter) -> Unit = {},
    onReopenPlexAuthBrowser: () -> Unit = {}
) {
    val extendedColors = LocalPlexBookColors.current
    var showAddLocalDialog by remember { mutableStateOf(false) }
    val isWideToolbar = layoutInfo.widthDp >= 600
    val gridSpacing = if (isWideToolbar) 16.dp else 10.dp
    val horizontalPadding = if (isWideToolbar) 20.dp else 12.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // `.topbar` matching plexbook_capacitor
        Surface(
            color = extendedColors.panel,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "PlexBook",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = extendedColors.accentDark
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (uiState.isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .size(20.dp),
                                strokeWidth = 2.dp,
                                color = extendedColors.accent
                            )
                        } else if (uiState.preferences.isPlexConnected && uiState.isOnline) {
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh library",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        IconButton(
                            onClick = { showAddLocalDialog = true },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = "Add local audiobooks",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Preferences",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!uiState.preferences.isPlexConnected) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Button(
                                onClick = onConnectPlex,
                                enabled = uiState.isOnline,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = extendedColors.accent,
                                    contentColor = WarmLightText
                                )
                            ) {
                                Text(
                                    text = "Connect Plex",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
            }
        }

        // Sticky `.offline-banner` directly beneath `.topbar`
        OfflineBanner(visible = !uiState.isOnline)

        // Responsive `.library-toolbar`: side-by-side when width >= 600dp, stacked on compact phones
        val countLabel = when {
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.MUSIC -> "${uiState.books.size} albums"
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.ALL -> "${uiState.books.size} items"
            else -> "${uiState.books.size} books"
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isWideToolbar) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlexSearchField(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchChange,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.isOnline) {
                        SourceFilterSegmentedBar(
                            selected = uiState.sourceFilter,
                            onSelect = onSourceFilterChange
                        )
                    }
                    if (!uiState.showContentFilter) {
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = extendedColors.muted
                        )
                    }
                }
                if (uiState.showContentFilter) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ContentFilterSegmentedBar(
                            selected = uiState.contentFilter,
                            onSelect = onContentFilterChange
                        )
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = extendedColors.muted
                        )
                    }
                }
            } else {
                PlexSearchField(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth()
                )
                if (uiState.isOnline) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SourceFilterSegmentedBar(
                            selected = uiState.sourceFilter,
                            onSelect = onSourceFilterChange
                        )
                        if (!uiState.showContentFilter) {
                            Text(
                                text = countLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = extendedColors.muted
                            )
                        }
                    }
                }
                if (uiState.showContentFilter) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ContentFilterSegmentedBar(
                            selected = uiState.contentFilter,
                            onSelect = onContentFilterChange
                        )
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = extendedColors.muted
                        )
                    }
                }
            }
        }

        // `.library-grid` or Empty State
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (uiState.books.isEmpty()) {
                LibraryEmptyState(
                    isOnline = uiState.isOnline,
                    isPlexConnected = uiState.preferences.isPlexConnected,
                    hasSearchOrFilter = uiState.searchQuery.isNotBlank() ||
                        uiState.sourceFilter != SourceFilter.ALL ||
                        uiState.contentFilter != LibraryContentFilter.ALL,
                    onConnectPlex = onConnectPlex,
                    onAddLocal = { showAddLocalDialog = true },
                    onClearFilters = {
                        onSearchChange("")
                        onSourceFilterChange(SourceFilter.ALL)
                        onContentFilterChange(LibraryContentFilter.ALL)
                    }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(layoutInfo.libraryGridColumns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 2.dp,
                        bottom = if (playbackState.book != null) 14.dp else 24.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                    verticalArrangement = Arrangement.spacedBy(gridSpacing)
                ) {
                    items(uiState.books, key = { it.book.id }) { item ->
                        BookCard(
                            item = item,
                            downloadProgress = uiState.downloads[item.book.id],
                            isCurrentlyPlaying = playbackState.book?.id == item.book.id,
                            onClick = { onBookClick(item.book.id) }
                        )
                    }
                }
            }
        }

        // Persistent Mini-Player when a book is loaded
        if (playbackState.book != null) {
            MiniPlayerBar(
                playbackState = playbackState,
                onClick = onMiniPlayerClick,
                onTogglePlayPause = onMiniPlayerTogglePlayPause
            )
        }
    }

    // Add Local Audiobook Dialog
    if (showAddLocalDialog) {
        AlertDialog(
            onDismissRequest = { showAddLocalDialog = false },
            containerColor = extendedColors.panel,
            title = {
                Text(
                    text = "Add Local Audiobooks",
                    fontWeight = FontWeight.Bold,
                    color = extendedColors.accent
                )
            },
            text = {
                Text(
                    "Select individual audio files or an entire folder. Each folder is imported as a single audiobook and persists across restarts.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            showAddLocalDialog = false
                            onPickLocalFolder()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extendedColors.accent,
                            contentColor = WarmLightText
                        )
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Folder (1 Book)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showAddLocalDialog = false
                            onPickLocalFiles()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, extendedColors.border)
                    ) {
                        Icon(
                            Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Audio Files", color = MaterialTheme.colorScheme.onSurface)
                    }
                    TextButton(
                        onClick = { showAddLocalDialog = false },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Cancel", color = extendedColors.muted)
                    }
                }
            }
        )
    }

    // Plex PIN Auth Progress Dialog
    if (uiState.plexAuth.isAuthenticating) {
        AlertDialog(
            onDismissRequest = onDismissPlexAuth,
            containerColor = extendedColors.panel,
            title = {
                Text(
                    text = "Connecting to Plex",
                    fontWeight = FontWeight.Bold,
                    color = extendedColors.accent
                )
            },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        color = extendedColors.accent,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = uiState.plexAuth.statusMessage.ifBlank { "Please wait..." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            dismissButton = if (uiState.plexAuth.authUrl != null) {
                {
                    TextButton(onClick = onReopenPlexAuthBrowser) {
                        Text("Open Browser", color = extendedColors.accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                null
            },
            confirmButton = {
                TextButton(onClick = onDismissPlexAuth) {
                    Text("Cancel", color = extendedColors.muted)
                }
            }
        )
    }

    // Plex Server & Library Picker Modal (`.plex-library-item`)
    if (uiState.plexAuth.showLibraryPicker) {
        PlexLibraryPickerDialog(
            authState = uiState.plexAuth,
            onSelectServer = onSelectPlexServer,
            onToggleLibrary = onTogglePlexLibrary,
            onConfirm = onConfirmPlexLibraries,
            onDismiss = onDismissPlexAuth
        )
    }
}

@Composable
private fun PlexSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(extendedColors.panel)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) extendedColors.accent else extendedColors.border,
                shape = shape
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = if (isFocused) extendedColors.accent else extendedColors.muted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search audiobooks or authors...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extendedColors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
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
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "Clear search",
                    tint = extendedColors.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SourceFilterSegmentedBar(
    selected: SourceFilter,
    onSelect: (SourceFilter) -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val options = listOf(
        SourceFilter.ALL to "All Sources",
        SourceFilter.PLEX to "Plex",
        SourceFilter.LOCAL to "Local"
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val isSelected = option.first == selected
            Surface(
                onClick = { onSelect(option.first) },
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) extendedColors.accentLight else extendedColors.panel,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) extendedColors.accent else extendedColors.border
                )
            ) {
                Text(
                    text = option.second,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isSelected) extendedColors.accentDark else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun ContentFilterSegmentedBar(
    selected: LibraryContentFilter,
    onSelect: (LibraryContentFilter) -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val options = listOf(
        LibraryContentFilter.ALL to "All",
        LibraryContentFilter.AUDIOBOOKS to "Audiobooks",
        LibraryContentFilter.MUSIC to "Music"
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val filter = option.first
            val label = option.second
            val isSelected = filter == selected
            Surface(
                onClick = { onSelect(filter) },
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) extendedColors.accentLight else extendedColors.panel,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) extendedColors.accent else extendedColors.border
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (filter == LibraryContentFilter.AUDIOBOOKS) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = if (isSelected) extendedColors.accentDark else extendedColors.muted,
                            modifier = Modifier.size(14.dp)
                        )
                    } else if (filter == LibraryContentFilter.MUSIC) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = if (isSelected) extendedColors.accentDark else extendedColors.muted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) extendedColors.accentDark else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    isOnline: Boolean,
    isPlexConnected: Boolean,
    hasSearchOrFilter: Boolean,
    onConnectPlex: () -> Unit,
    onAddLocal: () -> Unit,
    onClearFilters: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Headphones,
            contentDescription = null,
            tint = extendedColors.accent.copy(alpha = 0.75f),
            modifier = Modifier.size(60.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = when {
                hasSearchOrFilter -> "No matching audiobooks"
                !isOnline -> "No locally stored audiobooks"
                else -> "Your audiobook library is empty"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                hasSearchOrFilter -> "Try clearing your search or switching source filters."
                !isOnline -> "Download Plex audiobooks while online or import local audio files to listen offline."
                else -> "Connect your Plex Media Server or import local audio files and folders."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = extendedColors.muted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        if (hasSearchOrFilter) {
            OutlinedButton(
                onClick = onClearFilters,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, extendedColors.border)
            ) {
                Text("Clear Filters", color = MaterialTheme.colorScheme.onSurface)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isOnline && !isPlexConnected) {
                    Button(
                        onClick = onConnectPlex,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extendedColors.accent,
                            contentColor = WarmLightText
                        )
                    ) {
                        Text("Connect Plex", fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onAddLocal,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Local", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    playbackState: PlaybackState,
    onClick: () -> Unit,
    onTogglePlayPause: () -> Unit
) {
    val book = playbackState.book ?: return
    val extendedColors = LocalPlexBookColors.current
    val totalMs = playbackState.totalBookDurationMs.coerceAtLeast(1L)
    val progress = (playbackState.totalBookPositionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

    Surface(
        color = extendedColors.panel,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = extendedColors.accent,
                trackColor = extendedColors.seekTrack
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(extendedColors.artworkBackground),
                    contentAlignment = Alignment.Center
                ) {
                    val art = book.displayArtwork
                    if (art != null) {
                        AsyncImage(
                            model = art,
                            contentDescription = book.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = extendedColors.muted
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = playbackState.currentChapter?.title ?: book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = extendedColors.accent,
                        contentColor = WarmLightText
                    )
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlexLibraryPickerDialog(
    authState: PlexAuthDialogState,
    onSelectServer: (PlexServer) -> Unit,
    onToggleLibrary: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp),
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
                        text = "Select Plex Libraries",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 19.sp,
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
                            contentDescription = "Close library picker",
                            tint = extendedColors.muted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(thickness = 1.dp, color = extendedColors.border)
                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (authState.availableServers.size > 1) {
                        Text(
                            text = "SERVER",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = extendedColors.accent
                        )
                        authState.availableServers.forEach { server ->
                            val isSelected = authState.selectedServer?.clientIdentifier == server.clientIdentifier
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) extendedColors.accentLight else MaterialTheme.colorScheme.background
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) extendedColors.accent else extendedColors.border,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onSelectServer(server) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelectServer(server) },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = extendedColors.accent
                                    )
                                )
                                Text(
                                    text = server.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    Text(
                        text = "AUDIOBOOK LIBRARIES",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = extendedColors.accent
                    )
                    Text(
                        text = "Choose one or more libraries to load:",
                        style = MaterialTheme.typography.bodySmall,
                        color = extendedColors.muted
                    )

                    authState.availableLibraries.forEach { lib ->
                        val checked = lib.key in authState.selectedLibraryKeys
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (checked) extendedColors.accentLight else MaterialTheme.colorScheme.background
                                )
                                .border(
                                    1.dp,
                                    if (checked) extendedColors.accent else extendedColors.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onToggleLibrary(lib.key) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleLibrary(lib.key) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = extendedColors.accent,
                                    checkmarkColor = WarmLightText
                                )
                            )
                            Text(
                                text = lib.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = extendedColors.muted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onConfirm,
                        enabled = authState.selectedLibraryKeys.isNotEmpty(),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extendedColors.accent,
                            contentColor = WarmLightText
                        )
                    ) {
                        Text("Load Selected", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
