package com.example.pulse.voice

import com.example.pulse.domain.model.Track

/**
 * Represents all supported hands-free voice command intents in Pulse Music.
 */
sealed interface VoiceCommand {
    // Playback Navigation & Transport
    object Resume : VoiceCommand
    object Pause : VoiceCommand
    object Next : VoiceCommand
    object Previous : VoiceCommand
    object PlayRandom : VoiceCommand
    data class SeekRelative(val secondsDelta: Int) : VoiceCommand
    data class SeekTo(val positionSeconds: Long) : VoiceCommand

    // Search & Specific Media Targeting
    data class PlayTrack(val trackQuery: String) : VoiceCommand
    data class PlayArtist(val artistName: String) : VoiceCommand
    data class PlayAlbum(val albumName: String) : VoiceCommand
    data class PlayPlaylist(val playlistName: String) : VoiceCommand
    data class Search(val query: String) : VoiceCommand

    // Modes & Queue
    data class SetShuffle(val enable: Boolean?) : VoiceCommand
    data class SetRepeat(val mode: Int) : VoiceCommand
    data class SetPlaybackSpeed(val speed: Float) : VoiceCommand

    // DSP, Equalizer & Audio FX
    data class SetBassBoost(val level: Float) : VoiceCommand
    data class SetEqualizerPreset(val presetName: String) : VoiceCommand
    data class ToggleEqualizer(val enable: Boolean) : VoiceCommand

    // Favorites & Library
    data class FavoriteCurrent(val favorite: Boolean) : VoiceCommand
    data class SetSleepTimer(val minutes: Int) : VoiceCommand
    object CancelSleepTimer : VoiceCommand

    // Information & Assistant Queries
    object WhatIsPlaying : VoiceCommand
    data class NavigateTo(val destination: String) : VoiceCommand

    // Unrecognized input
    data class Unknown(val rawText: String) : VoiceCommand
}

/**
 * Result generated when a voice command is executed.
 */
data class VoiceExecutionResult(
    val command: VoiceCommand,
    val spokenText: String,
    val feedbackMessage: String,
    val isSuccess: Boolean = true,
    val targetTrack: Track? = null
)
