package com.example.pulse.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.Track
import com.example.pulse.domain.repository.MusicRepository
import com.example.pulse.playback.PlaybackConnection
import com.example.pulse.playback.equalizer.EqualizerDefaults
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

sealed interface VoiceState {
    object Idle : VoiceState
    data class Listening(val rmsDb: Float, val partialText: String) : VoiceState
    data class Processing(val spokenText: String) : VoiceState
    data class Success(
        val spokenText: String,
        val command: VoiceCommand,
        val responseText: String,
        val matchedTrack: Track? = null
    ) : VoiceState
    data class Error(val message: String) : VoiceState
}

class VoiceCommandManager(
    private val context: Context,
    private val playbackConnection: PlaybackConnection,
    private val musicRepository: MusicRepository,
    private val tracksProvider: () -> List<Track>,
    private val playlistsProvider: () -> List<Playlist>,
    private val onNavigateToScreen: (String) -> Unit = {}
) {
    private val tag = "VoiceCommandManager"
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val ttsSpeaker = VoiceFeedbackSpeaker(context)

    private var speechRecognizer: SpeechRecognizer? = null

    private val _voiceState = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _isTtsEnabled = MutableStateFlow(true)
    val isTtsEnabled: StateFlow<Boolean> = _isTtsEnabled.asStateFlow()

    private val _commandHistory = MutableStateFlow<List<VoiceExecutionResult>>(emptyList())
    val commandHistory: StateFlow<List<VoiceExecutionResult>> = _commandHistory.asStateFlow()

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun toggleTtsFeedback(enabled: Boolean) {
        _isTtsEnabled.value = enabled
        ttsSpeaker.isEnabled = enabled
    }

    fun startListening() {
        if (_voiceState.value is VoiceState.Listening) return

        if (!hasRecordAudioPermission()) {
            _voiceState.value = VoiceState.Error("Microphone permission required for voice commands")
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _voiceState.value = VoiceState.Error("Speech recognition is not supported on this device. You can type commands below.")
            return
        }

        stopListening()

        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(createRecognitionListener())
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }

            _voiceState.value = VoiceState.Listening(rmsDb = 0f, partialText = "")
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(tag, "Failed to start speech recognizer: ${e.message}")
            _voiceState.value = VoiceState.Error("Failed to start microphone: ${e.message}")
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e(tag, "Error destroying recognizer: ${e.message}")
        } finally {
            speechRecognizer = null
        }
    }

    fun cancelListening() {
        stopListening()
        _voiceState.value = VoiceState.Idle
    }

    fun resetState() {
        cancelListening()
        _voiceState.value = VoiceState.Idle
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _voiceState.value = VoiceState.Listening(rmsDb = 0f, partialText = "Listening...")
            }

            override fun onBeginningOfSpeech() {
                _voiceState.value = VoiceState.Listening(rmsDb = 15f, partialText = "Hearing voice...")
            }

            override fun onRmsChanged(rmsdB: Float) {
                val current = _voiceState.value
                if (current is VoiceState.Listening) {
                    _voiceState.value = current.copy(rmsDb = rmsdB.coerceIn(0f, 40f))
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                val current = _voiceState.value
                val partial = if (current is VoiceState.Listening) current.partialText else ""
                _voiceState.value = VoiceState.Processing(partial)
            }

            override fun onError(error: Int) {
                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_CLIENT -> "Client speech error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No command detected. Tap the mic and speak clearly."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard before timeout"
                    else -> "Speech recognition error ($error)"
                }
                Log.w(tag, "SpeechRecognizer error: $errorMsg")
                _voiceState.value = VoiceState.Error(errorMsg)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val recognizedText = matches?.firstOrNull() ?: ""
                if (recognizedText.isNotBlank()) {
                    executeVoiceCommand(recognizedText)
                } else {
                    _voiceState.value = VoiceState.Error("Could not recognize voice command")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull() ?: ""
                if (partial.isNotBlank()) {
                    val currentRms = (_voiceState.value as? VoiceState.Listening)?.rmsDb ?: 10f
                    _voiceState.value = VoiceState.Listening(rmsDb = currentRms, partialText = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    /**
     * Executes a voice command transcript either captured from microphone or entered via text / chip buttons.
     */
    fun executeVoiceCommand(spokenText: String) {
        stopListening()
        val text = spokenText.trim()
        if (text.isBlank()) return

        _voiceState.value = VoiceState.Processing(text)

        scope.launch {
            val tracks = tracksProvider()
            val playlists = playlistsProvider()

            val command = VoiceCommandParser.parse(
                spokenText = text,
                tracks = tracks,
                playlists = playlists
            )

            val result = executeCommandInternal(command, text, tracks, playlists)

            _voiceState.value = VoiceState.Success(
                spokenText = text,
                command = command,
                responseText = result.feedbackMessage,
                matchedTrack = result.targetTrack
            )

            // Speak audio feedback response
            if (_isTtsEnabled.value) {
                ttsSpeaker.speak(result.feedbackMessage)
            }

            // Append to command history
            _commandHistory.value = (listOf(result) + _commandHistory.value).take(30)
        }
    }

    private suspend fun executeCommandInternal(
        command: VoiceCommand,
        rawText: String,
        tracks: List<Track>,
        playlists: List<Playlist>
    ): VoiceExecutionResult {
        return when (command) {
            is VoiceCommand.Resume -> {
                playbackConnection.play()
                VoiceExecutionResult(command, rawText, "Resumed playback")
            }

            is VoiceCommand.Pause -> {
                playbackConnection.pause()
                VoiceExecutionResult(command, rawText, "Paused playback")
            }

            is VoiceCommand.Next -> {
                playbackConnection.skipToNext()
                val nextTrack = playbackConnection.currentTrack.value
                val message = if (nextTrack != null) "Skipped to next track: ${nextTrack.title}" else "Skipped to next track"
                VoiceExecutionResult(command, rawText, message, targetTrack = nextTrack)
            }

            is VoiceCommand.Previous -> {
                playbackConnection.skipToPrevious()
                val prevTrack = playbackConnection.currentTrack.value
                val message = if (prevTrack != null) "Playing previous track: ${prevTrack.title}" else "Skipped to previous track"
                VoiceExecutionResult(command, rawText, message, targetTrack = prevTrack)
            }

            is VoiceCommand.PlayRandom -> {
                if (tracks.isNotEmpty()) {
                    val shuffled = tracks.shuffled()
                    val randomTrack = shuffled.first()
                    playbackConnection.playTrack(randomTrack, shuffled)
                    VoiceExecutionResult(command, rawText, "Shuffling library: Playing ${randomTrack.title} by ${randomTrack.artist}", targetTrack = randomTrack)
                } else {
                    VoiceExecutionResult(command, rawText, "Library is empty. Scan music first.", isSuccess = false)
                }
            }

            is VoiceCommand.SeekRelative -> {
                val currentPos = playbackConnection.playbackPosition.value
                val duration = playbackConnection.playbackDuration.value
                val newPos = (currentPos + (command.secondsDelta * 1000L)).coerceIn(0L, duration)
                playbackConnection.seekTo(newPos)
                val direction = if (command.secondsDelta >= 0) "Fast forwarded" else "Rewound"
                VoiceExecutionResult(command, rawText, "$direction ${kotlin.math.abs(command.secondsDelta)} seconds")
            }

            is VoiceCommand.SeekTo -> {
                val targetMs = command.positionSeconds * 1000L
                playbackConnection.seekTo(targetMs)
                val mins = command.positionSeconds / 60
                val secs = command.positionSeconds % 60
                VoiceExecutionResult(command, rawText, "Jumped to %02d:%02d".format(mins, secs))
            }

            is VoiceCommand.PlayTrack -> {
                val match = VoiceCommandParser.findBestTrackMatch(command.trackQuery, tracks)
                if (match != null) {
                    playbackConnection.playTrack(match, tracks)
                    VoiceExecutionResult(command, rawText, "Playing ${match.title} by ${match.artist}", targetTrack = match)
                } else {
                    VoiceExecutionResult(command, rawText, "Could not find '${command.trackQuery}' in local library", isSuccess = false)
                }
            }

            is VoiceCommand.PlayArtist -> {
                val artistTracks = tracks.filter { it.artist.contains(command.artistName, ignoreCase = true) }
                if (artistTracks.isNotEmpty()) {
                    val first = artistTracks.first()
                    playbackConnection.playTrack(first, artistTracks)
                    VoiceExecutionResult(command, rawText, "Playing ${artistTracks.size} songs by ${first.artist}", targetTrack = first)
                } else {
                    VoiceExecutionResult(command, rawText, "No songs found by artist '${command.artistName}'", isSuccess = false)
                }
            }

            is VoiceCommand.PlayAlbum -> {
                val albumTracks = tracks.filter { it.album.contains(command.albumName, ignoreCase = true) }
                if (albumTracks.isNotEmpty()) {
                    val first = albumTracks.first()
                    playbackConnection.playTrack(first, albumTracks)
                    VoiceExecutionResult(command, rawText, "Playing album ${first.album} (${albumTracks.size} tracks)", targetTrack = first)
                } else {
                    VoiceExecutionResult(command, rawText, "No album found matching '${command.albumName}'", isSuccess = false)
                }
            }

            is VoiceCommand.PlayPlaylist -> {
                if (command.playlistName.equals("Favorites", ignoreCase = true)) {
                    val favorites = tracks.filter { it.isFavorite }
                    if (favorites.isNotEmpty()) {
                        playbackConnection.playTrack(favorites.first(), favorites)
                        VoiceExecutionResult(command, rawText, "Playing ${favorites.size} favorite songs", targetTrack = favorites.first())
                    } else {
                        VoiceExecutionResult(command, rawText, "Your favorites playlist is currently empty", isSuccess = false)
                    }
                } else {
                    val playlist = playlists.firstOrNull { it.name.contains(command.playlistName, ignoreCase = true) }
                    if (playlist != null) {
                        val playlistTracks = musicRepository.getTracksForPlaylist(playlist.id).first()
                        if (playlistTracks.isNotEmpty()) {
                            playbackConnection.playTrack(playlistTracks.first(), playlistTracks)
                            VoiceExecutionResult(command, rawText, "Playing playlist '${playlist.name}'", targetTrack = playlistTracks.first())
                        } else {
                            VoiceExecutionResult(command, rawText, "Playlist '${playlist.name}' is empty", isSuccess = false)
                        }
                    } else {
                        VoiceExecutionResult(command, rawText, "Playlist '${command.playlistName}' not found", isSuccess = false)
                    }
                }
            }

            is VoiceCommand.Search -> {
                onNavigateToScreen("Search:${command.query}")
                VoiceExecutionResult(command, rawText, "Searching library for '${command.query}'")
            }

            is VoiceCommand.SetShuffle -> {
                when (command.enable) {
                    true -> {
                        if (!playbackConnection.shuffleEnabled.value) playbackConnection.toggleShuffle()
                        VoiceExecutionResult(command, rawText, "Shuffle mode enabled")
                    }
                    false -> {
                        if (playbackConnection.shuffleEnabled.value) playbackConnection.toggleShuffle()
                        VoiceExecutionResult(command, rawText, "Shuffle mode disabled")
                    }
                    null -> {
                        playbackConnection.toggleShuffle()
                        val state = if (playbackConnection.shuffleEnabled.value) "enabled" else "disabled"
                        VoiceExecutionResult(command, rawText, "Shuffle $state")
                    }
                }
            }

            is VoiceCommand.SetRepeat -> {
                while (playbackConnection.repeatMode.value != command.mode) {
                    playbackConnection.cycleRepeatMode()
                }
                val modeName = when (command.mode) {
                    Player.REPEAT_MODE_ONE -> "Repeat One Song"
                    Player.REPEAT_MODE_ALL -> "Repeat All Songs"
                    else -> "Repeat Off"
                }
                VoiceExecutionResult(command, rawText, "Set repeat mode to $modeName")
            }

            is VoiceCommand.SetPlaybackSpeed -> {
                playbackConnection.setPlaybackSpeed(command.speed)
                VoiceExecutionResult(command, rawText, "Playback speed set to ${command.speed}x")
            }

            is VoiceCommand.SetBassBoost -> {
                playbackConnection.setBassBoost(command.level)
                val percent = (command.level * 100).toInt()
                VoiceExecutionResult(command, rawText, "Bass boost set to $percent%")
            }

            is VoiceCommand.SetEqualizerPreset -> {
                val preset = EqualizerDefaults.PRESETS.firstOrNull { it.id.contains(command.presetName, ignoreCase = true) }
                    ?: EqualizerDefaults.PRESETS.first { it.id == "flat" }
                playbackConnection.applyPreset(preset)
                VoiceExecutionResult(command, rawText, "Applied equalizer preset '${preset.name}'")
            }

            is VoiceCommand.ToggleEqualizer -> {
                playbackConnection.setEqualizerEnabled(command.enable)
                val state = if (command.enable) "enabled" else "disabled"
                VoiceExecutionResult(command, rawText, "Equalizer $state")
            }

            is VoiceCommand.FavoriteCurrent -> {
                val current = playbackConnection.currentTrack.value
                if (current != null) {
                    musicRepository.toggleFavorite(current.id, command.favorite)
                    val action = if (command.favorite) "Added '${current.title}' to Favorites" else "Removed '${current.title}' from Favorites"
                    VoiceExecutionResult(command, rawText, action, targetTrack = current)
                } else {
                    VoiceExecutionResult(command, rawText, "No track is currently playing to favorite", isSuccess = false)
                }
            }

            is VoiceCommand.SetSleepTimer -> {
                playbackConnection.startSleepTimer(command.minutes)
                VoiceExecutionResult(command, rawText, "Sleep timer set for ${command.minutes} minutes")
            }

            is VoiceCommand.CancelSleepTimer -> {
                playbackConnection.cancelSleepTimer()
                VoiceExecutionResult(command, rawText, "Sleep timer cancelled")
            }

            is VoiceCommand.WhatIsPlaying -> {
                val current = playbackConnection.currentTrack.value
                if (current != null) {
                    VoiceExecutionResult(command, rawText, "Now playing '${current.title}' by ${current.artist} from the album ${current.album}", targetTrack = current)
                } else {
                    VoiceExecutionResult(command, rawText, "Nothing is currently playing in Pulse")
                }
            }

            is VoiceCommand.NavigateTo -> {
                onNavigateToScreen(command.destination)
                VoiceExecutionResult(command, rawText, "Opening ${command.destination}")
            }

            is VoiceCommand.Unknown -> {
                VoiceExecutionResult(
                    command,
                    rawText,
                    "Sorry, I didn't recognize '$rawText'. Try 'Play [Song]', 'Pause', 'Shuffle on', or 'Sleep in 15 min'.",
                    isSuccess = false
                )
            }
        }
    }

    fun release() {
        stopListening()
        ttsSpeaker.shutdown()
        scope.cancel()
    }
}
