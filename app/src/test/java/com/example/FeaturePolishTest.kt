package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.core.app.ApplicationProvider
import com.example.pulse.data.local.PlayerPreferences
import com.example.pulse.domain.model.ArtistPlayStat
import com.example.pulse.domain.model.MusicWrapped
import com.example.pulse.domain.model.Track
import com.example.pulse.playback.equalizer.EqualizerAudioProcessor
import com.example.pulse.ui.share.ShareCardGenerator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FeaturePolishTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun shareCardGenerator_rendersWrappedAndLyricCardsAndCreatesShareIntent() {
        val sampleTrack = Track(
            id = 11L,
            title = "Monochrome Skyline",
            artist = "Nova Pulse",
            album = "Afterglow",
            duration = 210_000L,
            path = "/music/skyline.mp3",
            albumArtUri = null,
            playCount = 18
        )
        val wrapped = MusicWrapped(
            periodTitle = "December 2026 Wrapped",
            isAnnual = false,
            year = 2026,
            monthName = "December",
            totalMinutesListened = 340,
            totalTracksPlayed = 92,
            topTracks = listOf(sampleTrack),
            topArtists = listOf(ArtistPlayStat("Nova Pulse", 45, 4)),
            topVibes = listOf("Late Night Sessions"),
            personalityTitle = "The Night Owl Listener",
            personalityDescription = "Late hour monochrome cadence.",
            personalityBadgeEmoji = "☾",
            peakListeningHour = "Late Night · 11 PM",
            replayIndexScore = 72,
            uniqueTracksCount = 26,
            activeDaysCount = 19,
            topAlbum = "Afterglow",
            currentStreakDays = 5,
            longestStreakDays = 9,
            milestones = listOf("9-Day Listening Streak")
        )

        val darkWrappedBmp = ShareCardGenerator.renderWrappedCardBitmap(wrapped, isDarkTheme = true)
        val lightWrappedBmp = ShareCardGenerator.renderWrappedCardBitmap(wrapped, isDarkTheme = false)
        assertEquals(1080, darkWrappedBmp.width)
        assertEquals(1350, darkWrappedBmp.height)
        assertEquals(1080, lightWrappedBmp.width)

        val lyricBmp = ShareCardGenerator.renderLyricCardBitmap(
            track = sampleTrack,
            lyricLines = listOf("Echoes through the quiet lights", "Monochrome horizon in our eyes"),
            isDarkTheme = true
        )
        assertEquals(1080, lyricBmp.width)
        assertEquals(1350, lyricBmp.height)

        val chooserIntent = ShareCardGenerator.saveBitmapAndCreateShareIntent(
            context = context,
            bitmap = darkWrappedBmp,
            filenamePrefix = "test_wrapped",
            shareSubject = wrapped.periodTitle
        )
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        val innerIntent = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(innerIntent)
        assertEquals("image/png", innerIntent?.type)
        assertNotNull(innerIntent?.getParcelableExtra(Intent.EXTRA_STREAM))
    }

    @Test
    fun volumeNormalization_boostsQuietSignalSafelyWithoutClipping() {
        val processor = EqualizerAudioProcessor()
        processor.setEqualizerEnabled(false)
        processor.setVolumeNormalizationEnabled(true)
        processor.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val quietAmplitude: Short = 1600 // ~0.049 linear RMS (quiet track)
        val frames = 512
        var maxAbsOut = 0

        // Feed ~24 consecutive audio frames (~0.28s at 44.1kHz) so the smooth AGC envelope converges without pumping
        repeat(24) {
            val input = ByteBuffer.allocateDirect(frames * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
            repeat(frames * 2) {
                input.putShort(quietAmplitude)
            }
            input.flip()

            processor.queueInput(input)
            val out = processor.getOutput()
            while (out.hasRemaining()) {
                val sample = abs(out.short.toInt())
                if (sample > maxAbsOut) maxAbsOut = sample
            }
        }
        // Quiet input (~1600) should be lifted noticeably above original amplitude and remain safely below clipping
        assertTrue("Expected boosted RMS gain, got $maxAbsOut", maxAbsOut > quietAmplitude + 200)
        assertTrue("Expected no digital clipping, got $maxAbsOut", maxAbsOut <= 32767)
    }

    @Test
    fun playerPreferences_persistsVolumeNormalizationFlag() = runBlocking {
        val prefs = PlayerPreferences(context)
        prefs.setVolumeNormalizationEnabled(true)
        assertTrue(prefs.isVolumeNormalizationEnabled.first())

        prefs.setVolumeNormalizationEnabled(false)
        assertFalse(prefs.isVolumeNormalizationEnabled.first())
    }
}
