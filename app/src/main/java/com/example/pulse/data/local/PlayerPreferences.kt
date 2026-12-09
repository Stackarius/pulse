package com.example.pulse.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.playerDataStore: DataStore<Preferences> by preferencesDataStore(name = "pulse_player_prefs")

class PlayerPreferences(private val context: Context) {

    companion object {
        private val CROSSFADE_ENABLED_KEY = booleanPreferencesKey("crossfade_enabled")
        private val CROSSFADE_SECONDS_KEY = intPreferencesKey("crossfade_seconds")
        private val LIBRARY_SORT_KEY = stringPreferencesKey("library_sort_order")

        // Library Filter & Folder Blacklist
        private val MIN_DURATION_SECONDS_KEY = intPreferencesKey("min_track_duration_seconds")
        private val BLACKLISTED_FOLDERS_KEY = stringSetPreferencesKey("blacklisted_folders")

        // Playback Resume
        private val RESUME_PLAYBACK_ENABLED_KEY = booleanPreferencesKey("resume_playback_enabled")
        private val LAST_PLAYED_TRACK_ID_KEY = longPreferencesKey("last_played_track_id")
        private val LAST_PLAYED_POSITION_MS_KEY = longPreferencesKey("last_played_position_ms")
        private val LAST_QUEUE_TRACK_IDS_KEY = stringPreferencesKey("last_queue_track_ids")
        private val TRACK_RESUME_POSITIONS_KEY = stringPreferencesKey("track_resume_positions")

        // Audio Consistency
        private val VOLUME_NORMALIZATION_ENABLED_KEY = booleanPreferencesKey("volume_normalization_enabled")
    }

    val isCrossfadeEnabled: Flow<Boolean> = context.playerDataStore.data
        .map { prefs -> prefs[CROSSFADE_ENABLED_KEY] ?: false }

    val crossfadeSeconds: Flow<Int> = context.playerDataStore.data
        .map { prefs -> (prefs[CROSSFADE_SECONDS_KEY] ?: 4).coerceIn(1, 12) }

    val librarySortOrder: Flow<String> = context.playerDataStore.data
        .map { prefs -> prefs[LIBRARY_SORT_KEY] ?: "TITLE" }

    val minTrackDurationSeconds: Flow<Int> = context.playerDataStore.data
        .map { prefs -> (prefs[MIN_DURATION_SECONDS_KEY] ?: 0).coerceAtLeast(0) }

    val blacklistedFolders: Flow<Set<String>> = context.playerDataStore.data
        .map { prefs -> prefs[BLACKLISTED_FOLDERS_KEY] ?: emptySet() }

    val isResumePlaybackEnabled: Flow<Boolean> = context.playerDataStore.data
        .map { prefs -> prefs[RESUME_PLAYBACK_ENABLED_KEY] ?: true }

    val lastPlayedTrackId: Flow<Long> = context.playerDataStore.data
        .map { prefs -> prefs[LAST_PLAYED_TRACK_ID_KEY] ?: -1L }

    val lastPlayedPositionMs: Flow<Long> = context.playerDataStore.data
        .map { prefs -> (prefs[LAST_PLAYED_POSITION_MS_KEY] ?: 0L).coerceAtLeast(0L) }

    val lastQueueTrackIds: Flow<List<Long>> = context.playerDataStore.data
        .map { prefs ->
            prefs[LAST_QUEUE_TRACK_IDS_KEY]
                ?.split(',')
                ?.mapNotNull { it.toLongOrNull() }
                .orEmpty()
        }

    val trackResumePositions: Flow<Map<Long, Long>> = context.playerDataStore.data
        .map { prefs -> parseResumePositions(prefs[TRACK_RESUME_POSITIONS_KEY]) }

    val isVolumeNormalizationEnabled: Flow<Boolean> = context.playerDataStore.data
        .map { prefs -> prefs[VOLUME_NORMALIZATION_ENABLED_KEY] ?: false }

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

    suspend fun setMinTrackDurationSeconds(seconds: Int) {
        context.playerDataStore.edit { prefs ->
            prefs[MIN_DURATION_SECONDS_KEY] = seconds.coerceAtLeast(0)
        }
    }

    suspend fun setBlacklistedFolders(folders: Set<String>) {
        context.playerDataStore.edit { prefs ->
            prefs[BLACKLISTED_FOLDERS_KEY] = folders
        }
    }

    suspend fun toggleBlacklistedFolder(folderPath: String) {
        context.playerDataStore.edit { prefs ->
            val current = prefs[BLACKLISTED_FOLDERS_KEY] ?: emptySet()
            prefs[BLACKLISTED_FOLDERS_KEY] = if (folderPath in current) {
                current - folderPath
            } else {
                current + folderPath
            }
        }
    }

    suspend fun clearBlacklistedFolders() {
        context.playerDataStore.edit { prefs ->
            prefs[BLACKLISTED_FOLDERS_KEY] = emptySet()
        }
    }

    suspend fun setResumePlaybackEnabled(enabled: Boolean) {
        context.playerDataStore.edit { prefs ->
            prefs[RESUME_PLAYBACK_ENABLED_KEY] = enabled
        }
    }

    suspend fun saveLastSession(trackId: Long, positionMs: Long, queueTrackIds: List<Long>) {
        context.playerDataStore.edit { prefs ->
            prefs[LAST_PLAYED_TRACK_ID_KEY] = trackId
            prefs[LAST_PLAYED_POSITION_MS_KEY] = positionMs.coerceAtLeast(0L)
            if (queueTrackIds.isNotEmpty()) {
                prefs[LAST_QUEUE_TRACK_IDS_KEY] = queueTrackIds.take(150).joinToString(",")
            }
        }
    }

    suspend fun saveTrackResumePosition(trackId: Long, positionMs: Long, durationMs: Long) {
        context.playerDataStore.edit { prefs ->
            val existing = parseResumePositions(prefs[TRACK_RESUME_POSITIONS_KEY]).toMutableMap()
            val nearStartOrEnd = positionMs < 5_000L || (durationMs > 10_000L && positionMs >= durationMs - 5_000L)
            if (nearStartOrEnd) {
                existing.remove(trackId)
            } else {
                existing.remove(trackId)
                existing[trackId] = positionMs
                while (existing.size > 60) {
                    val oldestKey = existing.keys.firstOrNull() ?: break
                    existing.remove(oldestKey)
                }
            }
            prefs[TRACK_RESUME_POSITIONS_KEY] = serializeResumePositions(existing)
        }
    }

    suspend fun clearTrackResumePosition(trackId: Long) {
        context.playerDataStore.edit { prefs ->
            val existing = parseResumePositions(prefs[TRACK_RESUME_POSITIONS_KEY]).toMutableMap()
            if (existing.remove(trackId) != null) {
                prefs[TRACK_RESUME_POSITIONS_KEY] = serializeResumePositions(existing)
            }
        }
    }

    suspend fun setVolumeNormalizationEnabled(enabled: Boolean) {
        context.playerDataStore.edit { prefs ->
            prefs[VOLUME_NORMALIZATION_ENABLED_KEY] = enabled
        }
    }

    private fun parseResumePositions(raw: String?): Map<Long, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<Long, Long>()
        raw.split(';').forEach { entry ->
            val parts = entry.split(':')
            if (parts.size == 2) {
                val id = parts[0].toLongOrNull()
                val pos = parts[1].toLongOrNull()
                if (id != null && pos != null && pos > 0L) {
                    result[id] = pos
                }
            }
        }
        return result
    }

    private fun serializeResumePositions(map: Map<Long, Long>): String {
        return map.entries.joinToString(";") { "${it.key}:${it.value}" }
    }
}
