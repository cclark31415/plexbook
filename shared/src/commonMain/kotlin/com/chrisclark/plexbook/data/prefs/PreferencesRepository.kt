package com.chrisclark.plexbook.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.chrisclark.plexbook.domain.model.AppPreferences
import com.chrisclark.plexbook.domain.model.DEFAULT_PODCAST_AUTO_DOWNLOAD
import com.chrisclark.plexbook.domain.model.DEFAULT_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.MAX_PODCAST_AUTO_DOWNLOAD
import com.chrisclark.plexbook.domain.model.MAX_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.MIN_PODCAST_AUTO_DOWNLOAD
import com.chrisclark.plexbook.domain.model.MIN_SIMULTANEOUS_DOWNLOADS
import com.chrisclark.plexbook.domain.model.MusicViewMode
import com.chrisclark.plexbook.domain.model.ProgressScope
import com.chrisclark.plexbook.domain.model.SavedAppRoute
import com.chrisclark.plexbook.domain.model.SourceFilter
import com.chrisclark.plexbook.domain.model.ThemeMode
import com.chrisclark.plexbook.domain.model.TimeDisplayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.random.Random

const val DATASTORE_FILE_NAME = "plexbook.preferences_pb"

class PreferencesRepository(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SPECTRUM_ENABLED = booleanPreferencesKey("spectrum_enabled")
        val PROGRESS_SCOPE = stringPreferencesKey("progress_scope")
        val TIME_DISPLAY_MODE = stringPreferencesKey("time_display_mode")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val SOURCE_FILTER = stringPreferencesKey("source_filter")
        val CONTENT_FILTER = stringPreferencesKey("content_filter")
        val MUSIC_VIEW_MODE = stringPreferencesKey("music_view_mode")
        val PLEX_CLIENT_ID = stringPreferencesKey("plex_client_id")
        val PLEX_TOKEN = stringPreferencesKey("plex_token")
        val PLEX_SERVER_NAME = stringPreferencesKey("plex_server_name")
        val PLEX_SERVER_URL = stringPreferencesKey("plex_server_url")
        val SELECTED_LIBRARY_KEYS = stringSetPreferencesKey("selected_library_keys")
        val LAST_PLAYED_BOOK_ID = stringPreferencesKey("last_played_book_id")
        val LAST_PLAYED_AUDIOBOOK_ID = stringPreferencesKey("last_played_audiobook_id")
        val LAST_PLAYED_MUSIC_ID = stringPreferencesKey("last_played_music_id")
        val LAST_PLAYED_PODCAST_ID = stringPreferencesKey("last_played_podcast_id")
        val LAST_APP_ROUTE = stringPreferencesKey("last_app_route")
        val LAST_SELECTED_ARTIST_NAME = stringPreferencesKey("last_selected_artist_name")
        val LAST_SELECTED_PODCAST_ID = stringPreferencesKey("last_selected_podcast_id")
        val LAST_SHOW_PODCAST_NOW_PLAYING = booleanPreferencesKey("last_show_podcast_now_playing")
        val MAX_SIMULTANEOUS_DOWNLOADS_KEY = intPreferencesKey("max_simultaneous_downloads")
        val BACKGROUND_DOWNLOADS_ENABLED = booleanPreferencesKey("background_downloads_enabled")
        val DOWNLOAD_ON_WIFI_ONLY = booleanPreferencesKey("download_on_wifi_only")
        val PODCAST_AUTO_DOWNLOAD_ENABLED = booleanPreferencesKey("podcast_auto_download_enabled")
        val PODCAST_AUTO_DOWNLOAD_COUNT = intPreferencesKey("podcast_auto_download_count")
        val PODCAST_AUTO_ARCHIVE_FINISHED = booleanPreferencesKey("podcast_auto_archive_finished")
        val PODCAST_AUTO_DELETE_FINISHED = booleanPreferencesKey("podcast_auto_delete_finished")
    }

    val preferences: Flow<AppPreferences> = dataStore.data.map { prefs ->
        AppPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            spectrumEnabled = prefs[Keys.SPECTRUM_ENABLED] ?: false,
            progressScope = prefs[Keys.PROGRESS_SCOPE]?.let { runCatching { ProgressScope.valueOf(it) }.getOrNull() }
                ?: ProgressScope.CURRENT_CHAPTER,
            timeDisplayMode = prefs[Keys.TIME_DISPLAY_MODE]?.let { runCatching { TimeDisplayMode.valueOf(it) }.getOrNull() }
                ?: TimeDisplayMode.TOTAL,
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.25f, 3.0f),
            sourceFilter = prefs[Keys.SOURCE_FILTER]?.let { runCatching { SourceFilter.valueOf(it) }.getOrNull() }
                ?: SourceFilter.ALL,
            contentFilter = prefs[Keys.CONTENT_FILTER]?.let { runCatching { LibraryContentFilter.valueOf(it) }.getOrNull() }
                ?: LibraryContentFilter.ALL,
            musicViewMode = prefs[Keys.MUSIC_VIEW_MODE]?.let { runCatching { MusicViewMode.valueOf(it) }.getOrNull() }
                ?: MusicViewMode.ALBUMS,
            plexClientId = prefs[Keys.PLEX_CLIENT_ID] ?: "",
            plexToken = prefs[Keys.PLEX_TOKEN],
            plexServerName = prefs[Keys.PLEX_SERVER_NAME],
            plexServerUrl = prefs[Keys.PLEX_SERVER_URL],
            selectedLibraryKeys = prefs[Keys.SELECTED_LIBRARY_KEYS] ?: emptySet(),
            lastPlayedBookId = prefs[Keys.LAST_PLAYED_BOOK_ID],
            lastPlayedAudiobookId = prefs[Keys.LAST_PLAYED_AUDIOBOOK_ID],
            lastPlayedMusicId = prefs[Keys.LAST_PLAYED_MUSIC_ID],
            lastPlayedPodcastId = prefs[Keys.LAST_PLAYED_PODCAST_ID],
            lastAppRoute = prefs[Keys.LAST_APP_ROUTE]
                ?.let { runCatching { SavedAppRoute.valueOf(it) }.getOrNull() }
                ?: SavedAppRoute.LIBRARY,
            lastSelectedArtistName = prefs[Keys.LAST_SELECTED_ARTIST_NAME],
            lastSelectedPodcastId = prefs[Keys.LAST_SELECTED_PODCAST_ID],
            lastShowPodcastNowPlaying = prefs[Keys.LAST_SHOW_PODCAST_NOW_PLAYING] ?: false,
            maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS_DOWNLOADS_KEY]
                ?: DEFAULT_SIMULTANEOUS_DOWNLOADS)
                .coerceIn(MIN_SIMULTANEOUS_DOWNLOADS, MAX_SIMULTANEOUS_DOWNLOADS),
            backgroundDownloadsEnabled = prefs[Keys.BACKGROUND_DOWNLOADS_ENABLED] ?: true,
            downloadOnWifiOnly = prefs[Keys.DOWNLOAD_ON_WIFI_ONLY] ?: false,
            podcastAutoDownloadEnabled = prefs[Keys.PODCAST_AUTO_DOWNLOAD_ENABLED] ?: true,
            podcastAutoDownloadCount = (prefs[Keys.PODCAST_AUTO_DOWNLOAD_COUNT]
                ?: DEFAULT_PODCAST_AUTO_DOWNLOAD)
                .coerceIn(MIN_PODCAST_AUTO_DOWNLOAD, MAX_PODCAST_AUTO_DOWNLOAD),
            podcastAutoArchiveFinished = prefs[Keys.PODCAST_AUTO_ARCHIVE_FINISHED] ?: true,
            podcastAutoDeleteFinished = prefs[Keys.PODCAST_AUTO_DELETE_FINISHED] ?: true
        )
    }

    suspend fun getOrCreateClientId(): String {
        val existing = dataStore.data.first()[Keys.PLEX_CLIENT_ID]
        if (!existing.isNullOrBlank()) return existing
        val generated = "plexbook-${generateRandomId()}"
        dataStore.edit { it[Keys.PLEX_CLIENT_ID] = generated }
        return generated
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setSpectrumEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SPECTRUM_ENABLED] = enabled }
    }

    suspend fun setProgressScope(scope: ProgressScope) {
        dataStore.edit { it[Keys.PROGRESS_SCOPE] = scope.name }
    }

    suspend fun setTimeDisplayMode(mode: TimeDisplayMode) {
        dataStore.edit { it[Keys.TIME_DISPLAY_MODE] = mode.name }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        val clamped = (kotlin.math.round(speed * 4f) / 4f).coerceIn(0.25f, 3.0f)
        dataStore.edit { it[Keys.PLAYBACK_SPEED] = clamped }
    }

    suspend fun setSourceFilter(filter: SourceFilter) {
        dataStore.edit { it[Keys.SOURCE_FILTER] = filter.name }
    }

    suspend fun setContentFilter(filter: LibraryContentFilter) {
        dataStore.edit { it[Keys.CONTENT_FILTER] = filter.name }
    }

    suspend fun setMusicViewMode(mode: MusicViewMode) {
        dataStore.edit { it[Keys.MUSIC_VIEW_MODE] = mode.name }
    }

    suspend fun savePlexConnection(
        token: String,
        serverName: String,
        serverUrl: String,
        selectedLibraryKeys: Set<String>
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.PLEX_TOKEN] = token
            prefs[Keys.PLEX_SERVER_NAME] = serverName
            prefs[Keys.PLEX_SERVER_URL] = serverUrl
            prefs[Keys.SELECTED_LIBRARY_KEYS] = selectedLibraryKeys
        }
    }

    suspend fun setSelectedLibraryKeys(keys: Set<String>) {
        dataStore.edit { it[Keys.SELECTED_LIBRARY_KEYS] = keys }
    }

    suspend fun clearPlexConnection() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.PLEX_TOKEN)
            prefs.remove(Keys.PLEX_SERVER_NAME)
            prefs.remove(Keys.PLEX_SERVER_URL)
            prefs.remove(Keys.SELECTED_LIBRARY_KEYS)
        }
    }

    suspend fun setLastPlayedBookId(bookId: String?) {
        dataStore.edit { prefs ->
            if (bookId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_PLAYED_BOOK_ID)
            } else {
                prefs[Keys.LAST_PLAYED_BOOK_ID] = bookId
            }
        }
    }

    suspend fun setLastPlayedAudiobookId(bookId: String?) {
        dataStore.edit { prefs ->
            if (bookId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_PLAYED_AUDIOBOOK_ID)
            } else {
                prefs[Keys.LAST_PLAYED_AUDIOBOOK_ID] = bookId
            }
        }
    }

    suspend fun setLastPlayedMusicId(bookId: String?) {
        dataStore.edit { prefs ->
            if (bookId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_PLAYED_MUSIC_ID)
            } else {
                prefs[Keys.LAST_PLAYED_MUSIC_ID] = bookId
            }
        }
    }

    suspend fun setLastPlayedPodcastId(bookId: String?) {
        dataStore.edit { prefs ->
            if (bookId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_PLAYED_PODCAST_ID)
            } else {
                prefs[Keys.LAST_PLAYED_PODCAST_ID] = bookId
            }
        }
    }

    suspend fun setLastAppRoute(route: SavedAppRoute) {
        dataStore.edit { it[Keys.LAST_APP_ROUTE] = route.name }
    }

    suspend fun saveLibrarySubView(
        artistName: String?,
        podcastId: String?,
        showPodcastNowPlaying: Boolean
    ) {
        dataStore.edit { prefs ->
            if (artistName.isNullOrBlank()) {
                prefs.remove(Keys.LAST_SELECTED_ARTIST_NAME)
            } else {
                prefs[Keys.LAST_SELECTED_ARTIST_NAME] = artistName
            }
            if (podcastId.isNullOrBlank()) {
                prefs.remove(Keys.LAST_SELECTED_PODCAST_ID)
            } else {
                prefs[Keys.LAST_SELECTED_PODCAST_ID] = podcastId
            }
            prefs[Keys.LAST_SHOW_PODCAST_NOW_PLAYING] = showPodcastNowPlaying
        }
    }

    suspend fun setMaxSimultaneousDownloads(count: Int) {
        val clamped = count.coerceIn(MIN_SIMULTANEOUS_DOWNLOADS, MAX_SIMULTANEOUS_DOWNLOADS)
        dataStore.edit { it[Keys.MAX_SIMULTANEOUS_DOWNLOADS_KEY] = clamped }
    }

    suspend fun setBackgroundDownloadsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_DOWNLOADS_ENABLED] = enabled }
    }

    suspend fun setDownloadOnWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.DOWNLOAD_ON_WIFI_ONLY] = enabled }
    }

    suspend fun setPodcastAutoDownloadEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PODCAST_AUTO_DOWNLOAD_ENABLED] = enabled }
    }

    suspend fun setPodcastAutoDownloadCount(count: Int) {
        val clamped = count.coerceIn(MIN_PODCAST_AUTO_DOWNLOAD, MAX_PODCAST_AUTO_DOWNLOAD)
        dataStore.edit { it[Keys.PODCAST_AUTO_DOWNLOAD_COUNT] = clamped }
    }

    suspend fun setPodcastAutoArchiveFinished(enabled: Boolean) {
        dataStore.edit { it[Keys.PODCAST_AUTO_ARCHIVE_FINISHED] = enabled }
    }

    suspend fun setPodcastAutoDeleteFinished(enabled: Boolean) {
        dataStore.edit { it[Keys.PODCAST_AUTO_DELETE_FINISHED] = enabled }
    }

    private fun generateRandomId(): String {
        val chars = "0123456789abcdef"
        return buildString(32) {
            repeat(32) { append(chars[Random.nextInt(chars.length)]) }
        }
    }
}
