package com.example.pulse.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.example.pulse.data.local.PlayerPreferences
import com.example.pulse.domain.model.Track
import com.example.pulse.domain.repository.MusicRepository
import com.example.pulse.playback.equalizer.EqualizerAudioProcessor
import com.example.pulse.playback.equalizer.EqualizerBand
import com.example.pulse.playback.equalizer.EqualizerDefaults
import com.example.pulse.playback.equalizer.EqualizerPreset
import com.example.pulse.ui.widget.PulseWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Collections

@OptIn(UnstableApi::class)
class PlaybackConnection(
    private val context: Context,
    private val musicRepository: MusicRepository,
    val equalizerProcessor: EqualizerAudioProcessor = EqualizerAudioProcessor(),
    val controllerWrapper: MediaControllerWrapper = MediaControllerWrapper(context),
    private val playerPreferences: PlayerPreferences = PlayerPreferences(context)
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Audio Preset / EQ UI States
    private val _isEqualizerEnabled = MutableStateFlow(true)
    val isEqualizerEnabled: StateFlow<Boolean> = _isEqualizerEnabled.asStateFlow()

    private val _equalizerBands = MutableStateFlow(EqualizerDefaults.DEFAULT_BANDS)
    val equalizerBands: StateFlow<List<EqualizerBand>> = _equalizerBands.asStateFlow()

    private val _selectedPresetId = MutableStateFlow("flat")
    val selectedPresetId: StateFlow<String> = _selectedPresetId.asStateFlow()

    private val _bassBoost = MutableStateFlow(0f)
    val bassBoost: StateFlow<Float> = _bassBoost.asStateFlow()

    private val _virtualizer = MutableStateFlow(0f)
    val virtualizer: StateFlow<Float> = _virtualizer.asStateFlow()

    // Persisted Crossfade Preferences
    val isCrossfadeEnabled: StateFlow<Boolean> = playerPreferences.isCrossfadeEnabled
        .stateIn(scope, SharingStarted.Eagerly, false)

    val crossfadeSeconds: StateFlow<Int> = playerPreferences.crossfadeSeconds
        .stateIn(scope, SharingStarted.Eagerly, 4)

    // Reactive Playback States backed by Media3 MediaControllerWrapper
    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    val isConnected: StateFlow<Boolean> = controllerWrapper.isConnected
    val isPlaying: StateFlow<Boolean> = controllerWrapper.isPlaying
    val playbackPosition: StateFlow<Long> = controllerWrapper.playbackPosition
    val playbackDuration: StateFlow<Long> = controllerWrapper.playbackDuration
    val shuffleEnabled: StateFlow<Boolean> = controllerWrapper.shuffleEnabled
    val repeatMode: StateFlow<Int> = controllerWrapper.repeatMode
    val playbackSpeed: StateFlow<Float> = controllerWrapper.playbackSpeed
    val playbackError: StateFlow<String?> = controllerWrapper.playbackError
    val currentQueueIndex: StateFlow<Int> = controllerWrapper.currentMediaItemIndex

    private val _currentQueue = MutableStateFlow<List<Track>>(emptyList())
    val currentQueue: StateFlow<List<Track>> = _currentQueue.asStateFlow()

    private val _sleepTimerMinutesLeft = MutableStateFlow(0)
    val sleepTimerMinutesLeft: StateFlow<Int> = _sleepTimerMinutesLeft.asStateFlow()

    private var sleepTimerJob: Job? = null
    private var lastLoggedTrackId: Long? = null

    init {
        controllerWrapper.connect()
        observeMediaController()
        observeCrossfadeEnvelope()
    }

    private fun observeMediaController() {
        scope.launch {
            combine(
                controllerWrapper.currentMediaId,
                controllerWrapper.currentMediaItemIndex,
                _currentQueue
            ) { mediaId, index, queue ->
                val trackId = mediaId?.toLongOrNull()
                if (trackId != null) {
                    queue.find { it.id == trackId } ?: queue.getOrNull(index)
                } else {
                    queue.getOrNull(index)
                }
            }.collect { resolvedTrack ->
                if (resolvedTrack != null || _currentQueue.value.isEmpty()) {
                    _currentTrack.value = resolvedTrack
                }
                PulseWidgetProvider.updateAllWidgets(context)
            }
        }

        scope.launch {
            combine(
                controllerWrapper.isPlaying,
                _currentTrack
            ) { playing, track ->
                playing to track
            }.collect { (playing, track) ->
                if (playing && track != null && lastLoggedTrackId != track.id) {
                    lastLoggedTrackId = track.id
                    musicRepository.markTrackPlayed(track.id)
                } else if (!playing) {
                    lastLoggedTrackId = null
                }
                PulseWidgetProvider.updateAllWidgets(context)
            }
        }
    }

    private fun observeCrossfadeEnvelope() {
        scope.launch {
            combine(
                controllerWrapper.isPlaying,
                controllerWrapper.playbackPosition,
                controllerWrapper.playbackDuration,
                isCrossfadeEnabled,
                crossfadeSeconds
            ) { playing, pos, dur, enabled, fadeSec ->
                CrossfadeSnapshot(playing, pos, dur, enabled, fadeSec)
            }.collect { snap ->
                if (!snap.enabled || !snap.playing || snap.duration <= 0L) {
                    controllerWrapper.setVolume(1.0f)
                    return@collect
                }

                val queueSize = _currentQueue.value.size
                val idx = controllerWrapper.currentMediaItemIndex.value
                val hasNext = idx < queueSize - 1 || controllerWrapper.repeatMode.value != Player.REPEAT_MODE_OFF

                val fadeMs = (snap.fadeSeconds * 1000L).coerceAtMost(snap.duration / 3L)
                val remaining = snap.duration - snap.position
                val targetVolume = when {
                    hasNext && fadeMs > 0L && remaining in 0L..fadeMs -> {
                        val ratio = remaining.toFloat() / fadeMs.toFloat()
                        (0.15f + 0.85f * ratio).coerceIn(0.15f, 1.0f)
                    }
                    snap.position in 0L..1000L -> {
                        val ratio = snap.position.toFloat() / 1000f
                        (0.25f + 0.75f * ratio).coerceIn(0.25f, 1.0f)
                    }
                    else -> 1.0f
                }
                controllerWrapper.setVolume(targetVolume)
            }
        }
    }

    private data class CrossfadeSnapshot(
        val playing: Boolean,
        val position: Long,
        val duration: Long,
        val enabled: Boolean,
        val fadeSeconds: Int
    )

    fun setCrossfadeEnabled(enabled: Boolean) {
        scope.launch {
            playerPreferences.setCrossfadeEnabled(enabled)
            if (!enabled) controllerWrapper.setVolume(1.0f)
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        scope.launch {
            playerPreferences.setCrossfadeSeconds(seconds)
        }
    }

    fun ensureConnected() {
        controllerWrapper.connect()
    }

    fun updateTrackLyrics(trackId: Long, lyrics: String?) {
        val curr = _currentTrack.value
        if (curr != null && curr.id == trackId) {
            _currentTrack.value = curr.copy(lyrics = lyrics)
        }
        _currentQueue.value = _currentQueue.value.map {
            if (it.id == trackId) it.copy(lyrics = lyrics) else it
        }
    }

    fun updateTrackMetadata(trackId: Long, title: String, artist: String, album: String) {
        val curr = _currentTrack.value
        if (curr != null && curr.id == trackId) {
            _currentTrack.value = curr.copy(title = title, artist = artist, album = album)
        }
        _currentQueue.value = _currentQueue.value.map {
            if (it.id == trackId) it.copy(title = title, artist = artist, album = album) else it
        }
        PulseWidgetProvider.updateAllWidgets(context)
    }

    fun playTrack(track: Track, newQueue: List<Track> = listOf(track)) {
        _currentQueue.value = newQueue
        _currentTrack.value = track
        lastLoggedTrackId = null

        val index = newQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        controllerWrapper.setPlaylistAndPlay(
            mediaItems = newQueue.map { it.toMediaItem() },
            startIndex = index,
            startPositionMs = 0L
        )
        PulseWidgetProvider.updateAllWidgets(context)
    }

    fun playNext(track: Track) {
        val currentList = _currentQueue.value.toMutableList()
        if (currentList.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        val insertIndex = (controllerWrapper.currentMediaItemIndex.value + 1)
            .coerceIn(0, currentList.size)
        currentList.add(insertIndex, track)
        _currentQueue.value = currentList
        controllerWrapper.addMediaItem(track.toMediaItem(), insertIndex)
    }

    fun addToQueue(track: Track) {
        val currentList = _currentQueue.value.toMutableList()
        if (currentList.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        currentList.add(track)
        _currentQueue.value = currentList
        controllerWrapper.addMediaItem(track.toMediaItem(), null)
    }

    fun addAllToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val currentList = _currentQueue.value.toMutableList()
        if (currentList.isEmpty()) {
            playTrack(tracks.first(), tracks)
            return
        }
        tracks.forEach { track ->
            currentList.add(track)
            controllerWrapper.addMediaItem(track.toMediaItem(), null)
        }
        _currentQueue.value = currentList
    }

    fun removeFromQueue(index: Int) {
        val currentList = _currentQueue.value.toMutableList()
        if (index !in currentList.indices) return
        if (currentList.size == 1) {
            _currentQueue.value = emptyList()
            _currentTrack.value = null
            pause()
            controllerWrapper.removeMediaItem(0)
            return
        }
        currentList.removeAt(index)
        _currentQueue.value = currentList
        controllerWrapper.removeMediaItem(index)
    }

    fun clearUpcomingQueue() {
        val idx = controllerWrapper.currentMediaItemIndex.value
        val currentList = _currentQueue.value
        if (idx in currentList.indices && idx < currentList.lastIndex) {
            _currentQueue.value = currentList.take(idx + 1)
            controllerWrapper.clearUpcomingItems(idx)
        }
    }

    fun skipToQueueIndex(index: Int) {
        if (index in _currentQueue.value.indices) {
            controllerWrapper.skipToIndex(index, 0L)
        }
    }

    fun play() {
        controllerWrapper.play()
        PulseWidgetProvider.updateAllWidgets(context)
    }

    fun pause() {
        controllerWrapper.pause()
        PulseWidgetProvider.updateAllWidgets(context)
    }

    fun togglePlayPause() {
        controllerWrapper.togglePlayPause()
        PulseWidgetProvider.updateAllWidgets(context)
    }

    fun seekTo(position: Long) {
        controllerWrapper.seekTo(position)
    }

    fun seekForward(incrementMs: Long = 10_000L) {
        controllerWrapper.seekForward(incrementMs)
    }

    fun seekBack(decrementMs: Long = 10_000L) {
        controllerWrapper.seekBack(decrementMs)
    }

    fun skipToNext() {
        controllerWrapper.skipToNext()
    }

    fun skipToPrevious() {
        controllerWrapper.skipToPrevious()
    }

    fun toggleShuffle() {
        controllerWrapper.toggleShuffle()
    }

    fun cycleRepeatMode() {
        controllerWrapper.cycleRepeatMode()
    }

    fun setPlaybackSpeed(speed: Float) {
        controllerWrapper.setPlaybackSpeed(speed)
    }

    fun clearPlaybackError() {
        controllerWrapper.clearPlaybackError()
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        val list = _currentQueue.value.toMutableList()
        if (fromIndex in list.indices && toIndex in list.indices) {
            Collections.swap(list, fromIndex, toIndex)
            _currentQueue.value = list
            controllerWrapper.moveMediaItem(fromIndex, toIndex)
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _sleepTimerMinutesLeft.value = 0
            return
        }

        _sleepTimerMinutesLeft.value = minutes
        sleepTimerJob = scope.launch {
            var left = minutes
            while (left > 0) {
                delay(60 * 1000L)
                left--
                _sleepTimerMinutesLeft.value = left
            }
            pause()
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimerMinutesLeft.value = 0
    }

    // Audio Presets / DSP Controls
    fun setEqualizerEnabled(enabled: Boolean) {
        _isEqualizerEnabled.value = enabled
        equalizerProcessor.setEqualizerEnabled(enabled)
    }

    fun applyPreset(preset: EqualizerPreset) {
        _selectedPresetId.value = preset.id
        val updatedBands = _equalizerBands.value.mapIndexed { index, band ->
            val gain = if (index < preset.gainsDb.size) preset.gainsDb[index] else 0f
            band.copy(gainDb = gain)
        }
        _equalizerBands.value = updatedBands
        equalizerProcessor.setAllBandGains(preset.gainsDb)

        _bassBoost.value = preset.bassBoost
        equalizerProcessor.setBassBoost(preset.bassBoost)

        _virtualizer.value = preset.virtualizer
        equalizerProcessor.setVirtualizer(preset.virtualizer)
    }

    fun setBassBoost(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _bassBoost.value = clamped
        equalizerProcessor.setBassBoost(clamped)
    }

    fun resetEqualizerToFlat() {
        val flatPreset = EqualizerDefaults.PRESETS.first { it.id == "flat" }
        applyPreset(flatPreset)
    }

    fun release() {
        sleepTimerJob?.cancel()
        scope.cancel()
        controllerWrapper.release()
    }
}
