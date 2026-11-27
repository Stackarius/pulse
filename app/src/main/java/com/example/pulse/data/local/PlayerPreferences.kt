package com.example.pulse.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.playerDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulse_player_prefs")

class PlayerPreferences(private val context: Context) {

    companion object {
        private val CROSSFADE_ENABLED_KEY = booleanPreferencesKey("crossfade_enabled")
        private val CROSSFADE_SECONDS_KEY = intPreferencesKey("crossfade_seconds")
        private val LIBRARY_SORT_KEY = stringPreferencesKey("library_sort_order")
    }

    val isCrossfadeEnabled: Flow<Boolean> = context.playerDataStore.data
        .map { prefs -> prefs[CROSSFADE_ENABLED_KEY] ?: false }

    val crossfadeSeconds: Flow<Int> = context.playerDataStore.data
        .map { prefs -> (prefs[CROSSFADE_SECONDS_KEY] ?: 4).coerceIn(1, 12) }

    val librarySortOrder: Flow<String> = context.playerDataStore.data
        .map { prefs -> prefs[LIBRARY_SORT_KEY] ?: "TITLE" }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        context.playerDataStore.edit { prefs ->
            prefs[CROSSFADE_ENABLED_KEY] = enabled
        }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.playerDataStore.edit { prefs ->
            prefs[CROSSFADE_SECONDS_KEY] = seconds.coerceIn(1, 12)
        }
    }

    suspend fun setLibrarySortOrder(sortKey: String) {
        context.playerDataStore.edit { prefs ->
            prefs[LIBRARY_SORT_KEY] = sortKey
        }
    }
}
