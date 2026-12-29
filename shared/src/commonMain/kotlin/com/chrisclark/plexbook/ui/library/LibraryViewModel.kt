package com.chrisclark.plexbook.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PlexApiClient
import com.chrisclark.plexbook.domain.model.AppPreferences
import com.chrisclark.plexbook.domain.model.ArtistGroup
import com.chrisclark.plexbook.domain.model.Book
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.HomeCollectionTile
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.LocalImportType
import com.chrisclark.plexbook.domain.model.MusicViewMode
import com.chrisclark.plexbook.domain.model.PODCAST_NOW_PLAYING_BOOK_ID
import com.chrisclark.plexbook.domain.model.PlexLibrarySection
import com.chrisclark.plexbook.domain.model.PlexServer
import com.chrisclark.plexbook.domain.model.PodcastFeed
import com.chrisclark.plexbook.domain.model.PodcastNowPlayingItem
import com.chrisclark.plexbook.domain.model.PodcastTileMeta
import com.chrisclark.plexbook.domain.model.SavedAppRoute
import com.chrisclark.plexbook.domain.model.SourceFilter
import com.chrisclark.plexbook.domain.model.Track
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.domain.util.PlaylistAlbumResolver
import com.chrisclark.plexbook.domain.util.SortKey
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.ExternalBrowserLauncher
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.LocalFileImporter
import com.chrisclark.plexbook.platform.NetworkMonitor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlexAuthDialogState(
    val isAuthenticating: Boolean = false,
    val statusMessage: String = "",
    val authUrl: String? = null,
    val availableServers: List<PlexServer> = emptyList(),
    val selectedServer: PlexServer? = null,
    val resolvedServerUrl: String? = null,
    val pendingToken: String? = null,
    val availableLibraries: List<PlexLibrarySection> = emptyList(),
    val selectedLibraryKeys: Set<String> = emptySet(),
    val showLibraryPicker: Boolean = false,
    val error: String? = null
)

data class LibraryUiState(
    val books: List<BookWithProgress> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val selectedArtistName: String? = null,
    val selectedPodcast: Book? = null,
    val selectedPodcastFeed: PodcastFeed? = null,
    val selectedPodcastEpisodes: List<Track> = emptyList(),
    val showArchivedPodcastEpisodes: Boolean = false,
    val isPodcastSelectionMode: Boolean = false,
    val selectedPodcastEpisodeIds: Set<String> = emptySet(),
    val podcastTileMeta: Map<String, PodcastTileMeta> = emptyMap(),
    val podcastNowPlaying: List<PodcastNowPlayingItem> = emptyList(),
    val showPodcastNowPlaying: Boolean = false,
    val podcastHomeTile: HomeCollectionTile? = null,
    val musicHomeTile: HomeCollectionTile? = null,
    val availableMusicItems: List<BookWithProgress> = emptyList(),
    val podcastActionState: PodcastActionState = PodcastActionState(),
    val totalLibraryCount: Int = 0,
    val searchQuery: String = "",
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val contentFilter: LibraryContentFilter = LibraryContentFilter.ALL,
    val musicViewMode: MusicViewMode = MusicViewMode.ALBUMS,
    val hasMusicLibrary: Boolean = false,
    val showContentFilter: Boolean = true,
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val downloads: Map<String, DownloadProgress> = emptyMap(),
    val trackDownloads: Map<String, DownloadProgress> = emptyMap(),
    val preferences: AppPreferences = AppPreferences(),
    val plexAuth: PlexAuthDialogState = PlexAuthDialogState()
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val podcastRepository: PodcastRepository,
    private val plexApiClient: PlexApiClient,
    private val preferencesRepository: PreferencesRepository,
    private val networkMonitor: NetworkMonitor,
    private val downloadController: DownloadController,
    private val browserLauncher: ExternalBrowserLauncher,
    private val localFileImporter: LocalFileImporter,
    private val localFileByteReader: LocalFileByteReader
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedArtistName = MutableStateFlow<String?>(null)
    private val _selectedPodcastId = MutableStateFlow<String?>(null)
    private val _showPodcastNowPlaying = MutableStateFlow(false)
    private val _showArchivedPodcastEpisodes = MutableStateFlow(false)
    private val _isPodcastSelectionMode = MutableStateFlow(false)
    private val _selectedPodcastEpisodeIds = MutableStateFlow<Set<String>>(emptySet())
    private val _podcastActionState = MutableStateFlow(PodcastActionState())
    private val _isRefreshing = MutableStateFlow(false)
    private val _plexAuth = MutableStateFlow(PlexAuthDialogState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var pinPollJob: Job? = null

    private val selectedPodcastEpisodesFlow = _selectedPodcastId.flatMapLatest { id ->
        if (id.isNullOrBlank()) flowOf(emptyList()) else libraryRepository.observeTracksForBook(id)
    }

    private val selectedPodcastFeedFlow = _selectedPodcastId.flatMapLatest { id ->
        if (id.isNullOrBlank()) flowOf(null) else podcastRepository.observeFeed(id)
    }

    private val activeMusicTracksFlow = combine(
        libraryRepository.observeAllBooks(),
        preferencesRepository.preferences
    ) { allBooks, prefs ->
        val musicItems = allBooks.filter { it.book.isMusicOrPlaylist }
        prefs.lastPlayedMusicId?.takeIf { id -> musicItems.any { it.book.id == id } }
            ?: musicItems
                .filter { it.position != null }
                .maxByOrNull { it.position?.updatedAt ?: 0L }
                ?.book?.id
    }.distinctUntilChanged().flatMapLatest { musicBookId ->
        if (musicBookId.isNullOrBlank()) {
            flowOf(emptyList())
        } else {
            libraryRepository.observeTracksForBook(musicBookId)
        }
    }

    private val baseLibraryFlow = combine(
        combine(
            libraryRepository.observeAllBooks(),
            podcastRepository.observePodcastTileMeta(),
            libraryRepository.observeDownloadedPlaylistTracks()
        ) { allBooks, podcastTileMeta, downloadedPlaylistTracks ->
            Triple(allBooks, podcastTileMeta, downloadedPlaylistTracks)
        },
        _searchQuery,
        _selectedArtistName,
        preferencesRepository.preferences,
        networkMonitor.isOnline
    ) { booksAndMeta, query, selectedArtist, prefs, online ->
        val allBooks = booksAndMeta.first
        val podcastTileMeta = booksAndMeta.second
        val downloadedPlaylistTracks = booksAndMeta.third
        val sourceFilter = prefs.sourceFilter
        val contentFilter = prefs.contentFilter
        val musicViewMode = prefs.musicViewMode

        val playlistResolved = PlaylistAlbumResolver.resolvePlaylistDerivedAlbums(
            allBooks = allBooks,
            downloadedPlaylistTracks = downloadedPlaylistTracks
        )
        val playlistLocalCountsByBookId = playlistResolved.associate {
            it.bookWithProgress.book.id to it.bookWithProgress.localTrackCount
        }
        val playlistOnlyLocalAlbums = playlistResolved
            .filter { !it.isDirectBookMatch || !it.bookWithProgress.book.isLocallyAvailable }
            .map { it.bookWithProgress }

        val localOnlyMode = !online || sourceFilter == SourceFilter.LOCAL
        val hasMusicLibrary = allBooks.any { it.book.isMusicOrPlaylist } || playlistOnlyLocalAlbums.isNotEmpty()
        val effectiveContentFilter = if (contentFilter == LibraryContentFilter.MUSIC && !hasMusicLibrary) {
            LibraryContentFilter.ALL
        } else {
            contentFilter
        }
        val effectiveSelectedArtist = if (
            effectiveContentFilter == LibraryContentFilter.MUSIC &&
            musicViewMode == MusicViewMode.ARTISTS
        ) {
            selectedArtist
        } else {
            null
        }

        fun matchesConnectivity(item: BookWithProgress): Boolean {
            val book = item.book
            return if (!online) {
                book.isLocallyAvailable
            } else {
                when (sourceFilter) {
                    SourceFilter.ALL -> true
                    SourceFilter.PLEX -> book.source == BookSource.PLEX
                    SourceFilter.LOCAL -> book.isLocallyAvailable
                }
            }
        }

        fun annotateLocalTrackCount(item: BookWithProgress): BookWithProgress {
            val count = playlistLocalCountsByBookId[item.book.id] ?: 0
            return if (count > 0 && item.localTrackCount != count) {
                item.copy(localTrackCount = count)
            } else {
                item
            }
        }

        val localMusicAlbums = (
            allBooks
                .filter { it.book.isMusicLibraryItem && it.book.isLocallyAvailable }
                .map(::annotateLocalTrackCount) +
                playlistOnlyLocalAlbums
            ).sortedBy { it.book.sortTitle }

        val q = query.trim()
        fun matchesBookQuery(item: BookWithProgress): Boolean {
            if (q.isEmpty()) return true
            return item.book.title.contains(q, ignoreCase = true) ||
                item.book.author.contains(q, ignoreCase = true)
        }

        var artists: List<ArtistGroup> = emptyList()
        val filteredBooks: List<BookWithProgress> = when (effectiveContentFilter) {
            LibraryContentFilter.ALL -> if (q.isEmpty()) {
                // On Home (no active search), Podcasts & Music are summarized by their 4-thumbnail collage tiles
                allBooks.filter { item ->
                    item.book.isAudiobookLibraryItem && matchesConnectivity(item)
                }
            } else {
                val directMatches = allBooks.filter { item ->
                    !item.book.isPlaylistItem && matchesConnectivity(item) && matchesBookQuery(item)
                }.map(::annotateLocalTrackCount)
                if (localOnlyMode) {
                    val existingIds = directMatches.map { it.book.id }.toSet()
                    val playlistAlbumMatches = playlistOnlyLocalAlbums.filter {
                        it.book.id !in existingIds && matchesBookQuery(it)
                    }
                    (directMatches + playlistAlbumMatches).sortedBy { it.book.sortTitle }
                } else {
                    directMatches
                }
            }

            LibraryContentFilter.AUDIOBOOKS -> allBooks.filter { item ->
                item.book.isAudiobookLibraryItem && matchesConnectivity(item) && matchesBookQuery(item)
            }

            LibraryContentFilter.PODCASTS -> sortPodcastsByMostRecentlyDownloaded(
                podcasts = allBooks.filter { item ->
                    item.book.isPodcastItem &&
                        (online || item.book.isLocallyAvailable) &&
                        matchesBookQuery(item)
                },
                tileMetaByBookId = podcastTileMeta
            )

            LibraryContentFilter.MUSIC -> when (musicViewMode) {
                MusicViewMode.ALBUMS -> if (localOnlyMode) {
                    localMusicAlbums.filter { matchesBookQuery(it) }
                } else {
                    allBooks.filter { item ->
                        item.book.isMusicLibraryItem && matchesConnectivity(item) && matchesBookQuery(item)
                    }.map(::annotateLocalTrackCount)
                }

                MusicViewMode.PLAYLISTS -> allBooks.filter { item ->
                    item.book.isPlaylistItem && matchesConnectivity(item) && matchesBookQuery(item)
                }

                MusicViewMode.ARTISTS -> {
                    val musicAlbums = if (localOnlyMode) {
                        localMusicAlbums
                    } else {
                        allBooks.filter { item ->
                            item.book.isMusicLibraryItem && matchesConnectivity(item)
                        }.map(::annotateLocalTrackCount)
                    }
                    val allArtistGroups = groupAlbumsByArtist(musicAlbums)
                    if (effectiveSelectedArtist != null) {
                        artists = allArtistGroups
                        val matchedGroup = allArtistGroups.firstOrNull {
                            it.name.equals(effectiveSelectedArtist, ignoreCase = true)
                        }
                        matchedGroup?.albums.orEmpty().filter { matchesBookQuery(it) }
                    } else {
                        artists = if (q.isEmpty()) {
                            allArtistGroups
                        } else {
                            allArtistGroups.filter { group ->
                                group.name.contains(q, ignoreCase = true) ||
                                    group.albums.any { it.book.title.contains(q, ignoreCase = true) }
                            }
                        }
                        emptyList()
                    }
                }
            }
        }

        FilteredLibrarySnapshot(
            allBooks = allBooks,
            books = filteredBooks,
            artists = artists,
            selectedArtistName = effectiveSelectedArtist,
            podcastTileMeta = podcastTileMeta,
            playlistOnlyLocalAlbums = playlistOnlyLocalAlbums,
            totalCount = allBooks.count { !it.book.isPlaylistItem },
            searchQuery = query,
            sourceFilter = sourceFilter,
            contentFilter = effectiveContentFilter,
            musicViewMode = musicViewMode,
            hasMusicLibrary = hasMusicLibrary,
            isOnline = online,
            preferences = prefs
        )
    }

    private val podcastSelectionFlow = combine(
        _isPodcastSelectionMode,
        _selectedPodcastEpisodeIds
    ) { isSelectionMode, selectedIds ->
        isSelectionMode to selectedIds
    }

    private val podcastNowPlayingFlow = combine(
        _showPodcastNowPlaying,
        podcastRepository.observeNowPlaying()
    ) { showNowPlaying, items ->
        showNowPlaying to items
    }

    private val podcastDetailFlow = combine(
        _selectedPodcastId,
        selectedPodcastFeedFlow,
        selectedPodcastEpisodesFlow,
        _showArchivedPodcastEpisodes,
        combine(
            podcastSelectionFlow,
            _podcastActionState,
            podcastNowPlayingFlow
        ) { sel, action, nowPlaying -> Triple(sel, action, nowPlaying) }
    ) { podcastId, feed, episodes, showArchived, extra ->
        val selectionPair = extra.first
        val actionState = extra.second
        val nowPlayingPair = extra.third
        val visibleIds = episodes
            .filter { it.isArchived == showArchived }
            .map { it.id }
            .toSet()
        PodcastDetailSnapshot(
            podcastId = podcastId,
            feed = feed,
            episodes = episodes,
            showArchived = showArchived,
            isSelectionMode = selectionPair.first && podcastId != null,
            selectedEpisodeIds = selectionPair.second.intersect(visibleIds),
            actionState = actionState,
            showPodcastNowPlaying = nowPlayingPair.first && podcastId == null,
            podcastNowPlaying = nowPlayingPair.second
        )
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        baseLibraryFlow,
        podcastDetailFlow,
        activeMusicTracksFlow,
        combine(downloadController.downloads, downloadController.trackDownloads) { d, t -> d to t },
        combine(_isRefreshing, _plexAuth) { r, a -> r to a }
    ) { snapshot, podcastDetail, activeMusicTracks, downloadPair, refreshAndAuth ->
        val refreshing = refreshAndAuth.first
        val auth = refreshAndAuth.second
        val selectedPodcast = podcastDetail.podcastId?.let { id ->
            snapshot.allBooks.firstOrNull { it.book.id == id && it.book.isPodcastItem }?.book
        }

        // Build Home "Podcasts" 4-thumbnail collage tile (using Podcast Now Playing order)
        val availablePodcasts = sortPodcastsByMostRecentlyDownloaded(
            podcasts = snapshot.allBooks.filter { item ->
                item.book.isPodcastItem && (snapshot.isOnline || item.book.isLocallyAvailable)
            },
            tileMetaByBookId = snapshot.podcastTileMeta
        )
        val podcastHomeTile = if (availablePodcasts.isNotEmpty() || podcastDetail.podcastNowPlaying.isNotEmpty()) {
            val nowPlaying = podcastDetail.podcastNowPlaying
            val thumbnails = buildPodcastHomeThumbnails(nowPlaying, availablePodcasts)
            val newCount = availablePodcasts.sumOf {
                snapshot.podcastTileMeta[it.book.id]?.unplayedDownloadedCount ?: 0
            }
            val anyHasNew = availablePodcasts.any {
                snapshot.podcastTileMeta[it.book.id]?.hasNewEpisode == true
            }
            val subtitle = when {
                nowPlaying.isNotEmpty() -> {
                    val countStr = if (nowPlaying.size == 1) "1 in Now Playing" else "${nowPlaying.size} in Now Playing"
                    countStr
                }
                else -> if (availablePodcasts.size == 1) "1 podcast" else "${availablePodcasts.size} podcasts"
            }
            HomeCollectionTile(
                title = "Podcasts",
                subtitle = subtitle,
                footerLabel = if (nowPlaying.isNotEmpty()) "NOW PLAYING" else "PODCASTS",
                thumbnails = thumbnails,
                newBadgeCount = newCount,
                showNewBadge = anyHasNew,
                quickPlayBookId = if (nowPlaying.isNotEmpty()) PODCAST_NOW_PLAYING_BOOK_ID else null
            )
        } else {
            null
        }

        // Build Home "Music" 4-thumbnail collage tile (using next 4 items in Music Now Playing)
        val localOnlyMode = !snapshot.isOnline || snapshot.sourceFilter == SourceFilter.LOCAL
        val directAvailableMusic = snapshot.allBooks.filter { item ->
            item.book.isMusicOrPlaylist && when {
                !snapshot.isOnline -> item.book.isLocallyAvailable
                snapshot.sourceFilter == SourceFilter.ALL -> true
                snapshot.sourceFilter == SourceFilter.PLEX -> item.book.source == BookSource.PLEX
                snapshot.sourceFilter == SourceFilter.LOCAL -> item.book.isLocallyAvailable
                else -> true
            }
        }
        val availableMusicItems = if (localOnlyMode) {
            val existingIds = directAvailableMusic.map { it.book.id }.toSet()
            directAvailableMusic + snapshot.playlistOnlyLocalAlbums.filter { it.book.id !in existingIds }
        } else {
            directAvailableMusic
        }
        val musicHomeTile = if (availableMusicItems.isNotEmpty()) {
            val activeMusicItem = snapshot.preferences.lastPlayedMusicId
                ?.let { id -> availableMusicItems.firstOrNull { it.book.id == id } }
                ?: availableMusicItems
                    .filter { it.position != null }
                    .maxByOrNull { it.position?.updatedAt ?: 0L }
            val startTrackIdx = (activeMusicItem?.position?.trackIndex ?: 0).coerceAtLeast(0)
            val upcomingTracks = if (activeMusicItem != null) {
                activeMusicTracks
                    .filter { it.bookId == activeMusicItem.book.id }
                    .sortedBy { it.trackIndex }
                    .drop(startTrackIdx)
            } else {
                emptyList()
            }
            val thumbnails = buildMusicHomeThumbnails(
                activeMusicBook = activeMusicItem?.book,
                upcomingTracks = upcomingTracks,
                musicItems = availableMusicItems
            )
            val albumCount = availableMusicItems.count { it.book.isMusicLibraryItem }
            val playlistCount = availableMusicItems.count { it.book.isPlaylistItem }
            val subtitle = when {
                activeMusicItem != null -> "Up next: ${activeMusicItem.book.title}"
                albumCount > 0 -> if (albumCount == 1) "1 album" else "$albumCount albums"
                else -> if (playlistCount == 1) "1 playlist" else "$playlistCount playlists"
            }
            HomeCollectionTile(
                title = "Music",
                subtitle = subtitle,
                footerLabel = if (activeMusicItem != null) "NOW PLAYING" else "MUSIC",
                thumbnails = thumbnails,
                quickPlayBookId = activeMusicItem?.book?.id
            )
        } else {
            null
        }

        LibraryUiState(
            books = snapshot.books,
            artists = snapshot.artists,
            selectedArtistName = snapshot.selectedArtistName,
            selectedPodcast = selectedPodcast,
            selectedPodcastFeed = if (selectedPodcast != null) podcastDetail.feed else null,
            selectedPodcastEpisodes = if (selectedPodcast != null) podcastDetail.episodes else emptyList(),
            showArchivedPodcastEpisodes = podcastDetail.showArchived,
            isPodcastSelectionMode = selectedPodcast != null && podcastDetail.isSelectionMode,
            selectedPodcastEpisodeIds = if (selectedPodcast != null && podcastDetail.isSelectionMode) {
                podcastDetail.selectedEpisodeIds
            } else {
                emptySet()
            },
            podcastTileMeta = snapshot.podcastTileMeta,
            podcastNowPlaying = podcastDetail.podcastNowPlaying,
            showPodcastNowPlaying = selectedPodcast == null && podcastDetail.showPodcastNowPlaying,
            podcastHomeTile = podcastHomeTile,
            musicHomeTile = musicHomeTile,
            availableMusicItems = availableMusicItems,
            podcastActionState = podcastDetail.actionState,
            totalLibraryCount = snapshot.totalCount,
            searchQuery = snapshot.searchQuery,
            sourceFilter = snapshot.sourceFilter,
            contentFilter = snapshot.contentFilter,
            musicViewMode = snapshot.musicViewMode,
            hasMusicLibrary = snapshot.hasMusicLibrary,
            showContentFilter = true,
            isOnline = snapshot.isOnline,
            isRefreshing = refreshing,
            downloads = downloadPair.first,
            trackDownloads = downloadPair.second,
            preferences = snapshot.preferences,
            plexAuth = auth
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(isOnline = networkMonitor.isOnline.value)
    )

    private data class FilteredLibrarySnapshot(
        val allBooks: List<BookWithProgress>,
        val books: List<BookWithProgress>,
        val artists: List<ArtistGroup>,
        val selectedArtistName: String?,
        val podcastTileMeta: Map<String, PodcastTileMeta>,
        val playlistOnlyLocalAlbums: List<BookWithProgress>,
        val totalCount: Int,
        val searchQuery: String,
        val sourceFilter: SourceFilter,
        val contentFilter: LibraryContentFilter,
        val musicViewMode: MusicViewMode,
        val hasMusicLibrary: Boolean,
        val isOnline: Boolean,
        val preferences: AppPreferences
    )

    private data class PodcastDetailSnapshot(
        val podcastId: String?,
        val feed: PodcastFeed?,
        val episodes: List<Track>,
        val showArchived: Boolean,
        val isSelectionMode: Boolean,
        val selectedEpisodeIds: Set<String>,
        val actionState: PodcastActionState,
        val showPodcastNowPlaying: Boolean,
        val podcastNowPlaying: List<PodcastNowPlayingItem>
    )

    init {
        // Ensure all downloaded podcast episodes are queued in Now Playing, then sync if online
        viewModelScope.launch {
            runCatching { podcastRepository.syncDownloadedEpisodesIntoNowPlaying() }
            if (networkMonitor.isOnline.value) {
                refreshLibrary(silent = true)
            }
        }

        // Monitor connectivity transitions (suppress cold startup noise via drop(1))
        viewModelScope.launch {
            networkMonitor.isOnline
                .drop(1)
                .collect { online ->
                    if (online) {
                        _messages.tryEmit("Connection established")
                        refreshLibrary(silent = true)
                    } else {
                        _messages.tryEmit("Connection lost")
                    }
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSourceFilter(filter: SourceFilter) {
        viewModelScope.launch {
            preferencesRepository.setSourceFilter(filter)
        }
    }

    /**
     * Restores the persisted library sub-view (artist detail, podcast show, or Now Playing queue)
     * and returns the saved top-level route so startup opens right where the user left off.
     */
    suspend fun restoreSavedViewState(): SavedAppRoute {
        val prefs = preferencesRepository.preferences.first()
        _selectedArtistName.value = prefs.lastSelectedArtistName
        _selectedPodcastId.value = prefs.lastSelectedPodcastId
        _showPodcastNowPlaying.value = prefs.lastShowPodcastNowPlaying && prefs.lastSelectedPodcastId == null
        return prefs.lastAppRoute
    }

    fun persistAppRoute(route: SavedAppRoute) {
        viewModelScope.launch {
            preferencesRepository.setLastAppRoute(route)
        }
    }

    private fun persistCurrentLibrarySubView() {
        val artist = _selectedArtistName.value
        val podcastId = _selectedPodcastId.value
        val showNowPlaying = _showPodcastNowPlaying.value
        viewModelScope.launch {
            preferencesRepository.saveLibrarySubView(
                artistName = artist,
                podcastId = podcastId,
                showPodcastNowPlaying = showNowPlaying
            )
        }
    }

    fun updateContentFilter(filter: LibraryContentFilter) {
        _selectedArtistName.value = null
        _selectedPodcastId.value = null
        _showPodcastNowPlaying.value = false
        exitPodcastSelectionMode()
        viewModelScope.launch {
            preferencesRepository.setContentFilter(filter)
            preferencesRepository.saveLibrarySubView(
                artistName = null,
                podcastId = null,
                showPodcastNowPlaying = false
            )
        }
    }

    fun selectMusicViewMode(mode: MusicViewMode) {
        _selectedArtistName.value = null
        _selectedPodcastId.value = null
        _showPodcastNowPlaying.value = false
        exitPodcastSelectionMode()
        viewModelScope.launch {
            preferencesRepository.setContentFilter(LibraryContentFilter.MUSIC)
            preferencesRepository.setMusicViewMode(mode)
            preferencesRepository.saveLibrarySubView(
                artistName = null,
                podcastId = null,
                showPodcastNowPlaying = false
            )
        }
    }

    fun selectArtist(artistName: String?) {
        _selectedArtistName.value = artistName
        persistCurrentLibrarySubView()
    }

    fun selectPodcast(bookId: String?) {
        _selectedPodcastId.value = bookId
        if (bookId != null) {
            _showPodcastNowPlaying.value = false
        }
        _showArchivedPodcastEpisodes.value = false
        exitPodcastSelectionMode()
        persistCurrentLibrarySubView()
        if (bookId != null) {
            viewModelScope.launch {
                podcastRepository.markPodcastViewed(bookId)
            }
        }
    }

    fun openPodcastNowPlaying() {
        _selectedPodcastId.value = null
        exitPodcastSelectionMode()
        _showPodcastNowPlaying.value = true
        persistCurrentLibrarySubView()
    }

    fun closePodcastNowPlaying() {
        _showPodcastNowPlaying.value = false
        persistCurrentLibrarySubView()
    }

    fun reorderPodcastNowPlaying(orderedTrackIds: List<String>) {
        viewModelScope.launch {
            podcastRepository.reorderNowPlaying(orderedTrackIds)
        }
    }

    fun removePodcastNowPlayingItem(trackId: String) {
        viewModelScope.launch {
            val result = podcastRepository.removeFromNowPlaying(trackId)
            if (result.updatedCount > 0) {
                val msg = if (result.deletedDownloadCount > 0) {
                    "Archived episode • download deleted"
                } else {
                    "Archived episode"
                }
                _messages.tryEmit(msg)
            }
        }
    }

    fun resetPodcastNowPlayingOrder() {
        viewModelScope.launch {
            podcastRepository.resetNowPlayingOrderByDownloadTime()
            _messages.tryEmit("Sorted by download time (oldest first)")
        }
    }

    fun setShowArchivedPodcastEpisodes(showArchived: Boolean) {
        _showArchivedPodcastEpisodes.value = showArchived
        exitPodcastSelectionMode()
    }

    fun enterPodcastSelectionMode(initialTrackId: String? = null) {
        _isPodcastSelectionMode.value = true
        _selectedPodcastEpisodeIds.value = if (initialTrackId != null) setOf(initialTrackId) else emptySet()
    }

    fun exitPodcastSelectionMode() {
        _isPodcastSelectionMode.value = false
        _selectedPodcastEpisodeIds.value = emptySet()
    }

    fun togglePodcastEpisodeSelection(trackId: String) {
        val current = _selectedPodcastEpisodeIds.value
        _selectedPodcastEpisodeIds.value = if (trackId in current) current - trackId else current + trackId
    }

    fun selectAllVisiblePodcastEpisodes() {
        val state = uiState.value
        val visibleIds = state.selectedPodcastEpisodes
            .filter { it.isArchived == state.showArchivedPodcastEpisodes }
            .map { it.id }
            .toSet()
        _isPodcastSelectionMode.value = true
        _selectedPodcastEpisodeIds.value = visibleIds
    }

    fun unselectAllPodcastEpisodes() {
        _selectedPodcastEpisodeIds.value = emptySet()
    }

    fun archiveSelectedPodcastEpisodes() {
        val state = uiState.value
        val podcastId = state.selectedPodcast?.id ?: return
        val targetArchived = !state.showArchivedPodcastEpisodes
        val visibleIds = state.selectedPodcastEpisodes
            .filter { it.isArchived == state.showArchivedPodcastEpisodes }
            .map { it.id }
            .toSet()
        val idsToUpdate = state.selectedPodcastEpisodeIds.intersect(visibleIds)
        if (idsToUpdate.isEmpty()) return

        exitPodcastSelectionMode()
        viewModelScope.launch {
            val result = podcastRepository.setEpisodesArchived(
                bookId = podcastId,
                trackIds = idsToUpdate,
                archived = targetArchived
            )
            val count = result.updatedCount
            val message = if (targetArchived) {
                val base = if (count == 1) "Archived 1 episode" else "Archived $count episodes"
                when (result.deletedDownloadCount) {
                    0 -> base
                    1 -> "$base • 1 download deleted"
                    else -> "$base • ${result.deletedDownloadCount} downloads deleted"
                }
            } else {
                if (count == 1) "Restored 1 episode to active list"
                else "Restored $count episodes to active list"
            }
            _messages.tryEmit(message)
        }
    }

    fun clearPodcastActionState() {
        _podcastActionState.value = PodcastActionState()
    }

    fun addPodcastByUrl(
        feedUrl: String,
        username: String?,
        password: String?,
        onSuccess: (Book) -> Unit = {}
    ) {
        if (!networkMonitor.isOnline.value) {
            _podcastActionState.value = PodcastActionState(
                isSubmitting = false,
                error = "Connect to the internet to add a podcast RSS feed."
            )
            return
        }
        viewModelScope.launch {
            _podcastActionState.value = PodcastActionState(isSubmitting = true, error = null)
            val result = podcastRepository.addPodcastByUrl(
                rawFeedUrl = feedUrl,
                username = username,
                password = password
            )
            result.onSuccess { book ->
                _podcastActionState.value = PodcastActionState()
                preferencesRepository.setContentFilter(LibraryContentFilter.PODCASTS)
                _selectedPodcastId.value = book.id
                _showPodcastNowPlaying.value = false
                preferencesRepository.saveLibrarySubView(
                    artistName = null,
                    podcastId = book.id,
                    showPodcastNowPlaying = false
                )
                _messages.tryEmit("Added \"${book.title}\"")
                onSuccess(book)
            }.onFailure { err ->
                _podcastActionState.value = PodcastActionState(
                    isSubmitting = false,
                    error = err.message ?: "Unable to add podcast feed"
                )
            }
        }
    }

    fun importPodcastOpmlFromUri(uri: String) {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to import podcasts")
            return
        }
        viewModelScope.launch {
            _isRefreshing.value = true
            val text = localFileByteReader.readText(uri)
            if (text.isNullOrBlank()) {
                _isRefreshing.value = false
                _messages.tryEmit("Could not read selected OPML file")
                return@launch
            }
            val result = podcastRepository.importFromOpmlOrUrls(text)
            _isRefreshing.value = false
            preferencesRepository.setContentFilter(LibraryContentFilter.PODCASTS)
            emitImportSummary(result)
        }
    }

    fun importPodcastOpmlText(
        content: String,
        username: String?,
        password: String?,
        onComplete: () -> Unit = {}
    ) {
        if (!networkMonitor.isOnline.value) {
            _podcastActionState.value = PodcastActionState(
                isSubmitting = false,
                error = "Connect to the internet to import podcasts."
            )
            return
        }
        viewModelScope.launch {
            _podcastActionState.value = PodcastActionState(isSubmitting = true, error = null)
            val result = podcastRepository.importFromOpmlOrUrls(
                content = content,
                defaultUsername = username,
                defaultPassword = password
            )
            if (result.totalDiscovered == 0) {
                _podcastActionState.value = PodcastActionState(
                    isSubmitting = false,
                    error = result.errors.firstOrNull() ?: "No RSS feeds found"
                )
            } else {
                _podcastActionState.value = PodcastActionState()
                preferencesRepository.setContentFilter(LibraryContentFilter.PODCASTS)
                emitImportSummary(result)
                onComplete()
            }
        }
    }

    private fun emitImportSummary(result: com.chrisclark.plexbook.domain.repository.PodcastImportResult) {
        val message = when {
            result.totalDiscovered == 0 -> result.errors.firstOrNull() ?: "No RSS feeds found"
            result.failedCount == 0 ->
                if (result.importedCount == 1) "Imported 1 podcast"
                else "Imported ${result.importedCount} podcasts"
            result.importedCount == 0 ->
                "Podcast import failed (${result.errors.firstOrNull() ?: "unable to reach feeds"})"
            else ->
                "Imported ${result.importedCount} of ${result.totalDiscovered} podcasts (${result.failedCount} failed)"
        }
        _messages.tryEmit(message)
    }

    fun refreshPodcast(bookId: String) {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to refresh RSS feed")
            return
        }
        viewModelScope.launch {
            _isRefreshing.value = true
            val result = podcastRepository.refreshPodcast(bookId)
            _isRefreshing.value = false
            result.onSuccess { added ->
                _messages.tryEmit(
                    when (added) {
                        0 -> "Podcast is up to date"
                        1 -> "1 new episode found"
                        else -> "$added new episodes found"
                    }
                )
            }.onFailure { err ->
                _messages.tryEmit("RSS refresh failed: ${err.message ?: "Unknown error"}")
            }
        }
    }

    fun unsubscribePodcast(bookId: String) {
        viewModelScope.launch {
            if (_selectedPodcastId.value == bookId) {
                _selectedPodcastId.value = null
                exitPodcastSelectionMode()
                preferencesRepository.saveLibrarySubView(
                    artistName = _selectedArtistName.value,
                    podcastId = null,
                    showPodcastNowPlaying = _showPodcastNowPlaying.value
                )
            }
            podcastRepository.unsubscribePodcast(bookId)
            _messages.tryEmit("Unsubscribed from podcast")
        }
    }

    fun downloadPodcastEpisode(bookId: String, trackId: String) {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to download episode")
            return
        }
        downloadController.enqueueTrackDownload(bookId, trackId)
        _messages.tryEmit("Downloading episode...")
    }

    fun cancelPodcastEpisodeDownload(trackId: String) {
        downloadController.cancelTrackDownload(trackId)
        _messages.tryEmit("Episode download cancelled")
    }

    fun deletePodcastEpisodeDownload(bookId: String, trackId: String) {
        viewModelScope.launch {
            downloadController.deleteTrackDownload(bookId, trackId)
            _messages.tryEmit("Episode download removed")
        }
    }

    fun setPodcastEpisodeArchived(bookId: String, trackId: String, archived: Boolean) {
        viewModelScope.launch {
            val result = podcastRepository.setEpisodeArchived(bookId, trackId, archived)
            val msg = if (archived) {
                if (result.deletedDownloadCount > 0) "Episode archived • download deleted"
                else "Episode archived"
            } else {
                "Episode restored to active list"
            }
            _messages.tryEmit(msg)
        }
    }

    fun markPodcastEpisodeFinished(bookId: String, trackId: String) {
        viewModelScope.launch {
            podcastRepository.handleEpisodeFinished(bookId, trackId)
            _messages.tryEmit("Episode marked finished")
        }
    }

    fun downloadBook(bookId: String, title: String? = null) {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to download")
            return
        }
        downloadController.enqueueDownload(bookId)
        val label = title?.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: "item"
        _messages.tryEmit("Downloading $label...")
    }

    fun cancelDownload(bookId: String) {
        downloadController.cancelDownload(bookId)
        _messages.tryEmit("Download cancelled")
    }

    fun deleteDownloadedBook(bookId: String) {
        viewModelScope.launch {
            downloadController.deleteDownload(bookId)
            _messages.tryEmit("Downloaded files removed")
        }
    }

    fun downloadArtist(artist: ArtistGroup) {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to download")
            return
        }
        val toDownload = artist.albums
            .map { it.book }
            .filter { it.source == BookSource.PLEX && !it.isVirtualPlaylistAlbum && !it.isDownloaded }
        if (toDownload.isEmpty()) {
            _messages.tryEmit("All albums by ${artist.name} are already downloaded")
            return
        }
        toDownload.forEach { downloadController.enqueueDownload(it.id) }
        val countLabel = if (toDownload.size == 1) "1 album" else "${toDownload.size} albums"
        _messages.tryEmit("Downloading $countLabel by ${artist.name}...")
    }

    fun cancelArtistDownloads(artist: ArtistGroup) {
        artist.albums.forEach { downloadController.cancelDownload(it.book.id) }
        _messages.tryEmit("Cancelled downloads for ${artist.name}")
    }

    fun deleteArtistDownloads(artist: ArtistGroup) {
        viewModelScope.launch {
            val downloaded = artist.albums
                .map { it.book }
                .filter { it.source == BookSource.PLEX && !it.isVirtualPlaylistAlbum && it.isDownloaded }
            downloaded.forEach { downloadController.deleteDownload(it.id) }
            if (downloaded.isNotEmpty()) {
                _messages.tryEmit("Removed downloads for ${artist.name}")
            }
        }
    }

    fun refreshLibrary(silent: Boolean = false) {
        if (!networkMonitor.isOnline.value) {
            if (!silent) _messages.tryEmit("Offline — showing locally stored items")
            return
        }
        viewModelScope.launch {
            _isRefreshing.value = true
            val plexResult = libraryRepository.syncPlexLibrary()
            podcastRepository.refreshAllPodcasts()
            _isRefreshing.value = false
            plexResult.onFailure { err ->
                if (!silent) {
                    _messages.tryEmit("Sync failed: ${err.message ?: "Unable to reach Plex"}")
                }
            }
        }
    }

    fun startPlexSignIn() {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to sign in to Plex")
            return
        }
        pinPollJob?.cancel()
        pinPollJob = viewModelScope.launch {
            _plexAuth.value = PlexAuthDialogState(
                isAuthenticating = true,
                statusMessage = "Creating Plex sign-in request..."
            )
            runCatching {
                val pin = plexApiClient.createPin()
                val authUrl = plexApiClient.buildAuthUrl(pin.code)
                _plexAuth.value = _plexAuth.value.copy(
                    statusMessage = "Complete sign-in in your browser, then return to PlexBook...",
                    authUrl = authUrl
                )
                browserLauncher.openUrl(authUrl)

                var token: String? = null
                var attempts = 0
                while (attempts < 200) { // up to 5 minutes (200 * 1.5s)
                    attempts++
                    delay(1_500L)
                    token = runCatching {
                        plexApiClient.checkPin(pin.id, pin.code)
                    }.getOrNull()
                    if (!token.isNullOrBlank()) break
                }
                val resolvedToken = token ?: throw IllegalStateException("Plex sign-in timed out")

                _plexAuth.value = _plexAuth.value.copy(
                    statusMessage = "Discovering Plex servers...",
                    authUrl = null
                )
                val servers = plexApiClient.getServers(resolvedToken)
                if (servers.isEmpty()) {
                    throw IllegalStateException("No Plex Media Servers found on this account")
                }

                val chosenServer = servers.first()
                val serverToken = chosenServer.accessToken?.takeIf { it.isNotBlank() } ?: resolvedToken
                _plexAuth.value = _plexAuth.value.copy(
                    statusMessage = "Connecting to ${chosenServer.name}..."
                )
                val serverUrl = plexApiClient.resolveReachableServerUrl(chosenServer, serverToken)
                val libraries = plexApiClient.getMusicLibraries(serverUrl, serverToken)
                if (libraries.isEmpty()) {
                    throw IllegalStateException("No music or audiobook libraries found on ${chosenServer.name}")
                }

                val defaultSelected = libraries
                    .filter { it.title.contains("audio", ignoreCase = true) || it.title.contains("book", ignoreCase = true) }
                    .map { it.key }
                    .toSet()
                    .ifEmpty { setOf(libraries.first().key) }

                _plexAuth.value = PlexAuthDialogState(
                    isAuthenticating = false,
                    availableServers = servers,
                    selectedServer = chosenServer,
                    resolvedServerUrl = serverUrl,
                    pendingToken = serverToken,
                    availableLibraries = libraries,
                    selectedLibraryKeys = defaultSelected,
                    showLibraryPicker = true
                )
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _plexAuth.value = PlexAuthDialogState(
                    isAuthenticating = false,
                    error = err.message ?: "Plex sign-in failed"
                )
                _messages.tryEmit(err.message ?: "Plex sign-in failed")
            }
        }
    }

    fun reopenPlexAuthBrowser() {
        val url = _plexAuth.value.authUrl ?: return
        browserLauncher.openUrl(url)
    }

    fun selectPlexServer(server: PlexServer) {
        val token = server.accessToken?.takeIf { it.isNotBlank() }
            ?: _plexAuth.value.pendingToken
            ?: return
        viewModelScope.launch {
            _plexAuth.value = _plexAuth.value.copy(
                isAuthenticating = true,
                statusMessage = "Connecting to ${server.name}...",
                error = null
            )
            runCatching {
                val serverUrl = plexApiClient.resolveReachableServerUrl(server, token)
                val libs = plexApiClient.getMusicLibraries(serverUrl, token)
                _plexAuth.value = _plexAuth.value.copy(
                    isAuthenticating = false,
                    selectedServer = server,
                    resolvedServerUrl = serverUrl,
                    pendingToken = token,
                    availableLibraries = libs,
                    selectedLibraryKeys = libs.firstOrNull()?.key?.let { setOf(it) } ?: emptySet(),
                    showLibraryPicker = true
                )
            }.onFailure { err ->
                _plexAuth.value = _plexAuth.value.copy(
                    isAuthenticating = false,
                    error = err.message ?: "Could not reach ${server.name}"
                )
            }
        }
    }

    fun openExistingLibraryPicker() {
        if (!networkMonitor.isOnline.value) {
            _messages.tryEmit("Connect to the internet to change Plex libraries")
            return
        }
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val token = prefs.plexToken ?: return@launch
            val serverUrl = prefs.plexServerUrl ?: return@launch
            _plexAuth.value = PlexAuthDialogState(
                isAuthenticating = true,
                statusMessage = "Loading Plex libraries..."
            )
            runCatching {
                val libs = plexApiClient.getMusicLibraries(serverUrl, token)
                _plexAuth.value = PlexAuthDialogState(
                    isAuthenticating = false,
                    resolvedServerUrl = serverUrl,
                    pendingToken = token,
                    availableLibraries = libs,
                    selectedLibraryKeys = prefs.selectedLibraryKeys.ifEmpty {
                        libs.firstOrNull()?.key?.let { setOf(it) } ?: emptySet()
                    },
                    showLibraryPicker = true
                )
            }.onFailure { err ->
                _plexAuth.value = PlexAuthDialogState()
                _messages.tryEmit("Failed to load libraries: ${err.message ?: "Unknown error"}")
            }
        }
    }

    fun toggleLibrarySelection(key: String) {
        val current = _plexAuth.value.selectedLibraryKeys
        val updated = if (key in current) current - key else current + key
        _plexAuth.value = _plexAuth.value.copy(selectedLibraryKeys = updated)
    }

    fun confirmPlexLibrarySelection() {
        val auth = _plexAuth.value
        val token = auth.pendingToken ?: return
        val serverUrl = auth.resolvedServerUrl ?: return
        val selectedKeys = auth.selectedLibraryKeys
        if (selectedKeys.isEmpty()) return

        viewModelScope.launch {
            val existingPrefs = preferencesRepository.preferences.first()
            val serverName = auth.selectedServer?.name ?: existingPrefs.plexServerName ?: "Plex Server"
            preferencesRepository.savePlexConnection(
                token = token,
                serverName = serverName,
                serverUrl = serverUrl,
                selectedLibraryKeys = selectedKeys
            )
            _plexAuth.value = PlexAuthDialogState()
            _messages.tryEmit("Connected to $serverName")
            refreshLibrary(silent = false)
        }
    }

    fun dismissPlexAuth() {
        pinPollJob?.cancel()
        _plexAuth.value = PlexAuthDialogState()
    }

    fun importLocalFiles(
        uris: List<String>,
        importType: LocalImportType = LocalImportType.AUDIOBOOK
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            runCatching { localFileImporter.importFiles(uris, importType) }
                .onSuccess { count ->
                    val msg = when (importType) {
                        LocalImportType.MUSIC ->
                            if (count == 1) "Imported 1 local music track"
                            else "Imported $count local music tracks"
                        LocalImportType.AUDIOBOOK ->
                            if (count == 1) "Imported 1 local audiobook"
                            else "Imported $count local audiobooks"
                    }
                    _messages.tryEmit(msg)
                }
                .onFailure { err ->
                    _messages.tryEmit("Import failed: ${err.message ?: "Unknown error"}")
                }
        }
    }

    fun importLocalFolder(
        treeUri: String?,
        importType: LocalImportType = LocalImportType.AUDIOBOOK
    ) {
        if (treeUri.isNullOrBlank()) return
        viewModelScope.launch {
            runCatching { localFileImporter.importFolder(treeUri, importType) }
                .onSuccess { book ->
                    if (book != null) {
                        val label = if (importType == LocalImportType.MUSIC) {
                            "Imported album \"${book.title}\""
                        } else {
                            "Imported \"${book.title}\""
                        }
                        _messages.tryEmit(label)
                    } else {
                        _messages.tryEmit("No supported audio files found in folder")
                    }
                }
                .onFailure { err ->
                    _messages.tryEmit("Folder import failed: ${err.message ?: "Unknown error"}")
                }
        }
    }

    override fun onCleared() {
        pinPollJob?.cancel()
        super.onCleared()
    }
}

internal fun groupAlbumsByArtist(albums: List<BookWithProgress>): List<ArtistGroup> {
    return albums
        .groupBy { item ->
            item.book.author.trim().ifBlank { "Unknown Artist" }.lowercase()
        }
        .values
        .map { artistAlbums ->
            val sortedAlbums = artistAlbums.sortedBy { it.book.sortTitle }
            val displayName = sortedAlbums
                .firstNotNullOfOrNull { it.book.author.trim().takeIf { a -> a.isNotBlank() } }
                ?: "Unknown Artist"
            val thumb = sortedAlbums.firstNotNullOfOrNull { it.book.displayArtwork }
            ArtistGroup(
                name = displayName,
                sortName = SortKey.compute(displayName),
                albumCount = sortedAlbums.size,
                thumbUrl = thumb,
                albums = sortedAlbums
            )
        }
        .sortedBy { it.sortName }
}

/**
 * Sorts podcast shows so podcasts with the most recently downloaded episodes appear first.
 * Tie-breakers preserve newest downloaded episode publication date, then newest active episode,
 * then alphabetical title.
 */
internal fun sortPodcastsByMostRecentlyDownloaded(
    podcasts: List<BookWithProgress>,
    tileMetaByBookId: Map<String, PodcastTileMeta>
): List<BookWithProgress> {
    return podcasts.sortedWith(
        compareByDescending<BookWithProgress> { item ->
            val meta = tileMetaByBookId[item.book.id]
            val hasDownload = (meta?.downloadedCount ?: 0) > 0 || item.book.isDownloaded
            if (hasDownload) 1 else 0
        }
            .thenByDescending { item ->
                tileMetaByBookId[item.book.id]?.lastDownloadedAt ?: 0L
            }
            .thenByDescending { item ->
                tileMetaByBookId[item.book.id]?.latestDownloadedPublishedAt ?: 0L
            }
            .thenByDescending { item ->
                tileMetaByBookId[item.book.id]?.latestActivePublishedAt ?: 0L
            }
            .thenBy { it.book.sortTitle }
    )
}

/**
 * Resolves up to [maxCount] (default 4) thumbnails for the Home page "Podcasts" tile
 * from the Podcast "Now Playing" playlist order, falling back to sorted podcast shows
 * when the queue is empty.
 */
internal fun buildPodcastHomeThumbnails(
    nowPlaying: List<PodcastNowPlayingItem>,
    podcasts: List<BookWithProgress>,
    maxCount: Int = 4
): List<String> {
    val queueArts = nowPlaying
        .take(maxCount)
        .mapNotNull { it.displayArtwork }
    if (queueArts.isNotEmpty()) {
        return if (queueArts.distinct().size == 1) {
            listOf(queueArts.first())
        } else {
            queueArts
        }
    }
    return podcasts
        .mapNotNull { it.book.displayArtwork }
        .distinct()
        .take(maxCount)
}

/**
 * Resolves up to [maxCount] (default 4) thumbnails for the Home page "Music" tile
 * from the next 4 upcoming tracks in the active/last-played Music "Now Playing" list.
 * When all upcoming tracks belong to a single album (1 distinct cover) or no tracks are
 * loaded yet, pairs the active music item with up to 3 additional recently played /
 * available music items so the collage stays rich.
 */
internal fun buildMusicHomeThumbnails(
    activeMusicBook: Book?,
    upcomingTracks: List<Track>,
    musicItems: List<BookWithProgress>,
    maxCount: Int = 4
): List<String> {
    val upcomingTrackArts = upcomingTracks
        .take(maxCount)
        .mapNotNull { track ->
            track.thumbUrl?.takeIf { it.isNotBlank() } ?: activeMusicBook?.displayArtwork
        }
    if (upcomingTrackArts.distinct().size >= 2) {
        return upcomingTrackArts
    }

    val orderedFallback = buildList {
        activeMusicBook?.displayArtwork?.let { add(it) }
        musicItems
            .sortedWith(
                compareByDescending<BookWithProgress> { it.position?.updatedAt ?: 0L }
                    .thenByDescending { it.book.addedAt }
                    .thenBy { it.book.sortTitle }
            )
            .forEach { item ->
                item.book.displayArtwork?.let { add(it) }
            }
    }
    return orderedFallback.distinct().take(maxCount)
}
