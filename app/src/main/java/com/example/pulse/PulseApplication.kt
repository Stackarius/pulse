package com.example.pulse

import android.app.Application
import androidx.room.Room
import com.example.pulse.data.local.db.PulseDatabase
import com.example.pulse.data.repository.MusicRepositoryImpl
import com.example.pulse.domain.repository.MusicRepository
import com.example.pulse.playback.PlaybackConnection
import com.example.pulse.playback.equalizer.EqualizerAudioProcessor

class PulseApplication : Application() {

    lateinit var database: PulseDatabase
        private set

    lateinit var musicRepository: MusicRepository
        private set

    lateinit var equalizerProcessor: EqualizerAudioProcessor
        private set

    lateinit var playbackConnection: PlaybackConnection
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

        database = Room.databaseBuilder(
            applicationContext,
            PulseDatabase::class.java,
            "pulse_music_player.db"
        )
            .fallbackToDestructiveMigration()
            .build()

        musicRepository = MusicRepositoryImpl(
            context = applicationContext,
            trackDao = database.trackDao(),
            playlistDao = database.playlistDao()
        )

        equalizerProcessor = EqualizerAudioProcessor()
        playbackConnection = PlaybackConnection(
            context = applicationContext,
            musicRepository = musicRepository,
            equalizerProcessor = equalizerProcessor
        )
    }

    override fun onTerminate() {
        playbackConnection.release()
        super.onTerminate()
    }

    companion object {
        lateinit var instance: PulseApplication
            private set
    }
}
