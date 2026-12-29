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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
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
import com.chrisclark.plexbook.domain.model.ArtistGroup
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.DownloadStatus
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.LocalImportType
import com.chrisclark.plexbook.domain.model.MusicViewMode
import com.chrisclark.plexbook.domain.model.PlaybackState
import com.chrisclark.plexbook.domain.model.PlexServer
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.SourceFilter
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.model.resolveMusicTrackDisplayInfo
import com.chrisclark.plexbook.domain.util.ChapterTimeCalculator
import com.chrisclark.plexbook.ui.adaptive.AdaptiveLayoutInfo
import com.chrisclark.plexbook.ui.components.BookCard
import com.chrisclark.plexbook.ui.components.HomeCollectionCard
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
    onPickLocalFiles: (LocalImportType) -> Unit,
    onPickLocalFolder: (LocalImportType) -> Unit,
    onSelectPlexServer: (PlexServer) -> Unit,
    onTogglePlexLibrary: (String) -> Unit,
    onConfirmPlexLibraries: () -> Unit,
    onDismissPlexAuth: () -> Unit,
    modifier: Modifier = Modifier,
    onContentFilterChange: (LibraryContentFilter) -> Unit = {},
    onMusicViewModeChange: (MusicViewMode) -> Unit = {},
    onSelectArtist: (String?) -> Unit = {},
    onReopenPlexAuthBrowser: () -> Unit = {},
    onDownloadBook: (bookId: String, title: String) -> Unit = { _, _ -> },
    onCancelDownload: (bookId: String) -> Unit = {},
    onDeleteDownload: (bookId: String) -> Unit = {},
    onDownloadArtist: (ArtistGroup) -> Unit = {},
    onCancelArtistDownloads: (ArtistGroup) -> Unit = {},
    onDeleteArtistDownloads: (ArtistGroup) -> Unit = {},
    onMiniPlayerNextTrack: () -> Unit = {},
    onSelectPodcast: (String?) -> Unit = {},
    onToggleShowArchivedEpisodes: (Boolean) -> Unit = {},
    onPlayPodcastEpisode: (bookId: String, trackIndex: Int) -> Unit = { _, _ -> },
    onAddPodcastByUrl: (url: String, username: String?, password: String?, onSuccess: () -> Unit) -> Unit = { _, _, _, _ -> },
    onPickOpmlFile: () -> Unit = {},
    onImportPodcastText: (content: String, username: String?, password: String?, onComplete: () -> Unit) -> Unit = { _, _, _, _ -> },
    onClearPodcastActionState: () -> Unit = {},
    onRefreshPodcast: (String) -> Unit = {},
    onUnsubscribePodcast: (String) -> Unit = {},
    onDownloadPodcastEpisode: (bookId: String, trackId: String) -> Unit = { _, _ -> },
    onCancelPodcastEpisodeDownload: (trackId: String) -> Unit = {},
    onDeletePodcastEpisodeDownload: (bookId: String, trackId: String) -> Unit = { _, _ -> },
    onTogglePodcastEpisodeArchived: (bookId: String, trackId: String, archived: Boolean) -> Unit = { _, _, _ -> },
    onMarkPodcastEpisodeFinished: (bookId: String, trackId: String) -> Unit = { _, _ -> },
    onEnterPodcastSelectionMode: (initialTrackId: String?) -> Unit = {},
    onExitPodcastSelectionMode: () -> Unit = {},
    onTogglePodcastEpisodeSelection: (trackId: String) -> Unit = {},
    onSelectAllPodcastEpisodes: () -> Unit = {},
    onUnselectAllPodcastEpisodes: () -> Unit = {},
    onArchiveSelectedPodcastEpisodes: () -> Unit = {},
    onOpenPodcastNowPlaying: () -> Unit = {},
    onClosePodcastNowPlaying: () -> Unit = {},
    onPlayPodcastNowPlaying: (startIndex: Int) -> Unit = {},
    onReorderPodcastNowPlaying: (List<String>) -> Unit = {},
    onRemovePodcastNowPlayingItem: (String) -> Unit = {},
    onResetPodcastNowPlayingOrder: () -> Unit = {}
) {
    val extendedColors = LocalPlexBookColors.current
    var showAddLocalDialog by remember { mutableStateOf(false) }
    var showAddPodcastDialog by remember { mutableStateOf(false) }
    var showImportPodcastDialog by remember { mutableStateOf(false) }
    var bookPendingDelete by remember { mutableStateOf<Book?>(null) }
    var artistPendingDelete by remember { mutableStateOf<ArtistGroup?>(null) }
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
                        } else if ((uiState.preferences.isPlexConnected || uiState.contentFilter == LibraryContentFilter.PODCASTS) && uiState.isOnline) {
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
                                contentDescription = "Add local folder or files",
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

        val selectedPodcast = uiState.selectedPodcast
        if (uiState.showPodcastNowPlaying) {
            PodcastNowPlayingView(
                items = uiState.podcastNowPlaying,
                playbackState = playbackState,
                isOnline = uiState.isOnline,
                horizontalPaddingDp = if (isWideToolbar) 20 else 12,
                onBack = onClosePodcastNowPlaying,
                onPlayAtIndex = onPlayPodcastNowPlaying,
                onReorder = onReorderPodcastNowPlaying,
                onRemoveItem = onRemovePodcastNowPlayingItem,
                onResetOrderByDownloadTime = onResetPodcastNowPlayingOrder,
                modifier = Modifier.weight(1f)
            )
        } else if (selectedPodcast != null) {
            PodcastShowDetailView(
                podcast = selectedPodcast,
                feed = uiState.selectedPodcastFeed,
                episodes = uiState.selectedPodcastEpisodes,
                showArchived = uiState.showArchivedPodcastEpisodes,
                isOnline = uiState.isOnline,
                isRefreshing = uiState.isRefreshing,
                playbackState = playbackState,
                trackDownloads = uiState.trackDownloads,
                horizontalPaddingDp = if (isWideToolbar) 20 else 12,
                onBack = { onSelectPodcast(null) },
                onRefreshPodcast = { onRefreshPodcast(selectedPodcast.id) },
                onUnsubscribePodcast = { onUnsubscribePodcast(selectedPodcast.id) },
                onToggleShowArchived = onToggleShowArchivedEpisodes,
                onPlayEpisode = { trackIndex -> onPlayPodcastEpisode(selectedPodcast.id, trackIndex) },
                onDownloadEpisode = { trackId -> onDownloadPodcastEpisode(selectedPodcast.id, trackId) },
                onCancelEpisodeDownload = onCancelPodcastEpisodeDownload,
                onDeleteEpisodeDownload = { trackId -> onDeletePodcastEpisodeDownload(selectedPodcast.id, trackId) },
                onToggleEpisodeArchived = { trackId, archived ->
                    onTogglePodcastEpisodeArchived(selectedPodcast.id, trackId, archived)
                },
                onMarkEpisodeFinished = { trackId ->
                    onMarkPodcastEpisodeFinished(selectedPodcast.id, trackId)
                },
                isSelectionMode = uiState.isPodcastSelectionMode,
                selectedEpisodeIds = uiState.selectedPodcastEpisodeIds,
                onEnterSelectionMode = onEnterPodcastSelectionMode,
                onExitSelectionMode = onExitPodcastSelectionMode,
                onToggleEpisodeSelection = onTogglePodcastEpisodeSelection,
                onSelectAllEpisodes = onSelectAllPodcastEpisodes,
                onUnselectAllEpisodes = onUnselectAllPodcastEpisodes,
                onArchiveSelectedEpisodes = onArchiveSelectedPodcastEpisodes,
                modifier = Modifier.weight(1f)
            )
        } else {
        // Responsive `.library-toolbar`: side-by-side when width >= 600dp, stacked on compact phones
        val isPodcastsTab = uiState.contentFilter == LibraryContentFilter.PODCASTS
        val isArtistsTopLevel = uiState.showContentFilter &&
            uiState.contentFilter == LibraryContentFilter.MUSIC &&
            uiState.musicViewMode == MusicViewMode.ARTISTS &&
            uiState.selectedArtistName == null
        val isArtistDetail = uiState.showContentFilter &&
            uiState.contentFilter == LibraryContentFilter.MUSIC &&
            uiState.musicViewMode == MusicViewMode.ARTISTS &&
            uiState.selectedArtistName != null

        val isHomeTab = uiState.contentFilter == LibraryContentFilter.ALL && uiState.searchQuery.isBlank()
        val homePodcastTile = if (isHomeTab) uiState.podcastHomeTile else null
        val homeMusicTile = if (isHomeTab) {
            val baseMusicTile = uiState.musicHomeTile
            val liveMusicBook = playbackState.book?.takeIf { it.isMusicOrPlaylist }
            if (baseMusicTile != null && liveMusicBook != null && playbackState.tracks.isNotEmpty()) {
                val upcoming = playbackState.tracks.drop(playbackState.currentTrackIndex.coerceAtLeast(0))
                val liveThumbs = buildMusicHomeThumbnails(
                    activeMusicBook = liveMusicBook,
                    upcomingTracks = upcoming,
                    musicItems = uiState.availableMusicItems
                )
                val liveTrackTitle = playbackState.currentTrack?.title?.takeIf { it.isNotBlank() }
                baseMusicTile.copy(
                    thumbnails = liveThumbs,
                    subtitle = liveTrackTitle?.let { "Now: $it" } ?: baseMusicTile.subtitle,
                    footerLabel = "NOW PLAYING",
                    quickPlayBookId = liveMusicBook.id
                )
            } else {
                baseMusicTile
            }
        } else {
            null
        }
        val homeCollectionCount = (if (homePodcastTile != null) 1 else 0) + (if (homeMusicTile != null) 1 else 0)

        val countLabel = when {
            isPodcastsTab ->
                "${uiState.books.size} ${if (uiState.books.size == 1) "podcast" else "podcasts"}"
            isArtistsTopLevel ->
                "${uiState.artists.size} ${if (uiState.artists.size == 1) "artist" else "artists"}"
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.MUSIC && uiState.musicViewMode == MusicViewMode.PLAYLISTS ->
                "${uiState.books.size} ${if (uiState.books.size == 1) "playlist" else "playlists"}"
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.MUSIC ->
                "${uiState.books.size} ${if (uiState.books.size == 1) "album" else "albums"}"
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.ALL -> {
                val totalHomeItems = uiState.books.size + homeCollectionCount
                "$totalHomeItems ${if (totalHomeItems == 1) "item" else "items"}"
            }
            else ->
                "${uiState.books.size} ${if (uiState.books.size == 1) "book" else "books"}"
        }
        val searchPlaceholder = when {
            isPodcastsTab -> "Search podcasts or creators..."
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.MUSIC ->
                "Search music, artists, or playlists..."
            uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.ALL ->
                "Search books, music, or podcasts..."
            else -> "Search audiobooks or authors..."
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
                        placeholder = searchPlaceholder,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.isOnline && !isPodcastsTab) {
                        SourceFilterSegmentedBar(
                            selected = uiState.sourceFilter,
                            onSelect = onSourceFilterChange
                        )
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = extendedColors.muted,
                        maxLines = 1
                    )
                }
                if (uiState.showContentFilter) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ContentFilterSegmentedBar(
                            selected = uiState.contentFilter,
                            hasMusicLibrary = uiState.hasMusicLibrary,
                            onSelect = onContentFilterChange,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (uiState.contentFilter == LibraryContentFilter.MUSIC) {
                            Spacer(modifier = Modifier.width(10.dp))
                            MusicViewSubTabs(
                                selected = uiState.musicViewMode,
                                onSelect = onMusicViewModeChange
                            )
                        }
                        if (isPodcastsTab) {
                            Spacer(modifier = Modifier.width(10.dp))
                            PodcastToolbarActions(
                                isOnline = uiState.isOnline,
                                onAddByUrl = {
                                    onClearPodcastActionState()
                                    showAddPodcastDialog = true
                                },
                                onImport = {
                                    onClearPodcastActionState()
                                    showImportPodcastDialog = true
                                }
                            )
                        }
                    }
                }
            } else {
                PlexSearchField(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = searchPlaceholder,
                    modifier = Modifier.fillMaxWidth()
                )
                if (uiState.showContentFilter) {
                    // Full-width row so All / Books / Music / Podcasts are never clipped by countLabel
                    ContentFilterSegmentedBar(
                        selected = uiState.contentFilter,
                        hasMusicLibrary = uiState.hasMusicLibrary,
                        onSelect = onContentFilterChange,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isPodcastsTab) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PodcastToolbarActions(
                            isOnline = uiState.isOnline,
                            onAddByUrl = {
                                onClearPodcastActionState()
                                showAddPodcastDialog = true
                            },
                            onImport = {
                                onClearPodcastActionState()
                                showImportPodcastDialog = true
                            }
                        )
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = extendedColors.muted,
                            maxLines = 1
                        )
                    }
                } else {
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
                            Text(
                                text = countLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = extendedColors.muted,
                                maxLines = 1
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = countLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = extendedColors.muted,
                                maxLines = 1
                            )
                        }
                    }
                    if (uiState.showContentFilter && uiState.contentFilter == LibraryContentFilter.MUSIC) {
                        MusicViewSubTabs(
                            selected = uiState.musicViewMode,
                            onSelect = onMusicViewModeChange
                        )
                    }
                }
            }

            if (isArtistDetail) {
                val selectedArtistGroup = uiState.artists.firstOrNull {
                    it.name.equals(uiState.selectedArtistName, ignoreCase = true)
                }
                val plexAlbums = selectedArtistGroup?.albums
                    ?.map { it.book }
                    ?.filter { it.source == BookSource.PLEX && !it.isVirtualPlaylistAlbum }
                    .orEmpty()
                val isArtistDownloading = plexAlbums.any { album ->
                    val st = uiState.downloads[album.id]?.status
                    st == DownloadStatus.DOWNLOADING || st == DownloadStatus.QUEUED
                }
                val allArtistDownloaded = plexAlbums.isNotEmpty() && plexAlbums.all { it.isDownloaded }
                val anyArtistDownloaded = plexAlbums.any { it.isDownloaded }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = { onSelectArtist(null) },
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
                                contentDescription = "Back to Artists",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Artists",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Text(
                        text = uiState.selectedArtistName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (selectedArtistGroup != null && plexAlbums.isNotEmpty()) {
                        when {
                            isArtistDownloading -> {
                                Surface(
                                    onClick = { onCancelArtistDownloads(selectedArtistGroup) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = extendedColors.panel,
                                    border = BorderStroke(1.dp, extendedColors.accent)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(13.dp),
                                            strokeWidth = 2.dp,
                                            color = extendedColors.accent
                                        )
                                        Text(
                                            text = "Cancel",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = extendedColors.accentDark
                                        )
                                    }
                                }
                            }

                            allArtistDownloaded -> {
                                Surface(
                                    onClick = { artistPendingDelete = selectedArtistGroup },
                                    shape = RoundedCornerShape(20.dp),
                                    color = extendedColors.downloadedBadgeBg,
                                    border = BorderStroke(1.dp, extendedColors.downloadedBadgeBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.OfflinePin,
                                            contentDescription = "Manage artist downloads",
                                            tint = extendedColors.downloadedText,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Downloaded",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = extendedColors.downloadedText
                                        )
                                    }
                                }
                            }

                            uiState.isOnline -> {
                                Surface(
                                    onClick = { onDownloadArtist(selectedArtistGroup) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = extendedColors.accent
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download all albums by ${selectedArtistGroup.name}",
                                            tint = WarmLightText,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Download All",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = WarmLightText
                                        )
                                    }
                                }
                            }

                            anyArtistDownloaded -> {
                                Surface(
                                    onClick = { artistPendingDelete = selectedArtistGroup },
                                    shape = RoundedCornerShape(20.dp),
                                    color = extendedColors.downloadedBadgeBg,
                                    border = BorderStroke(1.dp, extendedColors.downloadedBadgeBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.OfflinePin,
                                            contentDescription = "Manage artist downloads",
                                            tint = extendedColors.downloadedText,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Downloaded",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = extendedColors.downloadedText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // `.library-grid` or Empty State
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isEmpty = if (isArtistsTopLevel) {
                uiState.artists.isEmpty()
            } else {
                uiState.books.isEmpty() && homePodcastTile == null && homeMusicTile == null
            }
            if (isEmpty) {
                LibraryEmptyState(
                    isOnline = uiState.isOnline,
                    isPlexConnected = uiState.preferences.isPlexConnected,
                    hasSearchOrFilter = uiState.searchQuery.isNotBlank() ||
                        uiState.sourceFilter != SourceFilter.ALL ||
                        uiState.contentFilter != LibraryContentFilter.ALL,
                    contentFilter = uiState.contentFilter,
                    musicViewMode = uiState.musicViewMode,
                    onConnectPlex = onConnectPlex,
                    onAddLocal = { showAddLocalDialog = true },
                    onAddPodcastByUrl = {
                        onClearPodcastActionState()
                        showAddPodcastDialog = true
                    },
                    onImportPodcasts = {
                        onClearPodcastActionState()
                        showImportPodcastDialog = true
                    },
                    onClearFilters = {
                        onSearchChange("")
                        onSourceFilterChange(SourceFilter.ALL)
                        onContentFilterChange(LibraryContentFilter.ALL)
                    }
                )
            } else if (isArtistsTopLevel) {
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
                    items(uiState.artists, key = { "artist-${it.name.lowercase()}" }) { artist ->
                        ArtistCard(
                            artist = artist,
                            downloads = uiState.downloads,
                            isOnline = uiState.isOnline,
                            onClick = { onSelectArtist(artist.name) },
                            onDownloadClick = { onDownloadArtist(artist) },
                            onCancelDownloadClick = { onCancelArtistDownloads(artist) },
                            onDeleteDownloadClick = { artistPendingDelete = artist }
                        )
                    }
                }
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
                    if (isPodcastsTab) {
                        item(
                            key = "podcast_now_playing_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            PodcastNowPlayingHeaderButton(
                                items = uiState.podcastNowPlaying,
                                isCurrentlyPlaying = playbackState.book?.isPodcastNowPlayingQueue == true,
                                onOpen = onOpenPodcastNowPlaying,
                                onPlayNext = { onPlayPodcastNowPlaying(0) }
                            )
                        }
                    }
                    if (homePodcastTile != null) {
                        item(key = "home_podcasts_collage") {
                            HomeCollectionCard(
                                tile = homePodcastTile,
                                fallbackIcon = Icons.Rounded.Podcasts,
                                isCurrentlyPlaying = playbackState.book?.isPodcastItem == true,
                                onClick = { onContentFilterChange(LibraryContentFilter.PODCASTS) },
                                onQuickPlay = if (uiState.podcastNowPlaying.isNotEmpty()) {
                                    { onPlayPodcastNowPlaying(0) }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                    if (homeMusicTile != null) {
                        item(key = "home_music_collage") {
                            HomeCollectionCard(
                                tile = homeMusicTile,
                                fallbackIcon = Icons.Rounded.LibraryMusic,
                                isCurrentlyPlaying = playbackState.book?.isMusicOrPlaylist == true,
                                onClick = { onContentFilterChange(LibraryContentFilter.MUSIC) },
                                onQuickPlay = homeMusicTile.quickPlayBookId?.let { musicId ->
                                    { onBookClick(musicId) }
                                }
                            )
                        }
                    }
                    items(uiState.books, key = { it.book.id }) { item ->
                        BookCard(
                            item = item,
                            downloadProgress = uiState.downloads[item.book.id],
                            isCurrentlyPlaying = playbackState.book?.id == item.book.id,
                            onClick = {
                                if (item.book.isPodcastItem) {
                                    onSelectPodcast(item.book.id)
                                } else {
                                    onBookClick(item.book.id)
                                }
                            },
                            isOnline = uiState.isOnline,
                            onDownloadClick = { onDownloadBook(item.book.id, item.book.title) },
                            onCancelDownloadClick = { onCancelDownload(item.book.id) },
                            onDeleteDownloadClick = { bookPendingDelete = item.book },
                            podcastTileMeta = if (item.book.isPodcastItem) {
                                uiState.podcastTileMeta[item.book.id]
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
        }

        // Persistent Mini-Player when a book or music item is loaded
        if (playbackState.book != null) {
            MiniPlayerBar(
                playbackState = playbackState,
                onClick = onMiniPlayerClick,
                onTogglePlayPause = onMiniPlayerTogglePlayPause,
                onNextTrack = onMiniPlayerNextTrack
            )
        }
    }

    // Add Local Media (Audiobook or Music Album) Dialog
    if (showAddLocalDialog) {
        var selectedImportType by remember(uiState.contentFilter) {
            mutableStateOf(
                if (uiState.contentFilter == LibraryContentFilter.MUSIC) {
                    LocalImportType.MUSIC
                } else {
                    LocalImportType.AUDIOBOOK
                }
            )
        }
        AlertDialog(
            onDismissRequest = { showAddLocalDialog = false },
            containerColor = extendedColors.panel,
            title = {
                Text(
                    text = "Add Local Folder or Files",
                    fontWeight = FontWeight.Bold,
                    color = extendedColors.accent
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (selectedImportType == LocalImportType.MUSIC) {
                            "Select a folder on your device to import as a music album, or pick individual audio files. Albums and artists will appear under Music."
                        } else {
                            "Select a folder on your device to import as a single audiobook, or pick individual audio files. Imports persist across restarts."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Import as",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isBookSelected = selectedImportType == LocalImportType.AUDIOBOOK
                            val isMusicSelected = selectedImportType == LocalImportType.MUSIC
                            Surface(
                                onClick = { selectedImportType = LocalImportType.AUDIOBOOK },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isBookSelected) extendedColors.accent else extendedColors.panel,
                                border = BorderStroke(
                                    1.dp,
                                    if (isBookSelected) extendedColors.accent else extendedColors.border
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Audiobook",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isBookSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isBookSelected) WarmLightText else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Surface(
                                onClick = { selectedImportType = LocalImportType.MUSIC },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isMusicSelected) extendedColors.accent else extendedColors.panel,
                                border = BorderStroke(
                                    1.dp,
                                    if (isMusicSelected) extendedColors.accent else extendedColors.border
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Music Album",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isMusicSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isMusicSelected) WarmLightText else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val chosenType = selectedImportType
                            showAddLocalDialog = false
                            onPickLocalFolder(chosenType)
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
                        Text(
                            text = if (selectedImportType == LocalImportType.MUSIC) {
                                "Select Folder (1 Album)"
                            } else {
                                "Select Folder (1 Audiobook)"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val chosenType = selectedImportType
                            showAddLocalDialog = false
                            onPickLocalFiles(chosenType)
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

    // Confirm removing downloaded files for an item
    val pendingBook = bookPendingDelete
    if (pendingBook != null) {
        AlertDialog(
            onDismissRequest = { bookPendingDelete = null },
            containerColor = extendedColors.panel,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Downloaded Files?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove the downloaded audio files for \"${pendingBook.title}\" from this device? You can stream or re-download it from Plex while online.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        bookPendingDelete = null
                        onDeleteDownload(pendingBook.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { bookPendingDelete = null }) {
                    Text("Cancel", color = extendedColors.muted)
                }
            }
        )
    }

    // Confirm removing downloaded files for an artist
    val pendingArtist = artistPendingDelete
    if (pendingArtist != null) {
        AlertDialog(
            onDismissRequest = { artistPendingDelete = null },
            containerColor = extendedColors.panel,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Artist Downloads?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove all downloaded albums by \"${pendingArtist.name}\" from this device? You can stream or re-download them from Plex while online.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        artistPendingDelete = null
                        onDeleteArtistDownloads(pendingArtist)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete All", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { artistPendingDelete = null }) {
                    Text("Cancel", color = extendedColors.muted)
                }
            }
        )
    }

    if (showAddPodcastDialog) {
        PodcastAddByUrlDialog(
            actionState = uiState.podcastActionState,
            onSubmit = { url, user, pass ->
                onAddPodcastByUrl(url, user, pass) {
                    showAddPodcastDialog = false
                }
            },
            onDismiss = {
                onClearPodcastActionState()
                showAddPodcastDialog = false
            }
        )
    }

    if (showImportPodcastDialog) {
        PodcastImportDialog(
            actionState = uiState.podcastActionState,
            onPickOpmlFile = onPickOpmlFile,
            onImportText = { content, user, pass ->
                onImportPodcastText(content, user, pass) {
                    showImportPodcastDialog = false
                }
            },
            onDismiss = {
                onClearPodcastActionState()
                showImportPodcastDialog = false
            }
        )
    }
}

@Composable
private fun PlexSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search audiobooks or authors...",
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
                    text = placeholder,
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
    hasMusicLibrary: Boolean,
    onSelect: (LibraryContentFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current

    val options = buildList {
        add(Triple(LibraryContentFilter.ALL, "All", null))
        add(Triple(LibraryContentFilter.AUDIOBOOKS, "Books", Icons.Rounded.Headphones))
        if (hasMusicLibrary) {
            add(Triple(LibraryContentFilter.MUSIC, "Music", Icons.Rounded.LibraryMusic))
        }
        add(Triple(LibraryContentFilter.PODCASTS, "Podcasts", Icons.Rounded.Podcasts))
    }

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (filter, label, icon) ->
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
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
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
private fun PodcastToolbarActions(
    isOnline: Boolean,
    onAddByUrl: () -> Unit,
    onImport: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onAddByUrl,
            enabled = isOnline,
            shape = RoundedCornerShape(20.dp),
            color = extendedColors.accent
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RssFeed,
                    contentDescription = null,
                    tint = WarmLightText,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Add RSS URL",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = WarmLightText
                )
            }
        }
        Surface(
            onClick = onImport,
            enabled = isOnline,
            shape = RoundedCornerShape(20.dp),
            color = extendedColors.panel,
            border = BorderStroke(1.dp, extendedColors.border)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FileUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Import",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun MusicViewSubTabs(
    selected: MusicViewMode,
    onSelect: (MusicViewMode) -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val musicModeOptions = listOf(
        Triple(MusicViewMode.ARTISTS, "Artists", Icons.Rounded.Person),
        Triple(MusicViewMode.ALBUMS, "Albums", Icons.Rounded.Album),
        Triple(MusicViewMode.PLAYLISTS, "Playlists", Icons.AutoMirrored.Rounded.QueueMusic)
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        musicModeOptions.forEach { (mode, label, icon) ->
            val isSelected = mode == selected
            Surface(
                onClick = { onSelect(mode) },
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) extendedColors.accent else extendedColors.panel,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) extendedColors.accent else extendedColors.border
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isSelected) WarmLightText else extendedColors.muted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) WarmLightText else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistCard(
    artist: ArtistGroup,
    downloads: Map<String, DownloadProgress>,
    isOnline: Boolean,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onCancelDownloadClick: () -> Unit,
    onDeleteDownloadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalPlexBookColors.current
    val plexAlbums = artist.albums.map { it.book }.filter { it.source == BookSource.PLEX && !it.isVirtualPlaylistAlbum }
    val activeDownloads = plexAlbums.mapNotNull { album ->
        downloads[album.id]?.takeIf {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
    }
    val isDownloading = activeDownloads.isNotEmpty()
    val downloadedCount = plexAlbums.count { it.isDownloaded }
    val allDownloaded = plexAlbums.isNotEmpty() && downloadedCount == plexAlbums.size
    val anyDownloaded = downloadedCount > 0
    val playlistLocalTrackTotal = artist.albums
        .filter { !it.book.isDownloaded }
        .sumOf { it.localTrackCount }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = extendedColors.panel
        ),
        border = BorderStroke(0.5.dp, extendedColors.border.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(extendedColors.artworkBackground),
                contentAlignment = Alignment.Center
            ) {
                if (artist.thumbUrl != null) {
                    AsyncImage(
                        model = artist.thumbUrl,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = extendedColors.muted.copy(alpha = 0.45f),
                        modifier = Modifier.size(48.dp)
                    )
                }

                if (plexAlbums.isNotEmpty()) {
                    when {
                        isDownloading -> {
                            Surface(
                                onClick = onCancelDownloadClick,
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.62f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = extendedColors.accent
                                    )
                                }
                            }
                        }

                        allDownloaded -> {
                            Surface(
                                onClick = onDeleteDownloadClick,
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.62f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.OfflinePin,
                                        contentDescription = "Manage downloads for ${artist.name}",
                                        tint = extendedColors.downloadedText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        isOnline -> {
                            Surface(
                                onClick = onDownloadClick,
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.62f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download all albums by ${artist.name}",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        anyDownloaded -> {
                            Surface(
                                onClick = onDeleteDownloadClick,
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.62f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.OfflinePin,
                                        contentDescription = "Manage downloads for ${artist.name}",
                                        tint = extendedColors.downloadedText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    ),
                    color = extendedColors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                val statusText = when {
                    isDownloading -> "DOWNLOADING..."
                    allDownloaded -> "DOWNLOADED"
                    anyDownloaded -> "$downloadedCount/${plexAlbums.size} DOWNLOADED"
                    playlistLocalTrackTotal > 0 ->
                        if (playlistLocalTrackTotal == 1) "1 LOCAL TRACK" else "$playlistLocalTrackTotal LOCAL TRACKS"
                    else -> "ARTIST"
                }
                val statusColor = when {
                    isDownloading -> extendedColors.accentDark
                    anyDownloaded || playlistLocalTrackTotal > 0 -> extendedColors.downloadedText
                    else -> extendedColors.accentDark
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    ),
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    isOnline: Boolean,
    isPlexConnected: Boolean,
    hasSearchOrFilter: Boolean,
    contentFilter: LibraryContentFilter,
    musicViewMode: MusicViewMode,
    onConnectPlex: () -> Unit,
    onAddLocal: () -> Unit,
    onAddPodcastByUrl: () -> Unit = {},
    onImportPodcasts: () -> Unit = {},
    onClearFilters: () -> Unit
) {
    val extendedColors = LocalPlexBookColors.current
    val isPodcastsEmpty = contentFilter == LibraryContentFilter.PODCASTS
    val isPlaylistsEmpty = contentFilter == LibraryContentFilter.MUSIC && musicViewMode == MusicViewMode.PLAYLISTS
    val isArtistsEmpty = contentFilter == LibraryContentFilter.MUSIC && musicViewMode == MusicViewMode.ARTISTS
    val isAlbumsEmpty = contentFilter == LibraryContentFilter.MUSIC && musicViewMode == MusicViewMode.ALBUMS

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = when {
                isPodcastsEmpty -> Icons.Rounded.Podcasts
                isPlaylistsEmpty -> Icons.AutoMirrored.Rounded.QueueMusic
                isArtistsEmpty -> Icons.Rounded.Person
                isAlbumsEmpty -> Icons.Rounded.Album
                else -> Icons.Rounded.Headphones
            },
            contentDescription = null,
            tint = extendedColors.accent.copy(alpha = 0.75f),
            modifier = Modifier.size(60.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = when {
                isPodcastsEmpty && !isOnline -> "No downloaded podcasts"
                isPodcastsEmpty -> "No podcasts yet"
                isPlaylistsEmpty && !isOnline -> "No locally stored playlists"
                isPlaylistsEmpty -> "No playlists found"
                isArtistsEmpty -> "No matching artists"
                isAlbumsEmpty -> "No matching albums"
                hasSearchOrFilter -> "No matching audiobooks"
                !isOnline -> "No locally stored audiobooks"
                else -> "Your library is empty"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                isPodcastsEmpty && !isOnline -> "Connect to the internet to subscribe to podcasts or auto-download episodes."
                isPodcastsEmpty -> "Add a podcast by RSS feed URL (with optional authentication) or import an OPML subscription list."
                isPlaylistsEmpty && !isOnline -> "Download a Plex playlist while online to listen offline."
                isPlaylistsEmpty -> "Create an audio playlist in Plex and tap refresh, or switch filters."
                hasSearchOrFilter -> "Try clearing your search or switching filters."
                !isOnline -> "Download Plex audiobooks while online or import local audio files to listen offline."
                else -> "Connect your Plex Media Server, import local audio files, or subscribe to podcasts."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = extendedColors.muted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        if (isPodcastsEmpty) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onAddPodcastByUrl,
                    enabled = isOnline,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = extendedColors.accent,
                        contentColor = WarmLightText
                    )
                ) {
                    Icon(Icons.Rounded.RssFeed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add RSS URL", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onImportPodcasts,
                    enabled = isOnline,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Icon(
                        Icons.Rounded.FileUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import OPML", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        } else if (hasSearchOrFilter) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isAlbumsEmpty || isArtistsEmpty || contentFilter == LibraryContentFilter.AUDIOBOOKS) {
                    Button(
                        onClick = onAddLocal,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extendedColors.accent,
                            contentColor = WarmLightText
                        )
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Folder", fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onClearFilters,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, extendedColors.border)
                ) {
                    Text("Clear Filters", color = MaterialTheme.colorScheme.onSurface)
                }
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
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit = {}
) {
    val book = playbackState.book ?: return
    val extendedColors = LocalPlexBookColors.current
    val isMusicMode = book.isMusicOrPlaylist
    val isPodcastMode = book.isPodcastItem

    val musicInfo = if (isMusicMode) {
        resolveMusicTrackDisplayInfo(
            book = book,
            track = playbackState.currentTrack,
            chapter = playbackState.currentChapter,
            trackIndex = playbackState.currentTrackIndex,
            totalTracks = playbackState.tracks.size.coerceAtLeast(playbackState.chapters.size)
        )
    } else {
        null
    }

    val progress = if (isMusicMode || isPodcastMode) {
        ChapterTimeCalculator.computeScrubberDisplay(
            state = playbackState,
            scope = ProgressScope.CURRENT_CHAPTER,
            timeDisplayMode = TimeDisplayMode.TOTAL
        ).fraction
    } else {
        val totalMs = playbackState.totalBookDurationMs.coerceAtLeast(1L)
        (playbackState.totalBookPositionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }

    val primaryTitle = when {
        musicInfo != null -> musicInfo.songTitle
        isPodcastMode -> playbackState.currentTrack?.title?.takeIf { it.isNotBlank() } ?: book.title
        else -> book.title
    }
    val secondaryText = when {
        musicInfo != null -> musicInfo.subtitle
        isPodcastMode -> book.title
        else -> playbackState.currentChapter?.title ?: book.author
    }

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
                            contentDescription = primaryTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (isMusicMode) Icons.Rounded.MusicNote else Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = extendedColors.muted
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = primaryTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = secondaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isMusicMode) extendedColors.accentDark else extendedColors.muted,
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

                if (isMusicMode) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = onNextTrack,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next song",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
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
