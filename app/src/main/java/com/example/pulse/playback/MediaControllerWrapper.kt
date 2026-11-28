package com.example.pulse.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lifecycle-safe Media3 [MediaController] wrapper that manages connection to
 * [PlaybackService] (MediaSessionService) and persists across configuration changes.
 *
 * - Maintains a single active [MediaController] / [ListenableFuture] across Activity
 *   recreations when hosted in Application or ViewModel scope, and makes repeated
 *   [connect] calls idempotent.
 * - Queues playback commands issued while the controller is still connecting asynchronously
 *   and executes them in order once bound to the [androidx.media3.session.MediaSession].
 */
class MediaControllerWrapper(
    private val context: Context,
    @get:VisibleForTesting
    internal val onConnectOverride: (() -> Unit)? = null
) {
    private val tag = "MediaControllerWrapper"
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var activePlayer: Player? = null
    private var positionTrackerJob: Job? = null

    private val pendingCommands = mutableListOf<(Player) -> Unit>()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackState = MutableStateFlow(Player.STATE_IDLE)
    val playbackState: StateFlow<Int> = _playbackState.asStateFlow()

    private val _currentMediaId = MutableStateFlow<String?>(null)
    val currentMediaId: StateFlow<String?> = _currentMediaId.asStateFlow()

    private val _currentMediaItemIndex = MutableStateFlow(0)
    val currentMediaItemIndex: StateFlow<Int> = _currentMediaItemIndex.asStateFlow()

    private val _playbackPosition = MutableStateFlow(0L)
    val playbackPosition: StateFlow<Long> = _playbackPosition.asStateFlow()

    private val _playbackDuration = MutableStateFlow(0L)
    val playbackDuration: StateFlow<Long> = _playbackDuration.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            activePlayer?.let { syncFromPlayer(it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _playbackState.value = playbackState
            activePlayer?.let { syncFromPlayer(it) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _currentMediaId.value = mediaItem?.mediaId
            activePlayer?.let { syncFromPlayer(it) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _shuffleEnabled.value = shuffleModeEnabled
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatMode.value = repeatMode
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _playbackSpeed.value = playbackParameters.speed
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(tag, "Playback error: ${error.errorCodeName} - ${error.message}", error)
            _playbackError.value = error.localizedMessage ?: "Unable to play this audio source"
            _isPlaying.value = false
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            Log.w(tag, "MediaController disconnected from PlaybackService")
            detachCurrentPlayer()
        }
    }

    init {
        startPositionTracker()
    }

    /**
     * Connects to [PlaybackService] if not already connected or connecting.
     * Safe to call across configuration changes without disrupting active playback.
     */
    fun connect() {
        if (activePlayer != null || controllerFuture != null) {
            activePlayer?.let { syncFromPlayer(it) }
            return
        }

        onConnectOverride?.let {
            it.invoke()
            return
        }

        if (android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            Log.d(tag, "Skipping MediaController service bind in Robolectric test environment")
            return
        }

        val sessionToken = SessionToken(
            context.applicationContext,
            ComponentName(context.applicationContext, PlaybackService::class.java)
        )

        val future = MediaController.Builder(context.applicationContext, sessionToken)
            .setListener(controllerListener)
            .buildAsync()

        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    attachPlayerInternal(controller)
                } catch (e: Exception) {
                    Log.e(tag, "Failed to connect MediaController", e)
                    controllerFuture = null
                    _isConnected.value = false
                    pendingCommands.clear()
                }
            },
            ContextCompat.getMainExecutor(context.applicationContext)
        )
    }

    /**
     * Attaches a [Player] instance directly (used by [connect] with [MediaController]
     * and available for unit tests).
     */
    @VisibleForTesting
    internal fun attachPlayerInternal(player: Player) {
        if (activePlayer === player) {
            syncFromPlayer(player)
            return
        }

        activePlayer?.removeListener(playerListener)
        activePlayer = player
        player.addListener(playerListener)
        _isConnected.value = true
        syncFromPlayer(player)

        if (pendingCommands.isNotEmpty()) {
            val queued = pendingCommands.toList()
            pendingCommands.clear()
            queued.forEach { command -> command(player) }
            syncFromPlayer(player)
        }
    }

    private fun detachCurrentPlayer() {
        activePlayer?.removeListener(playerListener)
        activePlayer = null
        controllerFuture = null
        _isConnected.value = false
    }

    private fun syncFromPlayer(player: Player) {
        _isPlaying.value = player.isPlaying
        _playbackState.value = player.playbackState
        _currentMediaId.value = player.currentMediaItem?.mediaId
        _currentMediaItemIndex.value = player.currentMediaItemIndex
        _playbackPosition.value = player.currentPosition.coerceAtLeast(0L)
        _playbackDuration.value = player.duration.coerceAtLeast(0L)
        _shuffleEnabled.value = player.shuffleModeEnabled
        _repeatMode.value = player.repeatMode
        _playbackSpeed.value = player.playbackParameters.speed
    }

    private fun startPositionTracker() {
        positionTrackerJob?.cancel()
        positionTrackerJob = scope.launch {
            while (isActive) {
                activePlayer?.let { player ->
                    if (player.isPlaying) {
                        _playbackPosition.value = player.currentPosition.coerceAtLeast(0L)
                        val dur = player.duration
                        if (dur > 0L) {
                            _playbackDuration.value = dur
                        }
                    }
                }
                delay(60L)
            }
        }
    }

    private inline fun withController(crossinline action: (Player) -> Unit) {
        val player = activePlayer
        if (player != null) {
            action(player)
        } else {
            pendingCommands.add { resolvedPlayer -> action(resolvedPlayer) }
            connect()
        }
    }

    fun setPlaylistAndPlay(
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L
    ) {
        _playbackError.value = null
        withController { player ->
            val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            player.setMediaItems(mediaItems, safeIndex, startPositionMs)
            player.prepare()
            player.play()
            syncFromPlayer(player)
        }
    }

    fun setPlaylistAndPrepare(
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L
    ) {
        _playbackError.value = null
        withController { player ->
            val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
            player.setMediaItems(mediaItems, safeIndex, startPositionMs.coerceAtLeast(0L))
            player.prepare()
            player.pause()
            syncFromPlayer(player)
        }
    }

    fun play() {
        _playbackError.value = null
        withController { player ->
            if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                player.prepare()
            } else if (player.playbackState == Player.STATE_ENDED && player.mediaItemCount > 0) {
                player.seekTo(0)
            }
            player.play()
            _isPlaying.value = player.isPlaying || player.playWhenReady
        }
    }

    fun pause() {
        withController { player ->
            player.pause()
            _isPlaying.value = false
        }
    }

    fun togglePlayPause() {
        withController { player ->
            if (player.isPlaying) {
                player.pause()
                _isPlaying.value = false
            } else {
                if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    player.prepare()
                }
                player.play()
                _isPlaying.value = true
            }
        }
    }

    fun seekTo(positionMs: Long) {
        withController { player ->
            val duration = player.duration
            val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
            player.seekTo(clamped)
            _playbackPosition.value = clamped
        }
    }

    fun seekForward(incrementMs: Long = 10_000L) {
        withController { player ->
            val duration = player.duration
            val target = player.currentPosition + incrementMs
            val clamped = if (duration > 0L) target.coerceIn(0L, duration) else target.coerceAtLeast(0L)
            player.seekTo(clamped)
            _playbackPosition.value = clamped
        }
    }

    fun seekBack(decrementMs: Long = 10_000L) {
        withController { player ->
            val clamped = (player.currentPosition - decrementMs).coerceAtLeast(0L)
            player.seekTo(clamped)
            _playbackPosition.value = clamped
        }
    }

    fun skipToNext() {
        withController { player ->
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            } else if (player.repeatMode == Player.REPEAT_MODE_ALL && player.mediaItemCount > 0) {
                player.seekTo(0, 0L)
            }
            syncFromPlayer(player)
        }
    }

    fun skipToPrevious() {
        withController { player ->
            if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
            } else {
                player.seekTo(0L)
                _playbackPosition.value = 0L
            }
            syncFromPlayer(player)
        }
    }

    fun skipToIndex(index: Int, positionMs: Long = 0L) {
        withController { player ->
            if (index in 0 until player.mediaItemCount) {
                player.seekTo(index, positionMs)
                player.play()
                syncFromPlayer(player)
            }
        }
    }

    fun setShuffleModeEnabled(enabled: Boolean) {
        withController { player ->
            player.shuffleModeEnabled = enabled
            _shuffleEnabled.value = enabled
        }
    }

    fun toggleShuffle() {
        withController { player ->
            val next = !player.shuffleModeEnabled
            player.shuffleModeEnabled = next
            _shuffleEnabled.value = next
        }
    }

    fun setRepeatMode(repeatMode: Int) {
        withController { player ->
            player.repeatMode = repeatMode
            _repeatMode.value = repeatMode
        }
    }

    fun cycleRepeatMode() {
        withController { player ->
            val nextMode = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            player.repeatMode = nextMode
            _repeatMode.value = nextMode
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        withController { player ->
            player.playbackParameters = PlaybackParameters(clamped)
            _playbackSpeed.value = clamped
        }
    }

    fun moveMediaItem(fromIndex: Int, toIndex: Int) {
        withController { player ->
            if (fromIndex in 0 until player.mediaItemCount && toIndex in 0 until player.mediaItemCount) {
                player.moveMediaItem(fromIndex, toIndex)
                _currentMediaItemIndex.value = player.currentMediaItemIndex
            }
        }
    }

    fun addMediaItem(mediaItem: MediaItem, index: Int? = null) {
        withController { player ->
            if (index != null) {
                val safeIndex = index.coerceIn(0, player.mediaItemCount)
                player.addMediaItem(safeIndex, mediaItem)
            } else {
                player.addMediaItem(mediaItem)
            }
            if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                player.prepare()
            }
            _currentMediaItemIndex.value = player.currentMediaItemIndex
        }
    }

    fun removeMediaItem(index: Int) {
        withController { player ->
            if (index in 0 until player.mediaItemCount) {
                player.removeMediaItem(index)
                syncFromPlayer(player)
            }
        }
    }

    fun clearUpcomingItems(currentIndex: Int) {
        withController { player ->
            val removeStart = (currentIndex + 1).coerceAtLeast(0)
            if (removeStart < player.mediaItemCount) {
                player.removeMediaItems(removeStart, player.mediaItemCount)
                syncFromPlayer(player)
            }
        }
    }

    fun setVolume(volume: Float) {
        try {
            val player = activePlayer ?: return
            if (player.isCommandAvailable(Player.COMMAND_SET_VOLUME)) {
                player.volume = volume.coerceIn(0f, 1f)
            }
        } catch (e: Exception) {
            Log.w(tag, "Unable to set volume on player", e)
        }
    }

    fun clearPlaybackError() {
        _playbackError.value = null
    }

    /**
     * Releases the [MediaController] future and clears listeners.
     * Should only be called when the owning lifecycle (e.g. Application / ViewModel) is permanently destroyed.
     */
    fun release() {
        positionTrackerJob?.cancel()
        scope.cancel()
        pendingCommands.clear()
        activePlayer?.removeListener(playerListener)
        activePlayer = null
        controllerFuture?.let { future ->
            MediaController.releaseFuture(future)
        }
        controllerFuture = null
        _isConnected.value = false
    }
}
