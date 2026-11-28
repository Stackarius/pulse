package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.example.pulse.data.local.PlayerPreferences
import com.example.pulse.domain.model.MusicWrapped
import com.example.pulse.domain.model.PlaybackHistoryEvent
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.PlaytimeStats
import com.example.pulse.domain.model.Track
import com.example.pulse.domain.repository.MusicRepository
import com.example.pulse.playback.MediaControllerWrapper
import com.example.pulse.playback.PlaybackConnection
import com.example.pulse.ui.components.TrackTagCleaner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LibraryAndPlaybackFeaturesTest {

    private lateinit var context: Context
    private lateinit var player: ExoPlayer
    private lateinit var wrapper: MediaControllerWrapper
    private lateinit var playbackConnection: PlaybackConnection
    private lateinit var preferences: PlayerPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        player = ExoPlayer.Builder(context).build()
        wrapper = MediaControllerWrapper(context, onConnectOverride = {})
        preferences = PlayerPreferences(context)
        playbackConnection = PlaybackConnection(
            context = context,
            musicRepository = NoOpMusicRepository(),
            controllerWrapper = wrapper,
            playerPreferences = preferences
        )
    }

    @After
    fun tearDown() {
        playbackConnection.release()
        player.release()
    }

    @Test
    fun trackTagCleaner_stripsExtensionsNoiseAndSplitsArtist() {
        val cleaned = TrackTagCleaner.clean(
            rawTitle = "01 - The Weeknd - Blinding_Lights (Official Audio).mp3",
            rawArtist = "Unknown Artist",
            rawAlbum = "  After   Hours "
        )

        assertEquals("The Weeknd", cleaned.artist)
        assertEquals("Blinding Lights", cleaned.title)
        assertEquals("After Hours", cleaned.album)

        val underscoreCleaned = TrackTagCleaner.clean(
            rawTitle = "04. Midnight_City_[Official Music Video].flac",
            rawArtist = "M83",
            rawAlbum = "Hurry Up"
        )
        assertEquals("Midnight City", underscoreCleaned.title)
        assertEquals("M83", underscoreCleaned.artist)

        val numericTitle = TrackTagCleaner.clean(
            rawTitle = "1999",
            rawArtist = "Prince",
            rawAlbum = "1999"
        )
        assertEquals("1999", numericTitle.title)
    }

    @Test
    fun setPlaylistAndPrepare_restoresPositionWithoutAutoPlay() {
        val items = listOf(
            MediaItem.Builder().setMediaId("1").setUri("https://example.com/1.mp3").build(),
            MediaItem.Builder().setMediaId("2").setUri("https://example.com/2.mp3").build()
        )

        wrapper.attachPlayerInternal(player)
        wrapper.setPlaylistAndPrepare(items, startIndex = 1, startPositionMs = 45_000L)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("2", wrapper.currentMediaId.value)
        assertFalse(player.playWhenReady)
        assertFalse(wrapper.isPlaying.value)
    }

    @Test
    fun abLoop_setsSwapsAndClearsOnTrackChange() {
        val track1 = Track(1L, "Track One", "Artist", "Album", 240_000L, "/music/1.mp3", null)
        val track2 = Track(2L, "Track Two", "Artist", "Album", 240_000L, "/music/2.mp3", null)

        wrapper.attachPlayerInternal(player)
        playbackConnection.playTrack(track1, listOf(track1, track2))
        shadowOf(Looper.getMainLooper()).idle()

        playbackConnection.setLoopPointA(15_000L)
        playbackConnection.setLoopPointB(45_000L)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(15_000L, playbackConnection.loopPointAMs.value)
        assertEquals(45_000L, playbackConnection.loopPointBMs.value)

        // Setting B before A swaps bounds cleanly
        playbackConnection.setLoopPointA(60_000L)
        playbackConnection.setLoopPointB(20_000L)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(20_000L, playbackConnection.loopPointAMs.value)
        assertEquals(60_000L, playbackConnection.loopPointBMs.value)

        // Switching track resets A-B loop
        playbackConnection.playTrack(track2, listOf(track1, track2))
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(playbackConnection.loopPointAMs.value)
        assertNull(playbackConnection.loopPointBMs.value)
    }

    @Test
    fun playerPreferences_persistsFiltersAndResumePositions() = runBlocking {
        preferences.setMinTrackDurationSeconds(60)
        preferences.toggleBlacklistedFolder("/storage/emulated/0/WhatsApp Audio")
        preferences.saveTrackResumePosition(trackId = 77L, positionMs = 125_000L, durationMs = 600_000L)

        assertEquals(60, preferences.minTrackDurationSeconds.first())
        assertTrue("/storage/emulated/0/WhatsApp Audio" in preferences.blacklistedFolders.first())
        assertEquals(125_000L, preferences.trackResumePositions.first()[77L])

        // Near-end position clears stored resume point
        preferences.saveTrackResumePosition(trackId = 77L, positionMs = 598_000L, durationMs = 600_000L)
        assertFalse(77L in preferences.trackResumePositions.first())

        preferences.setMinTrackDurationSeconds(0)
        preferences.clearBlacklistedFolders()
        assertEquals(0, preferences.minTrackDurationSeconds.first())
        assertTrue(preferences.blacklistedFolders.first().isEmpty())
    }

    private class NoOpMusicRepository : MusicRepository {
        override fun getAllTracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun getRecentlyAddedTracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun getMostPlayedTracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun getFavoriteTracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun getRecentlyPlayedTracks(limit: Int): Flow<List<Track>> = flowOf(emptyList())
        override fun searchTracks(query: String): Flow<List<Track>> = flowOf(emptyList())
        override suspend fun getTrackById(id: Long): Track? = null
        override suspend fun toggleFavorite(trackId: Long, isFavorite: Boolean) = Unit
        override suspend fun markTrackPlayed(trackId: Long) = Unit
        override suspend fun updateTrackLyrics(trackId: Long, lyrics: String?) = Unit
        override suspend fun updateTrackMetadata(trackId: Long, title: String, artist: String, album: String) = Unit
        override suspend fun updateTrackArtwork(trackId: Long, albumArtUri: String?) = Unit
        override fun getAllPlaylists(): Flow<List<Playlist>> = flowOf(emptyList())
        override fun getTracksForPlaylist(playlistId: Long): Flow<List<Track>> = flowOf(emptyList())
        override suspend fun createPlaylist(name: String): Long = 0L
        override suspend fun deletePlaylist(playlistId: Long) = Unit
        override suspend fun saveTrack(track: Track) = Unit
        override suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) = Unit
        override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) = Unit
        override suspend fun generateRecentlyPlayedPlaylist(customName: String, limit: Int): Long = 0L
        override suspend fun generateMostPlayedPlaylist(customName: String, limit: Int): Long = 0L
        override suspend fun generateSmartPlaylistFromTracks(name: String, tracks: List<Track>): Long = 0L
        override suspend fun getRecentPlaybackEvents(limit: Int): List<PlaybackHistoryEvent> = emptyList()
        override fun getPlaytimeStats(): Flow<PlaytimeStats> = flowOf(PlaytimeStats())
        override suspend fun getMusicWrapped(isAnnual: Boolean, year: Int, monthIndex: Int?): MusicWrapped {
            throw UnsupportedOperationException()
        }
        override suspend fun scanLocalMusic(): Result<Int> = Result.success(0)
        override suspend fun getTracksWithMissingLyrics(): List<Track> = emptyList()
        override suspend fun fetchAndStoreLyrics(trackId: Long): Result<String?> = Result.success(null)
        override fun getTracksWithLyricsCount(): Flow<Int> = flowOf(0)
        override fun getTotalTracksCount(): Flow<Int> = flowOf(0)
    }
}
