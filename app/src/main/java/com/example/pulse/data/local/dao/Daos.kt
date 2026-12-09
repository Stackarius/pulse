package com.example.pulse.data.local.dao

import androidx.room.*
import com.example.pulse.data.local.entities.*
import kotlinx.coroutines.flow.Flow

data class ArtistStatTuple(
    val artist: String,
    val totalPlays: Int,
    val trackCount: Int
)

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title ASC")
    fun getAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getTrackById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks ORDER BY dateAdded DESC")
    fun getRecentlyAddedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY playCount DESC LIMIT 30")
    fun getMostPlayedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playCount > 0 ORDER BY playCount DESC LIMIT :limit")
    suspend fun getTopPlayedTracks(limit: Int): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE isFavorite = 1")
    fun getFavoriteTracks(): Flow<List<TrackEntity>>

    @Query("SELECT SUM(duration) FROM tracks")
    suspend fun getTotalLibraryDuration(): Long?

    @Query("SELECT SUM(playCount) FROM tracks")
    suspend fun getTotalPlayCount(): Long?

    @Query("SELECT SUM(playCount * duration) FROM tracks")
    suspend fun getTotalPlayTimeMs(): Long?

    @Query("SELECT artist, SUM(playCount) as totalPlays, COUNT(*) as trackCount FROM tracks WHERE playCount > 0 GROUP BY artist ORDER BY totalPlays DESC LIMIT :limit")
    suspend fun getTopArtistsByPlays(limit: Int = 10): List<ArtistStatTuple>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrack(track: TrackEntity)

    @Update
    suspend fun updateTrack(track: TrackEntity)

    @Query("UPDATE tracks SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavoriteStatus(id: Long, isFavorite: Boolean)

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayed = :timestamp WHERE id = :id")
    suspend fun incrementPlayCount(id: Long, timestamp: Long)

    @Query("UPDATE tracks SET lyrics = :lyrics WHERE id = :id")
    suspend fun updateTrackLyrics(id: Long, lyrics: String?)

    @Query("UPDATE tracks SET title = :title, artist = :artist, album = :album WHERE id = :id")
    suspend fun updateTrackMetadata(id: Long, title: String, artist: String, album: String)

    @Query("UPDATE tracks SET albumArtUri = :albumArtUri WHERE id = :id")
    suspend fun updateTrackArtwork(id: Long, albumArtUri: String?)

    @Query("SELECT * FROM tracks WHERE lyrics IS NULL OR lyrics = ''")
    suspend fun getTracksWithMissingLyrics(): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks WHERE lyrics IS NOT NULL AND lyrics != ''")
    fun getTracksWithLyricsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM tracks")
    fun getTotalTracksCount(): Flow<Int>

    @Query("SELECT * FROM tracks WHERE title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%' OR album LIKE '%' || :query || '%'")
    fun searchTracks(query: String): Flow<List<TrackEntity>>

    @Query("DELETE FROM tracks WHERE id IN (10001, 10002, 10003, 10004, 10005) AND path LIKE 'https://%'")
    suspend fun deleteBundledSampleTracks()

    @Query("DELETE FROM tracks")
    suspend fun clearAllTracks()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY name ASC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun getPlaylistByName(name: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(playlistTrack: PlaylistTrackCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTracks(playlistTracks: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Transaction
    @Query("""
        SELECT t.* FROM tracks t 
        INNER JOIN playlist_tracks pt ON t.id = pt.trackId 
        WHERE pt.playlistId = :playlistId 
        ORDER BY pt.position ASC
    """)
    fun getTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: PlaybackHistoryEntity)

    @Transaction
    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN (
            SELECT trackId, MAX(timestamp) as max_ts 
            FROM playback_history 
            GROUP BY trackId
        ) h ON t.id = h.trackId
        ORDER BY h.max_ts DESC
        LIMIT :limit
    """)
    fun getRecentlyPlayedTracks(limit: Int): Flow<List<TrackEntity>>

    @Transaction
    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN (
            SELECT trackId, MAX(timestamp) as max_ts 
            FROM playback_history 
            GROUP BY trackId
        ) h ON t.id = h.trackId
        ORDER BY h.max_ts DESC
        LIMIT :limit
    """)
    suspend fun getRecentlyPlayedTracksList(limit: Int): List<TrackEntity>

    @Transaction
    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN playback_history h ON t.id = h.trackId
        WHERE h.timestamp BETWEEN :startTime AND :endTime
        ORDER BY h.timestamp DESC
    """)
    suspend fun getHistoryTracksInRange(startTime: Long, endTime: Long): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM playback_history WHERE timestamp BETWEEN :startTime AND :endTime")
    suspend fun getHistoryCountInRange(startTime: Long, endTime: Long): Int

    @Query("SELECT * FROM playback_history WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    suspend fun getHistoryEventsInRange(startTime: Long, endTime: Long): List<PlaybackHistoryEntity>

    @Query("SELECT MIN(timestamp) FROM playback_history")
    suspend fun getEarliestHistoryTimestamp(): Long?

    @Query("SELECT timestamp FROM playback_history ORDER BY timestamp ASC")
    suspend fun getAllHistoryTimestamps(): List<Long>

    @Query("SELECT * FROM playback_history ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentPlaybackHistory(limit: Int): List<PlaybackHistoryEntity>

    @Query("DELETE FROM playback_history")
    suspend fun clearHistory()
}

@Dao
interface RecognizedSongDao {
    @Query("SELECT * FROM recognized_songs ORDER BY recognizedAt DESC")
    fun getAllRecognizedSongs(): Flow<List<RecognizedSongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecognizedSong(song: RecognizedSongEntity): Long

    @Query("DELETE FROM recognized_songs WHERE id = :id")
    suspend fun deleteRecognizedSong(id: Long)

    @Query("DELETE FROM recognized_songs")
    suspend fun clearHistory()
}
