package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.example.pulse.playback.MediaControllerWrapper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MediaControllerWrapperTest {

    private lateinit var context: Context
    private lateinit var player: ExoPlayer
    private lateinit var wrapper: MediaControllerWrapper
    private var connectCalls = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        player = ExoPlayer.Builder(context).build()
        connectCalls = 0
        wrapper = MediaControllerWrapper(context, onConnectOverride = { connectCalls++ })
    }

    @After
    fun tearDown() {
        wrapper.release()
        player.release()
    }

    @Test
    fun commandsQueuedBeforeConnection_executeWhenPlayerAttaches() {
        val items = listOf(
            MediaItem.Builder().setMediaId("1").setUri("https://example.com/1.mp3").build(),
            MediaItem.Builder().setMediaId("2").setUri("https://example.com/2.mp3").build()
        )

        // Issue commands before attaching player
        wrapper.setPlaylistAndPlay(items, startIndex = 0)
        wrapper.setShuffleModeEnabled(true)
        wrapper.setRepeatMode(Player.REPEAT_MODE_ALL)
        wrapper.setPlaybackSpeed(1.5f)

        assertFalse(wrapper.isConnected.value)
        assertEquals(4, connectCalls)

        // Simulate MediaController async connection resolving
        wrapper.attachPlayerInternal(player)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(wrapper.isConnected.value)
        assertEquals("1", wrapper.currentMediaId.value)
        assertTrue(wrapper.shuffleEnabled.value)
        assertEquals(Player.REPEAT_MODE_ALL, wrapper.repeatMode.value)
        assertEquals(1.5f, wrapper.playbackSpeed.value, 0.01f)
    }

    @Test
    fun playbackCommands_updatePlayerAndStateFlows() {
        val items = listOf(
            MediaItem.Builder().setMediaId("10").setUri("https://example.com/a.mp3").build(),
            MediaItem.Builder().setMediaId("20").setUri("https://example.com/b.mp3").build(),
            MediaItem.Builder().setMediaId("30").setUri("https://example.com/c.mp3").build()
        )

        wrapper.attachPlayerInternal(player)
        wrapper.setPlaylistAndPlay(items, startIndex = 0)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("10", wrapper.currentMediaId.value)
        assertTrue(player.playWhenReady)

        wrapper.pause()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.playWhenReady)
        assertFalse(wrapper.isPlaying.value)

        wrapper.play()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(player.playWhenReady)

        wrapper.seekTo(12_000L)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(12_000L, wrapper.playbackPosition.value)

        wrapper.skipToNext()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("20", wrapper.currentMediaId.value)

        wrapper.skipToPrevious()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("10", wrapper.currentMediaId.value)
    }

    @Test
    fun connect_isIdempotentAcrossConfigurationChanges() {
        val item = MediaItem.Builder().setMediaId("99").setUri("https://example.com/99.mp3").build()
        wrapper.attachPlayerInternal(player)
        wrapper.setPlaylistAndPlay(listOf(item), startIndex = 0)
        shadowOf(Looper.getMainLooper()).idle()

        val callsBefore = connectCalls

        // Calling connect() again (e.g. after Activity recreation) must preserve existing connection & item
        wrapper.connect()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(callsBefore, connectCalls)
        assertTrue(wrapper.isConnected.value)
        assertEquals("99", wrapper.currentMediaId.value)
    }

    @Test
    fun queueManagement_insertsReordersRemovesAndClearsUpcomingItems() {
        val item1 = MediaItem.Builder().setMediaId("1").setUri("https://example.com/1.mp3").build()
        val item2 = MediaItem.Builder().setMediaId("2").setUri("https://example.com/2.mp3").build()
        val item3 = MediaItem.Builder().setMediaId("3").setUri("https://example.com/3.mp3").build()
        val item4 = MediaItem.Builder().setMediaId("4").setUri("https://example.com/4.mp3").build()

        wrapper.attachPlayerInternal(player)
        wrapper.setPlaylistAndPlay(listOf(item1, item2), startIndex = 0)
        shadowOf(Looper.getMainLooper()).idle()

        // Play Next -> insert at index 1
        wrapper.addMediaItem(item3, index = 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(3, player.mediaItemCount)
        assertEquals("3", player.getMediaItemAt(1).mediaId)

        // Add to Queue -> append to end
        wrapper.addMediaItem(item4, index = null)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(4, player.mediaItemCount)
        assertEquals("4", player.getMediaItemAt(3).mediaId)

        // Move item4 from index 3 to index 1
        wrapper.moveMediaItem(3, 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("4", player.getMediaItemAt(1).mediaId)

        // Remove item at index 2
        wrapper.removeMediaItem(2)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(3, player.mediaItemCount)

        // Clear upcoming items after index 0
        wrapper.clearUpcomingItems(currentIndex = 0)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, player.mediaItemCount)
        assertEquals("1", player.getMediaItemAt(0).mediaId)
    }
}
