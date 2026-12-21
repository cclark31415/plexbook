package com.chrisclark.plexbook.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PlexApiClient
import com.chrisclark.plexbook.domain.model.AppPreferences
import com.chrisclark.plexbook.domain.model.BookSource
import com.chrisclark.plexbook.domain.model.BookWithProgress
import com.chrisclark.plexbook.domain.model.DownloadProgress
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.PlexLibrarySection
import com.chrisclark.plexbook.domain.model.PlexServer
import com.chrisclark.plexbook.domain.model.SourceFilter
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.ExternalBrowserLauncher
import com.chrisclark.plexbook.platform.LocalFileImporter
import com.chrisclark.plexbook.platform.NetworkMonitor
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
    val totalLibraryCount: Int = 0,
    val searchQuery: String = "",
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val contentFilter: LibraryContentFilter = LibraryContentFilter.ALL,
    val showContentFilter: Boolean = false,
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val downloads: Map<String, DownloadProgress> = emptyMap(),
    val preferences: AppPreferences = AppPreferences(),
    val plexAuth: PlexAuthDialogState = PlexAuthDialogState()
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val plexApiClient: PlexApiClient,
    private val preferencesRepository: PreferencesRepository,
    private val networkMonitor: NetworkMonitor,
    private val downloadController: DownloadController,
    private val browserLauncher: ExternalBrowserLauncher,
    private val localFileImporter: LocalFileImporter
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _sourceFilter = MutableStateFlow(SourceFilter.ALL)
    private val _contentFilter = MutableStateFlow(LibraryContentFilter.ALL)
    private val _isRefreshing = MutableStateFlow(false)
    private val _plexAuth = MutableStateFlow(PlexAuthDialogState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var pinPollJob: Job? = null

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(
            libraryRepository.observeAllBooks(),
            _searchQuery,
            _sourceFilter,
            _contentFilter,
            networkMonitor.isOnline
        ) { allBooks, query, sourceFilter, contentFilter, online ->
            val plexBooks = allBooks.asSequence()
                .map { it.book }
                .filter { it.source == BookSource.PLEX }
                .toList()
            val showContentFilter = plexBooks.any { it.isAudiobookLibraryItem } &&
                plexBooks.any { it.isMusicLibraryItem }
            val effectiveContentFilter = if (showContentFilter) contentFilter else LibraryContentFilter.ALL

            val filtered = allBooks.filter { item ->
                val book = item.book
                val matchesConnectivity = if (!online) {
                    book.isLocallyAvailable
                } else {
                    when (sourceFilter) {
                        SourceFilter.ALL -> true
                        SourceFilter.PLEX -> book.source == BookSource.PLEX
                        SourceFilter.LOCAL -> book.isLocallyAvailable
                    }
                }
                val matchesContentType = when (effectiveContentFilter) {
                    LibraryContentFilter.ALL -> true
                    LibraryContentFilter.AUDIOBOOKS -> book.isAudiobookLibraryItem
                    LibraryContentFilter.MUSIC -> book.isMusicLibraryItem
                }
                val q = query.trim()
                val matchesQuery = q.isEmpty() ||
                    book.title.contains(q, ignoreCase = true) ||
                    book.author.contains(q, ignoreCase = true)
                matchesConnectivity && matchesContentType && matchesQuery
            }
            FilteredLibrarySnapshot(
                books = filtered,
                totalCount = allBooks.size,
                searchQuery = query,
                sourceFilter = sourceFilter,
                contentFilter = effectiveContentFilter,
                showContentFilter = showContentFilter,
                isOnline = online
            )
        },
        _isRefreshing,
        downloadController.downloads,
        preferencesRepository.preferences,
        _plexAuth
    ) { snapshot, refreshing, downloads, prefs, auth ->
        LibraryUiState(
            books = snapshot.books,
            totalLibraryCount = snapshot.totalCount,
            searchQuery = snapshot.searchQuery,
            sourceFilter = snapshot.sourceFilter,
            contentFilter = snapshot.contentFilter,
            showContentFilter = snapshot.showContentFilter,
            isOnline = snapshot.isOnline,
            isRefreshing = refreshing,
            downloads = downloads,
            preferences = prefs,
            plexAuth = auth
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(isOnline = networkMonitor.isOnline.value)
    )

    private data class FilteredLibrarySnapshot(
        val books: List<BookWithProgress>,
        val totalCount: Int,
        val searchQuery: String,
        val sourceFilter: SourceFilter,
        val contentFilter: LibraryContentFilter,
        val showContentFilter: Boolean,
        val isOnline: Boolean
    )

    init {
        // Initial library sync if online and connected
        viewModelScope.launch {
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
        _sourceFilter.value = filter
    }

    fun updateContentFilter(filter: LibraryContentFilter) {
        _contentFilter.value = filter
    }

    fun refreshLibrary(silent: Boolean = false) {
        if (!networkMonitor.isOnline.value) {
            if (!silent) _messages.tryEmit("Offline — showing locally stored books")
            return
        }
        viewModelScope.launch {
            _isRefreshing.value = true
            val result = libraryRepository.syncPlexLibrary()
            _isRefreshing.value = false
            result.onFailure { err ->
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

    fun importLocalFiles(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            runCatching { localFileImporter.importFiles(uris) }
                .onSuccess { count ->
                    _messages.tryEmit(
                        if (count == 1) "Imported 1 local audiobook"
                        else "Imported $count local audiobooks"
                    )
                }
                .onFailure { err ->
                    _messages.tryEmit("Import failed: ${err.message ?: "Unknown error"}")
                }
        }
    }

    fun importLocalFolder(treeUri: String?) {
        if (treeUri.isNullOrBlank()) return
        viewModelScope.launch {
            runCatching { localFileImporter.importFolder(treeUri) }
                .onSuccess { book ->
                    if (book != null) {
                        _messages.tryEmit("Imported \"${book.title}\"")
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
