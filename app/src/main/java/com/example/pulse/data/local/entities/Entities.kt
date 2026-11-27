package com.example.pulse.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: Long, // MediaStore ID or unique hash
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val path: String,
    val albumArtUri: String?,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayed: Long = 0,
    val size: Long = 0,
    val dateAdded: Long = System.currentTimeMillis(),
    val lyrics: String? = null
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isSmart: Boolean = false // E.g., Most Played, Recently added
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("trackId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: Long,
    val position: Int
)

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "recognized_songs")
data class RecognizedSongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
