package com.example.pulse.domain.repository

import com.example.pulse.domain.model.*
import kotlinx.coroutines.flow.Flow

interface MusicRepository {
    fun getAllTracks(): Flow<List<Track>>
    fun getRecentlyAddedTracks(): Flow<List<Track>>
    fun getMostPlayedTracks(): Flow<List<Track>>
    fun getFavoriteTracks(): Flow<List<Track>>
    fun getRecentlyPlayedTracks(limit: Int): Flow<List<Track>>
    
    fun searchTracks(query: String): Flow<List<Track>>
    
    suspend fun getTrackById(id: Long): Track?
    suspend fun toggleFavorite(trackId: Long, isFavorite: Boolean)
    suspend fun markTrackPlayed(trackId: Long)
    suspend fun updateTrackLyrics(trackId: Long, lyrics: String?)
    suspend fun updateTrackMetadata(trackId: Long, title: String, artist: String, album: String)
    suspend fun updateTrackArtwork(trackId: Long, albumArtUri: String?)
    
    // Playlists
    fun getAllPlaylists(): Flow<List<Playlist>>
    fun getTracksForPlaylist(playlistId: Long): Flow<List<Track>>
    suspend fun createPlaylist(name: String): Long
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun saveTrack(track: Track)
    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long)
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)
    
    // Smart Playlists Generator (queries Room DB)
    suspend fun generateRecentlyPlayedPlaylist(customName: String = "Recently Played", limit: Int = 30): Long
    suspend fun generateMostPlayedPlaylist(customName: String = "Most Played & Heavy Rotation", limit: Int = 30): Long
    suspend fun generateSmartPlaylistFromTracks(name: String, tracks: List<Track>): Long
    suspend fun getRecentPlaybackEvents(limit: Int = 30): List<PlaybackHistoryEvent>

    // Playtime Calculator & Statistics
    fun getPlaytimeStats(): Flow<PlaytimeStats>

    // Music Wrapped (Spotify Wrapped style for Monthly & Annual)
    suspend fun getMusicWrapped(isAnnual: Boolean = true, year: Int = 2026, monthIndex: Int? = null): MusicWrapped

    // Scanner & Automated Lyrics Fetching
    suspend fun scanLocalMusic(): Result<Int>
    suspend fun getTracksWithMissingLyrics(): List<Track>
    suspend fun fetchAndStoreLyrics(trackId: Long): Result<String?>
    fun getTracksWithLyricsCount(): Flow<Int>
    fun getTotalTracksCount(): Flow<Int>
}
