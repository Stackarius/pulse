package com.example.pulse.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
    data class Listening(
        val rmsDb: Float,
        val partialText: String,
        val isSpeechDetected: Boolean = false
    ) : VoiceState
    data class Processing(val spokenText: String) : VoiceState
    data class Success(
        val spokenText: String,
        val command: VoiceCommand,
        val responseText: String,
        val matchedTrack: Track? = null,
        val alternatives: List<String> = emptyList()
    ) : VoiceState
    data class Error(
        val message: String,
        val lastPartialText: String = ""
    ) : VoiceState
}

class VoiceCommandManager(
    private val context: Context,
    private val playbackConnection: PlaybackConnection,
    private val musicRepository: MusicRepository,
    private val tracksProvider: () -> List<Track>,
    private val playlistsProvider: () -> List<Playlist>,
    private val onNavigateToScreen: (String) -> Unit = {},
    private val onOpenWrapped: (Boolean) -> Unit = {},
    private val onToggleLyrics: () -> Unit = {}
) {
    private val tag = "VoiceCommandManager"
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val ttsSpeaker = VoiceFeedbackSpeaker(context)

    private var speechRecognizer: SpeechRecognizer? = null
    private var startupJob: Job? = null
    private var lastPartialTranscript: String = ""
    private var wasPlayingBeforeListening: Boolean = false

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

        startupJob?.cancel()
        destroyRecognizer()
        ttsSpeaker.stop()
        lastPartialTranscript = ""

        // Pause active music while listening so song audio doesn't drown out the user's voice
        val pausedMusic = playbackConnection.isPlaying.value
        if (pausedMusic) {
            wasPlayingBeforeListening = true
            playbackConnection.pause()
        } else {
            wasPlayingBeforeListening = false
        }

        _voiceState.value = VoiceState.Listening(rmsDb = 0f, partialText = "", isSpeechDetected = false)

        startupJob = scope.launch {
            if (pausedMusic) {
                // Allow device/Bluetooth audio buffer to settle so opening words aren't clipped
                delay(220L)
            }
            if (_voiceState.value !is VoiceState.Listening) return@launch

            try {
                val languageTag = Locale.getDefault().toLanguageTag()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createRecognitionListener())
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1750L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1150L)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val biasingHints = buildSpeechBiasingHints()
                        if (biasingHints.isNotEmpty()) {
                            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, biasingHints)
                        }
                    }
                }

                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e(tag, "Failed to start speech recognizer: ${e.message}")
                restorePlaybackIfNeeded()
                _voiceState.value = VoiceState.Error("Failed to start microphone: ${e.message}")
            }
        }
    }

    private fun buildSpeechBiasingHints(): ArrayList<String> {
        val hints = linkedSetOf(
            "pause", "resume", "next track", "previous track", "shuffle on", "shuffle off",
            "repeat one", "repeat all", "monthly wrap", "yearly wrap", "music wrapped",
            "show lyrics", "set point A", "set point B", "clear loop", "bass boost"
        )
        val tracks = tracksProvider()
        tracks.sortedByDescending { it.playCount }.take(25).forEach { track ->
            if (track.title.length in 2..40) hints.add(track.title)
            if (track.artist.length in 2..35 && !track.artist.equals("Unknown Artist", ignoreCase = true)) {
                hints.add(track.artist)
            }
        }
        playlistsProvider().take(12).forEach { playlist ->
            if (playlist.name.length in 2..35) hints.add(playlist.name)
        }
        return ArrayList(hints.take(64))
    }

    /**
     * Signals the recognizer that the user finished speaking and waits for final recognition results
     * instead of destroying the recognizer prematurely.
     */
    fun finishListening() {
        startupJob?.cancel()
        val recognizer = speechRecognizer
        if (recognizer != null) {
            try {
                _voiceState.value = VoiceState.Processing(lastPartialTranscript)
                recognizer.stopListening()
            } catch (e: Exception) {
                Log.e(tag, "Error finishing speech listening: ${e.message}")
                if (lastPartialTranscript.isNotBlank()) {
                    executeVoiceCandidates(listOf(lastPartialTranscript))
                } else {
                    cancelListening()
                }
            }
        } else if (lastPartialTranscript.isNotBlank()) {
            executeVoiceCandidates(listOf(lastPartialTranscript))
        } else {
            cancelListening()
        }
    }

    fun stopListening() {
        startupJob?.cancel()
        destroyRecognizer()
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e(tag, "Error destroying recognizer: ${e.message}")
        } finally {
            speechRecognizer = null
        }
    }

    fun cancelListening() {
        startupJob?.cancel()
        destroyRecognizer()
        lastPartialTranscript = ""
        restorePlaybackIfNeeded()
        _voiceState.value = VoiceState.Idle
    }

    fun resetState() {
        cancelListening()
        _voiceState.value = VoiceState.Idle
    }

    private fun restorePlaybackIfNeeded() {
        if (wasPlayingBeforeListening) {
            wasPlayingBeforeListening = false
            playbackConnection.play()
        }
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _voiceState.value = VoiceState.Listening(rmsDb = 0f, partialText = "", isSpeechDetected = false)
            }

            override fun onBeginningOfSpeech() {
                val current = _voiceState.value
                val partial = if (current is VoiceState.Listening) current.partialText else lastPartialTranscript
                _voiceState.value = VoiceState.Listening(rmsDb = 15f, partialText = partial, isSpeechDetected = true)
            }

            override fun onRmsChanged(rmsdB: Float) {
                val current = _voiceState.value
                if (current is VoiceState.Listening) {
                    _voiceState.value = current.copy(rmsDb = rmsdB.coerceIn(0f, 40f))
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _voiceState.value = VoiceState.Processing(lastPartialTranscript)
            }

            override fun onError(error: Int) {
                val rescuedPartial = lastPartialTranscript.trim()
                if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                    rescuedPartial.isNotBlank()
                ) {
                    lastPartialTranscript = ""
                    executeVoiceCandidates(listOf(rescuedPartial))
                    return
                }

                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Check that no other app is recording."
                    SpeechRecognizer.ERROR_CLIENT -> "Voice session interrupted. Tap the mic to try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that clearly. Tap the mic to try again or edit below."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy. Tap the mic again in a moment."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap the mic and speak clearly."
                    else -> "Speech recognition error ($error)"
                }
                Log.w(tag, "SpeechRecognizer error: $errorMsg")
                destroyRecognizer()
                lastPartialTranscript = ""
                restorePlaybackIfNeeded()
                _voiceState.value = VoiceState.Error(errorMsg, lastPartialText = rescuedPartial)
            }

            override fun onResults(results: Bundle?) {
                val matches = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()

                val rescued = lastPartialTranscript.trim()
                val candidates = buildList {
                    addAll(matches)
                    if (rescued.isNotBlank() && matches.none { it.equals(rescued, ignoreCase = true) }) {
                        add(rescued)
                    }
                }
                lastPartialTranscript = ""

                if (candidates.isNotEmpty()) {
                    executeVoiceCandidates(candidates)
                } else {
                    destroyRecognizer()
                    restorePlaybackIfNeeded()
                    _voiceState.value = VoiceState.Error("Could not recognize voice command")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull()?.trim() ?: ""
                if (partial.isNotBlank()) {
                    lastPartialTranscript = partial
                    val currentRms = (_voiceState.value as? VoiceState.Listening)?.rmsDb ?: 10f
                    _voiceState.value = VoiceState.Listening(
                        rmsDb = currentRms,
                        partialText = partial,
                        isSpeechDetected = true
                    )
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    /**
     * Executes a single voice command transcript entered via text or suggestion chips.
     */
    fun executeVoiceCommand(spokenText: String) {
        val text = spokenText.trim()
        if (text.isBlank()) return
        executeVoiceCandidates(listOf(text))
    }

    private fun executeVoiceCandidates(candidates: List<String>) {
        startupJob?.cancel()
        destroyRecognizer()

        val cleanedCandidates = candidates
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.getDefault()) }

        val initialDisplay = cleanedCandidates.firstOrNull().orEmpty()
        if (initialDisplay.isBlank()) return

        _voiceState.value = VoiceState.Processing(initialDisplay)

        scope.launch {
            val tracks = tracksProvider()
            val playlists = playlistsProvider()

            val (chosenText, command) = VoiceCommandParser.parseBestCandidate(
                candidates = cleanedCandidates,
                tracks = tracks,
                playlists = playlists
            )

            val result = executeCommandInternal(command, chosenText, tracks, playlists)

            handlePostCommandPlayback(command, result.isSuccess)

            val otherHypotheses = cleanedCandidates
                .filterNot { it.equals(chosenText, ignoreCase = true) }
                .take(3)

            _voiceState.value = VoiceState.Success(
                spokenText = chosenText,
                command = command,
                responseText = result.feedbackMessage,
                matchedTrack = result.targetTrack,
                alternatives = otherHypotheses
            )

            if (_isTtsEnabled.value) {
                ttsSpeaker.speak(result.feedbackMessage)
            }

            _commandHistory.value = (listOf(result) + _commandHistory.value).take(30)
        }
    }

    private fun handlePostCommandPlayback(command: VoiceCommand, isSuccess: Boolean) {
        if (!wasPlayingBeforeListening) return
        val shouldStayPausedOrChanged = commandPausesOrReplacesPlayback(command, isSuccess)

        if (shouldStayPausedOrChanged) {
            wasPlayingBeforeListening = false
        } else {
            restorePlaybackIfNeeded()
        }
    }

    private fun commandPausesOrReplacesPlayback(command: VoiceCommand, isSuccess: Boolean): Boolean {
        return when (command) {
            is VoiceCommand.Pause -> true
            is VoiceCommand.Resume,
            is VoiceCommand.Next,
            is VoiceCommand.Previous,
            is VoiceCommand.PlayRandom,
            is VoiceCommand.PlayTrack,
            is VoiceCommand.PlayArtist,
            is VoiceCommand.PlayAlbum,
            is VoiceCommand.PlayPlaylist,
            is VoiceCommand.PlaySmartCollection -> isSuccess
            is VoiceCommand.CompoundCommand -> command.steps.any { commandPausesOrReplacesPlayback(it, isSuccess) }
            else -> false
        }
    }

    private suspend fun executeCommandInternal(
        command: VoiceCommand,
        rawText: String,
        tracks: List<Track>,
        playlists: List<Playlist>
    ): VoiceExecutionResult {
        return when (command) {
            is VoiceCommand.CompoundCommand -> {
                val results = mutableListOf<VoiceExecutionResult>()
                for (step in command.steps) {
                    results.add(executeCommandInternal(step, rawText, tracks, playlists))
                }
                val combinedMessage = results.joinToString(" · ") { it.feedbackMessage }
                val targetTrack = results.lastOrNull { it.targetTrack != null }?.targetTrack
                VoiceExecutionResult(
                    command = command,
                    spokenText = rawText,
                    feedbackMessage = combinedMessage,
                    isSuccess = results.any { it.isSuccess },
                    targetTrack = targetTrack
                )
            }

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
                val artistTracks = VoiceCommandParser.findTracksForArtist(command.artistName, tracks)
                if (artistTracks.isNotEmpty()) {
                    val first = artistTracks.first()
                    playbackConnection.playTrack(first, artistTracks)
                    VoiceExecutionResult(command, rawText, "Playing ${artistTracks.size} songs by ${first.artist}", targetTrack = first)
                } else {
                    VoiceExecutionResult(command, rawText, "No songs found by artist '${command.artistName}'", isSuccess = false)
                }
            }

            is VoiceCommand.PlayAlbum -> {
                val albumTracks = VoiceCommandParser.findTracksForAlbum(command.albumName, tracks)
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
                    val playlist = VoiceCommandParser.findBestPlaylistMatch(command.playlistName, playlists)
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

            is VoiceCommand.PlaySmartCollection -> {
                val selected = when (command.kind) {
                    "MOST_PLAYED" -> tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }
                    else -> tracks.filter { it.lastPlayed > 0L }.sortedByDescending { it.lastPlayed }
                }
                if (selected.isNotEmpty()) {
                    val first = selected.first()
                    playbackConnection.playTrack(first, selected)
                    val label = if (command.kind == "MOST_PLAYED") "most played" else "recently played"
                    VoiceExecutionResult(command, rawText, "Playing $label songs (${selected.size} tracks)", targetTrack = first)
                } else {
                    VoiceExecutionResult(command, rawText, "No listening history recorded yet", isSuccess = false)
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

            is VoiceCommand.SetAbLoop -> {
                when (command.action) {
                    AbLoopVoiceAction.SET_A -> {
                        playbackConnection.setLoopPointA()
                        VoiceExecutionResult(command, rawText, "Set A–B loop start point A")
                    }
                    AbLoopVoiceAction.SET_B -> {
                        playbackConnection.setLoopPointB()
                        VoiceExecutionResult(command, rawText, "Set A–B loop end point B")
                    }
                    AbLoopVoiceAction.CLEAR -> {
                        playbackConnection.clearAbLoop()
                        VoiceExecutionResult(command, rawText, "Cleared A–B loop")
                    }
                }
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

            is VoiceCommand.ToggleLyrics -> {
                onToggleLyrics()
                VoiceExecutionResult(command, rawText, "Toggling lyrics view")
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

            is VoiceCommand.OpenWrapped -> {
                onOpenWrapped(command.isAnnual)
                val periodLabel = if (command.isAnnual) "yearly" else "monthly"
                VoiceExecutionResult(command, rawText, "Opening your $periodLabel Music Wrapped")
            }

            is VoiceCommand.Unknown -> {
                VoiceExecutionResult(
                    command,
                    rawText,
                    "Didn't catch '$rawText'. Tap Edit below to tweak a word or say 'Play [Song]', 'Shuffle on and play favorites', or 'Show monthly wrap'.",
                    isSuccess = false
                )
            }
        }
    }

    fun release() {
        startupJob?.cancel()
        destroyRecognizer()
        ttsSpeaker.shutdown()
        scope.cancel()
    }
}
