package com.example

import android.app.Application
import com.example.pulse.data.remote.gemini.GeminiPlaylistService
import com.example.pulse.domain.model.PlaybackHistoryEvent
import com.example.pulse.domain.model.Track
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GeminiPlaylistServiceTest {

    private val sampleTracks = listOf(
        Track(
            id = 10001L,
            title = "Midnight Skyline",
            artist = "Nocturne",
            album = "Black & White",
            duration = 215000L,
            path = "content://media/10001",
            albumArtUri = null,
            playCount = 14,
            isFavorite = true,
            lyrics = "[00:05.00] Quiet streets under silver rain\n[00:12.00] Shadows drifting along the window pane"
        ),
        Track(
            id = 10002L,
            title = "Static Horizon",
            artist = "Monolith",
            album = "Minimal",
            duration = 198000L,
            path = "content://media/10002",
            albumArtUri = null,
            playCount = 8,
            isFavorite = false
        ),
        Track(
            id = 10003L,
            title = "Paper Cranes",
            artist = "Nocturne",
            album = "Black & White",
            duration = 240000L,
            path = "content://media/10003",
            albumArtUri = null,
            playCount = 3,
            isFavorite = true
        )
    )

    @Test
    fun buildHabitAndMetadataPrompt_includesTimeBucketsFavoritesLyricsAndHint() {
        val service = GeminiPlaylistService(apiKeyProvider = { "test-key" })
        val lateNightCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 15)
        }
        val events = listOf(
            PlaybackHistoryEvent(sampleTracks[0], lateNightCal.timeInMillis),
            PlaybackHistoryEvent(sampleTracks[1], lateNightCal.timeInMillis - 600_000L)
        )

        val prompt = service.buildHabitAndMetadataPrompt(
            libraryTracks = sampleTracks,
            recentEvents = events,
            moodOrActivityHint = "Late night coding",
            currentHourOfDay = 23
        )

        assertTrue(prompt.contains("Late Night"))
        assertTrue(prompt.contains("Midnight Skyline"))
        assertTrue(prompt.contains("Nocturne"))
        assertTrue(prompt.contains("Late night coding"))
        assertTrue(prompt.contains("Quiet streets under silver rain"))
        assertTrue(prompt.contains("\"id\":10001"))
    }

    @Test
    fun extractCandidateText_combinesCandidateParts() {
        val service = GeminiPlaylistService(apiKeyProvider = { "test-key" })
        val envelope = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "{\"title\":\"After Hours\", " },
                      { "text": "\"trackIds\":[10001,10002]}" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val extracted = service.extractCandidateText(envelope)
        assertNotNull(extracted)
        assertEquals("{\"title\":\"After Hours\", \"trackIds\":[10001,10002]}", extracted)

        assertNull(service.extractCandidateText("{}"))
    }

    @Test
    fun parseGeminiPlaylistPayload_stripsFencesAndFiltersInvalidOrDuplicateIds() {
        val service = GeminiPlaylistService(apiKeyProvider = { "test-key" })
        val rawModelOutput = """
            ```json
            {
              "title": "Monochrome Night Study",
              "detectedMood": "Reflective & Atmospheric",
              "habitSummary": "You gravitate toward Nocturne late at night.",
              "reasoning": "Combines your top repeated favorites with calm lyrical imagery.",
              "moodTags": ["Late Night", "Minimal", "Atmospheric"],
              "trackIds": [10003, 999999, 10001, 10003, "10002"]
            }
            ```
        """.trimIndent()

        val parsed = service.parseGeminiPlaylistPayload(rawModelOutput, sampleTracks)

        assertEquals("Monochrome Night Study", parsed.title)
        assertEquals("Reflective & Atmospheric", parsed.detectedMood)
        assertEquals("You gravitate toward Nocturne late at night.", parsed.habitSummary)
        assertEquals(listOf("Late Night", "Minimal", "Atmospheric"), parsed.moodTags)
        assertEquals(listOf(10003L, 10001L, 10002L), parsed.tracks.map { it.id })
    }

    @Test
    fun generateSmartPlaylist_failsExplicitlyWhenLibraryEmptyOrKeyMissing() = runTest {
        val serviceWithKey = GeminiPlaylistService(apiKeyProvider = { "test-key" })
        val emptyResult = serviceWithKey.generateSmartPlaylist(
            libraryTracks = emptyList(),
            recentEvents = emptyList()
        )
        assertTrue(emptyResult.isFailure)

        val serviceMissingKey = GeminiPlaylistService(apiKeyProvider = { "" })
        val missingKeyResult = serviceMissingKey.generateSmartPlaylist(
            libraryTracks = sampleTracks,
            recentEvents = emptyList()
        )
        assertTrue(missingKeyResult.isFailure)
        assertTrue(
            missingKeyResult.exceptionOrNull()?.message?.contains("GEMINI_API_KEY") == true
        )
    }
}
