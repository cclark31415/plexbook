package com.chrisclark.plexbook

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.MusicViewMode
import com.chrisclark.plexbook.domain.model.SavedAppRoute
import com.chrisclark.plexbook.domain.model.SourceFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PreferencesPersistenceTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Test
    fun sourceAndContentFiltersPersistAcrossRepositoryInstances() = runTest {
        val backingStore = InMemoryPreferencesDataStore()
        val firstSession = PreferencesRepository(backingStore)

        assertEquals(SourceFilter.ALL, firstSession.preferences.first().sourceFilter)
        assertEquals(LibraryContentFilter.ALL, firstSession.preferences.first().contentFilter)
        assertEquals(MusicViewMode.ALBUMS, firstSession.preferences.first().musicViewMode)

        firstSession.setSourceFilter(SourceFilter.LOCAL)
        firstSession.setContentFilter(LibraryContentFilter.MUSIC)
        firstSession.setMusicViewMode(MusicViewMode.PLAYLISTS)

        val secondSession = PreferencesRepository(backingStore)
        val restored = secondSession.preferences.first()
        assertEquals(SourceFilter.LOCAL, restored.sourceFilter)
        assertEquals(LibraryContentFilter.MUSIC, restored.contentFilter)
        assertEquals(MusicViewMode.PLAYLISTS, restored.musicViewMode)

        secondSession.setMusicViewMode(MusicViewMode.ARTISTS)
        assertEquals(MusicViewMode.ARTISTS, PreferencesRepository(backingStore).preferences.first().musicViewMode)
    }

    @Test
    fun lastPlayedBookIdPersistsAndClearsAcrossRepositoryInstances() = runTest {
        val backingStore = InMemoryPreferencesDataStore()
        val firstSession = PreferencesRepository(backingStore)

        assertNull(firstSession.preferences.first().lastPlayedBookId)

        firstSession.setLastPlayedBookId("plex-12345")

        val secondSession = PreferencesRepository(backingStore)
        assertEquals("plex-12345", secondSession.preferences.first().lastPlayedBookId)

        secondSession.setLastPlayedBookId(null)
        assertNull(secondSession.preferences.first().lastPlayedBookId)
    }

    @Test
    fun lastPlayedAudiobookAndMusicIdsPersistIndependently() = runTest {
        val backingStore = InMemoryPreferencesDataStore()
        val firstSession = PreferencesRepository(backingStore)

        firstSession.setLastPlayedAudiobookId("plex-book-1")
        firstSession.setLastPlayedMusicId("plex-album-9")

        val secondSession = PreferencesRepository(backingStore)
        val restored = secondSession.preferences.first()
        assertEquals("plex-book-1", restored.lastPlayedAudiobookId)
        assertEquals("plex-album-9", restored.lastPlayedMusicId)

        secondSession.setLastPlayedMusicId("plex-playlist-42")
        val thirdRestored = PreferencesRepository(backingStore).preferences.first()
        assertEquals("plex-book-1", thirdRestored.lastPlayedAudiobookId)
        assertEquals("plex-playlist-42", thirdRestored.lastPlayedMusicId)
    }

    @Test
    fun downloadConcurrencyAndBackgroundSettingsPersistAndClamp() = runTest {
        val backingStore = InMemoryPreferencesDataStore()
        val firstSession = PreferencesRepository(backingStore)

        val defaults = firstSession.preferences.first()
        assertEquals(3, defaults.maxSimultaneousDownloads)
        assertEquals(true, defaults.backgroundDownloadsEnabled)
        assertEquals(false, defaults.downloadOnWifiOnly)

        firstSession.setMaxSimultaneousDownloads(2)
        firstSession.setBackgroundDownloadsEnabled(false)
        firstSession.setDownloadOnWifiOnly(true)

        val secondSession = PreferencesRepository(backingStore)
        val restored = secondSession.preferences.first()
        assertEquals(2, restored.maxSimultaneousDownloads)
        assertEquals(false, restored.backgroundDownloadsEnabled)
        assertEquals(true, restored.downloadOnWifiOnly)

        // Verify out-of-range values are safely clamped to 1..3
        secondSession.setMaxSimultaneousDownloads(99)
        assertEquals(3, PreferencesRepository(backingStore).preferences.first().maxSimultaneousDownloads)
        secondSession.setMaxSimultaneousDownloads(0)
        assertEquals(1, PreferencesRepository(backingStore).preferences.first().maxSimultaneousDownloads)
    }

    @Test
    fun podcastAutoDownloadArchiveAndDeleteSettingsPersistAndClamp() = runTest {
        val backingStore = InMemoryPreferencesDataStore()
        val firstSession = PreferencesRepository(backingStore)

        val defaults = firstSession.preferences.first()
        assertEquals(true, defaults.podcastAutoDownloadEnabled)
        assertEquals(2, defaults.podcastAutoDownloadCount)
        assertEquals(true, defaults.podcastAutoArchiveFinished)
        assertEquals(true, defaults.podcastAutoDeleteFinished)

        firstSession.setPodcastAutoDownloadEnabled(false)
        firstSession.setPodcastAutoDownloadCount(5)
        firstSession.setPodcastAutoArchiveFinished(false)
        firstSession.setPodcastAutoDeleteFinished(false)
        firstSession.setLastPlayedPodcastId("podcast-abc123")

        val restored = PreferencesRepository(backingStore).preferences.first()
        assertEquals(false, restored.podcastAutoDownloadEnabled)
        assertEquals(5, restored.podcastAutoDownloadCount)
        assertEquals(false, restored.podcastAutoArchiveFinished)
        assertEquals(false, restored.podcastAutoDeleteFinished)
        assertEquals("podcast-abc123", restored.lastPlayedPodcastId)

        // Verify out-of-range auto-download count is clamped to 1..5
        firstSession.setPodcastAutoDownloadCount(10)
        assertEquals(5, PreferencesRepository(backingStore).preferences.first().podcastAutoDownloadCount)
        firstSession.setPodcastAutoDownloadCount(0)
        assertEquals(1, PreferencesRepository(backingStore).preferences.first().podcastAutoDownloadCount)
    }

    @Test
    fun activeRouteAndLibrarySubViewsPersistAcrossAppRestarts() = runTest {
        val backingStore = InMemoryPreferencesDataStore()
        val firstSession = PreferencesRepository(backingStore)

        // Default startup is Home (LIBRARY + ALL)
        val defaults = firstSession.preferences.first()
        assertEquals(SavedAppRoute.LIBRARY, defaults.lastAppRoute)
        assertEquals(LibraryContentFilter.ALL, defaults.contentFilter)
        assertNull(defaults.lastSelectedArtistName)
        assertNull(defaults.lastSelectedPodcastId)
        assertEquals(false, defaults.lastShowPodcastNowPlaying)

        // User navigates to Podcasts -> Now Playing
        firstSession.setContentFilter(LibraryContentFilter.PODCASTS)
        firstSession.setLastAppRoute(SavedAppRoute.LIBRARY)
        firstSession.saveLibrarySubView(
            artistName = null,
            podcastId = null,
            showPodcastNowPlaying = true
        )

        val secondRestored = PreferencesRepository(backingStore).preferences.first()
        assertEquals(SavedAppRoute.LIBRARY, secondRestored.lastAppRoute)
        assertEquals(LibraryContentFilter.PODCASTS, secondRestored.contentFilter)
        assertEquals(true, secondRestored.lastShowPodcastNowPlaying)
        assertNull(secondRestored.lastSelectedPodcastId)

        // User opens a specific Podcast show, then switches to Music -> Artist detail
        firstSession.saveLibrarySubView(
            artistName = null,
            podcastId = "podcast-abc",
            showPodcastNowPlaying = false
        )
        assertEquals("podcast-abc", PreferencesRepository(backingStore).preferences.first().lastSelectedPodcastId)

        firstSession.setContentFilter(LibraryContentFilter.MUSIC)
        firstSession.setMusicViewMode(MusicViewMode.ARTISTS)
        firstSession.saveLibrarySubView(
            artistName = "Daft Punk",
            podcastId = null,
            showPodcastNowPlaying = false
        )
        firstSession.setLastAppRoute(SavedAppRoute.PLAYER)

        val thirdRestored = PreferencesRepository(backingStore).preferences.first()
        assertEquals(SavedAppRoute.PLAYER, thirdRestored.lastAppRoute)
        assertEquals(LibraryContentFilter.MUSIC, thirdRestored.contentFilter)
        assertEquals(MusicViewMode.ARTISTS, thirdRestored.musicViewMode)
        assertEquals("Daft Punk", thirdRestored.lastSelectedArtistName)
        assertNull(thirdRestored.lastSelectedPodcastId)
        assertEquals(false, thirdRestored.lastShowPodcastNowPlaying)
    }
}
