package com.chrisclark.plexbook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PlexApiClient
import com.chrisclark.plexbook.domain.model.AppPreferences
import com.chrisclark.plexbook.domain.model.GitHubRelease
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.ThemeMode
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.platform.ExternalBrowserLauncher
import com.chrisclark.plexbook.platform.NetworkMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PreferencesUiState(
    val preferences: AppPreferences = AppPreferences(),
    val isOnline: Boolean = true,
    val isCheckingUpdate: Boolean = false,
    val latestRelease: GitHubRelease? = null,
    val updateStatusMessage: String? = null
)

class PreferencesViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val libraryRepository: LibraryRepository,
    private val podcastRepository: PodcastRepository,
    private val plexApiClient: PlexApiClient,
    private val networkMonitor: NetworkMonitor,
    private val browserLauncher: ExternalBrowserLauncher
) : ViewModel() {

    private val _isCheckingUpdate = MutableStateFlow(false)
    private val _latestRelease = MutableStateFlow<GitHubRelease?>(null)
    private val _updateStatusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<PreferencesUiState> = combine(
        preferencesRepository.preferences,
        networkMonitor.isOnline,
        _isCheckingUpdate,
        _latestRelease,
        _updateStatusMessage
    ) { prefs, online, checking, release, statusMsg ->
        PreferencesUiState(
            preferences = prefs,
            isOnline = online,
            isCheckingUpdate = checking,
            latestRelease = release,
            updateStatusMessage = statusMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PreferencesUiState(isOnline = networkMonitor.isOnline.value)
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setSpectrumEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setSpectrumEnabled(enabled) }
    }

    fun setProgressScope(scope: ProgressScope) {
        viewModelScope.launch { preferencesRepository.setProgressScope(scope) }
    }

    fun setTimeDisplayMode(mode: TimeDisplayMode) {
        viewModelScope.launch { preferencesRepository.setTimeDisplayMode(mode) }
    }

    fun setMaxSimultaneousDownloads(count: Int) {
        viewModelScope.launch { preferencesRepository.setMaxSimultaneousDownloads(count) }
    }

    fun setBackgroundDownloadsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackgroundDownloadsEnabled(enabled) }
    }

    fun setDownloadOnWifiOnly(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDownloadOnWifiOnly(enabled) }
    }

    fun setPodcastAutoDownloadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPodcastAutoDownloadEnabled(enabled)
            if (enabled) {
                podcastRepository.applyAutoDownloadsForAllPodcasts()
            }
        }
    }

    fun setPodcastAutoDownloadCount(count: Int) {
        viewModelScope.launch {
            preferencesRepository.setPodcastAutoDownloadCount(count)
            podcastRepository.applyAutoDownloadsForAllPodcasts()
        }
    }

    fun setPodcastAutoArchiveFinished(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPodcastAutoArchiveFinished(enabled) }
    }

    fun setPodcastAutoDeleteFinished(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPodcastAutoDeleteFinished(enabled) }
    }

    fun disconnectPlex() {
        viewModelScope.launch {
            libraryRepository.disconnectPlex()
        }
    }

    fun openGitHubIssues() {
        browserLauncher.openUrl(PlexApiClient.GITHUB_ISSUES_URL)
    }

    fun openReleaseUrl(url: String) {
        browserLauncher.openUrl(url)
    }

    fun checkForUpdates(currentVersion: String = "2.4.2") {
        if (!networkMonitor.isOnline.value) {
            _updateStatusMessage.value = "Offline — update check skipped"
            return
        }
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            _updateStatusMessage.value = null
            val release = plexApiClient.fetchLatestGitHubRelease()
            _isCheckingUpdate.value = false
            if (release == null) {
                _updateStatusMessage.value = "Could not check GitHub Releases right now"
            } else {
                _latestRelease.value = release
                val cleanTag = release.tagName.removePrefix("v").trim()
                _updateStatusMessage.value = if (cleanTag == currentVersion) {
                    "You are on the latest version ($currentVersion)"
                } else {
                    "Latest release available: ${release.tagName}"
                }
            }
        }
    }
}
