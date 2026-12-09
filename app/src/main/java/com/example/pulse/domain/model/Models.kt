package com.example.pulse.domain.model

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val path: String,
    val albumArtUri: String?,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayed: Long = 0,
    val dateAdded: Long = 0,
    val lyrics: String? = null
) {
    fun toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArtUri?.let { Uri.parse(it) })
            .setFolderType(MediaMetadata.FOLDER_TYPE_NONE)
            .setIsPlayable(true)
            .build()

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(path))
            .setMediaMetadata(metadata)
            .build()
    }
}

data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val isSmart: Boolean,
    val createdAt: Long
)

data class ArtistPlayStat(
    val artist: String,
    val totalPlays: Int,
    val trackCount: Int,
    val sampleArtwork: String? = null
)

data class PlaytimeStats(
    val totalPlayTimeMs: Long = 0L,
    val totalPlays: Int = 0,
    val totalUniqueSongs: Int = 0,
    val totalArtists: Int = 0,
    val totalAlbums: Int = 0,
    val todayPlayTimeMs: Long = 0L,
    val thisWeekPlayTimeMs: Long = 0L,
    val thisMonthPlayTimeMs: Long = 0L,
    val totalLibraryDurationMs: Long = 0L,
    val averageTrackDurationMs: Long = 0L,
    val estimatedDataSavedMb: Int = 0,
    val topArtist: String = "Unknown",
    val topTrack: String = "Unknown"
)

data class MusicWrapped(
    val periodTitle: String,
    val isAnnual: Boolean,
    val year: Int,
    val monthName: String? = null,
    val totalMinutesListened: Int,
    val totalTracksPlayed: Int,
    val topTracks: List<Track>,
    val topArtists: List<ArtistPlayStat>,
    val topVibes: List<String>,
    val personalityTitle: String,
    val personalityDescription: String,
    val personalityBadgeEmoji: String,
    val peakListeningHour: String,
    val replayIndexScore: Int,
    val uniqueTracksCount: Int = 0,
    val activeDaysCount: Int = 0,
    val topAlbum: String = "—",
    val periodSubtitle: String = "",
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val milestones: List<String> = emptyList()
)

data class RecognizedTrack(
    val id: Long = 0L,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtUri: String? = null,
    val spotifyUri: String? = null,
    val spotifyUrl: String? = null,
    val previewUrl: String? = null,
    val matchConfidence: Int = 95,
    val recognizedAt: Long = System.currentTimeMillis(),
    val bpm: Int? = null,
    val keySignature: String? = null,
    val genre: String? = null,
    val lyricsExcerpt: String? = null,
    val isLocalMatch: Boolean = false,
    val localTrackId: Long? = null
)

data class SpotifyTrackItem(
    val id: String,
    val name: String,
    val artistName: String,
    val albumName: String,
    val albumArtUrl: String?,
    val durationMs: Long,
    val spotifyUrl: String,
    val spotifyUri: String,
    val previewUrl: String? = null,
    val popularity: Int = 0,
    val isExplicit: Boolean = false
)

data class SpotifyAudioFeatures(
    val id: String,
    val danceability: Float = 0.5f,
    val energy: Float = 0.5f,
    val key: Int = 0,
    val loudness: Float = -6.0f,
    val speechiness: Float = 0.05f,
    val acousticness: Float = 0.2f,
    val instrumentalness: Float = 0.1f,
    val liveness: Float = 0.15f,
    val valence: Float = 0.5f,
    val tempo: Float = 120.0f
)

data class SpotifyPlaylistItem(
    val id: String,
    val name: String,
    val description: String?,
    val coverArtUrl: String?,
    val trackCount: Int,
    val spotifyUrl: String,
    val ownerName: String
)

data class PlaybackHistoryEvent(
    val track: Track,
    val timestamp: Long
)

data class GeminiSmartPlaylist(
    val title: String,
    val detectedMood: String,
    val habitSummary: String,
    val reasoning: String,
    val moodTags: List<String>,
    val tracks: List<Track>,
    val isSaved: Boolean = false
)

sealed interface GeminiPlaylistUiState {
    object Idle : GeminiPlaylistUiState
    object Loading : GeminiPlaylistUiState
    data class Success(val playlist: GeminiSmartPlaylist) : GeminiPlaylistUiState
    data class Error(val message: String) : GeminiPlaylistUiState
}
