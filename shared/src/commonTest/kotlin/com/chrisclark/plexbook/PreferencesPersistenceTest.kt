package com.chrisclark.plexbook

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.LibraryContentFilter
import com.chrisclark.plexbook.domain.model.MusicViewMode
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

        firstSession.setMaxSimultaneousDownloads(6)
        firstSession.setBackgroundDownloadsEnabled(false)

        val secondSession = PreferencesRepository(backingStore)
        val restored = secondSession.preferences.first()
        assertEquals(6, restored.maxSimultaneousDownloads)
        assertEquals(false, restored.backgroundDownloadsEnabled)

        // Verify out-of-range values are safely clamped to 1..6
        secondSession.setMaxSimultaneousDownloads(99)
        assertEquals(6, PreferencesRepository(backingStore).preferences.first().maxSimultaneousDownloads)
        secondSession.setMaxSimultaneousDownloads(0)
        assertEquals(1, PreferencesRepository(backingStore).preferences.first().maxSimultaneousDownloads)
    }
}
