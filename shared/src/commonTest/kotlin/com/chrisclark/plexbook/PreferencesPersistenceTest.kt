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
}
