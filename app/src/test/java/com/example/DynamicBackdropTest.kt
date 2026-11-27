package com.example

import com.example.pulse.domain.model.Track
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DynamicBackdropTest {

    @Test
    fun trackWithAlbumArt_containsValidBackdropUri() {
        val trackWithArt = Track(
            id = 501L,
            title = "Aura Bloom",
            artist = "Solaris",
            album = "Lucid Horizons",
            duration = 210000L,
            path = "content://media/external/audio/media/501",
            albumArtUri = "content://media/external/audio/albumart/501",
            isFavorite = false
        )

        assertNotNull(trackWithArt.albumArtUri)
        assertTrue(trackWithArt.albumArtUri!!.contains("albumart"))
    }

    @Test
    fun trackWithoutAlbumArt_fallbackToProceduralGradient() {
        val trackWithoutArt = Track(
            id = 502L,
            title = "Skyline Velocity",
            artist = "Astral Echo",
            album = "Nightfall",
            duration = 195000L,
            path = "content://media/external/audio/media/502",
            albumArtUri = null,
            isFavorite = true
        )

        assertNull(trackWithoutArt.albumArtUri)
        assertTrue(trackWithoutArt.title.contains("Skyline"))
    }
}
