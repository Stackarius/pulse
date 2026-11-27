package com.example.pulse.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.pulse.data.local.dao.*
import com.example.pulse.data.local.entities.*

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        PlaybackHistoryEntity::class,
        RecognizedSongEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class PulseDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun recognizedSongDao(): RecognizedSongDao
}
