package com.luc4n3x.levyra.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.luc4n3x.levyra.viewmodel.LevyraUiState
import com.luc4n3x.levyra.viewmodel.homeProjection
import com.luc4n3x.levyra.viewmodel.searchProjection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModePreferencesTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val state = MutableStateFlow(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
    }

    @Test
    fun preferencesSnapshotLocalModeDefaultsToFalse() {
        assertFalse(LevyraPreferencesSnapshot().localMode)
        assertFalse(LevyraUiState().localMode)
    }

    @Test
    fun backupRoundTripPreservesLocalModeAndDefaultsMissingFieldToFalse() {
        val enabledJson = JSONObject().putBackupLocalMode(true)
        assertTrue(backupLocalModeFromJson(enabledJson))

        val disabledJson = JSONObject().putBackupLocalMode(false)
        assertFalse(backupLocalModeFromJson(disabledJson))

        assertFalse(backupLocalModeFromJson(JSONObject()))
    }

    @Test
    fun preferencesReadWriteAndRestoreLocalMode() {
        val dataStore = InMemoryPreferencesDataStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = LevyraPreferencesStore(dataStore, scope)
            val preferences = LevyraPreferences(store)

            assertFalse(preferences.localMode())
            assertFalse(preferences.snapshot().localMode)

            preferences.setLocalMode(true)
            assertTrue(preferences.localMode())
            assertTrue(preferences.snapshot().localMode)

            runBlocking {
                preferences.restoreSnapshot(LevyraPreferencesSnapshot(localMode = false))
            }
            assertFalse(preferences.localMode())
            assertFalse(preferences.snapshot().localMode)

            runBlocking {
                preferences.restoreSnapshot(LevyraPreferencesSnapshot(localMode = true))
            }
            assertTrue(preferences.localMode())
            assertTrue(preferences.snapshot().localMode)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun screenProjectionsExposeLocalMode() {
        val defaultState = LevyraUiState()
        assertFalse(homeProjection(defaultState).localMode)
        assertFalse(searchProjection(defaultState).localMode)

        val localState = LevyraUiState().withLocalMode(true)
        assertTrue(localState.localMode)
        assertTrue(homeProjection(localState).localMode)
        assertTrue(searchProjection(localState).localMode)
    }
}
