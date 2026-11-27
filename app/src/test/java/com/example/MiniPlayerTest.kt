package com.example

import com.example.pulse.domain.model.Track
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MiniPlayerTest {

    @Test
    fun trackModel_createsValidSampleData() {
        val track = Track(
            id = 101L,
            title = "Midnight Odyssey",
            artist = "Aether",
            album = "Cosmic Reverie",
            duration = 240000L,
            path = "content://media/external/audio/media/101",
            albumArtUri = null,
            isFavorite = true
        )

        assertEquals("Midnight Odyssey", track.title)
        assertEquals("Aether", track.artist)
        assertEquals("Cosmic Reverie", track.album)
        assertEquals(240000L, track.duration)
        assertTrue(track.isFavorite)
    }

    @Test
    fun trackModel_convertsToMediaItem() {
        val track = Track(
            id = 202L,
            title = "Neon Dreams",
            artist = "Synthwave Collective",
            album = "Retro City",
            duration = 180000L,
            path = "content://media/external/audio/media/202",
            albumArtUri = "https://example.com/art.jpg",
            isFavorite = false
        )

        val mediaItem = track.toMediaItem()
        assertEquals("202", mediaItem.mediaId)
        assertEquals("Neon Dreams", mediaItem.mediaMetadata.title.toString())
        assertEquals("Synthwave Collective", mediaItem.mediaMetadata.artist.toString())
    }
}
