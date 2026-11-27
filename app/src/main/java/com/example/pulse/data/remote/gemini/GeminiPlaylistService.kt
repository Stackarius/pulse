package com.example.pulse.data.remote.gemini

import android.util.Log
import com.example.BuildConfig
import com.example.pulse.domain.model.GeminiSmartPlaylist
import com.example.pulse.domain.model.PlaybackHistoryEvent
import com.example.pulse.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Generates smart playlists using the Gemini API by analyzing the user's
 * listening habits (play counts, time-of-day history, favorites, artist affinity)
 * and mood cues inferred from track metadata (titles, artists, albums, lyrics).
 */
class GeminiPlaylistService(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build(),
    private val apiKeyProvider: () -> String = {
        try {
            BuildConfig.GEMINI_API_KEY
        } catch (_: Exception) {
            ""
        }
    }
) {
    private val tag = "GeminiPlaylistService"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val timestampRegex = """\[\d+:\d+(?:\.\d+)?\]""".toRegex()
    private val metadataTagRegex = """^\[(ti|ar|al|by|offset|re|ve|length):.*\]$""".toRegex(RegexOption.IGNORE_CASE)

    suspend fun generateSmartPlaylist(
        libraryTracks: List<Track>,
        recentEvents: List<PlaybackHistoryEvent>,
        moodOrActivityHint: String? = null,
        currentHourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Result<GeminiSmartPlaylist> = withContext(Dispatchers.IO) {
        if (libraryTracks.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Your music library is empty. Scan or import tracks first.")
            )
        }

        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext Result.failure(
                IllegalStateException("Gemini API key is missing. Add GEMINI_API_KEY in AI Studio Secrets.")
            )
        }

        val prompt = buildHabitAndMetadataPrompt(
            libraryTracks = libraryTracks,
            recentEvents = recentEvents,
            moodOrActivityHint = moodOrActivityHint,
            currentHourOfDay = currentHourOfDay
        )

        val requestPayload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.45)
                    put("topP", 0.9)
                    put("responseMimeType", "application/json")
                }
            )
        }

        try {
            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .post(requestPayload.toString().toRequestBody(jsonMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiError = parseGeminiErrorMessage(rawBody) ?: "HTTP ${response.code}"
                    Log.w(tag, "Gemini smart playlist request failed: $apiError")
                    return@withContext Result.failure(
                        IllegalStateException("Gemini API error: $apiError")
                    )
                }

                val candidateText = extractCandidateText(rawBody)
                    ?: return@withContext Result.failure(
                        IllegalStateException("Gemini returned an empty response.")
                    )

                val parsed = parseGeminiPlaylistPayload(candidateText, libraryTracks)
                return@withContext Result.success(parsed)
            }
        } catch (e: Exception) {
            Log.e(tag, "Gemini smart playlist generation failed", e)
            Result.failure(
                IllegalStateException(e.message ?: "Unable to generate smart playlist right now.")
            )
        }
    }

    internal fun buildHabitAndMetadataPrompt(
        libraryTracks: List<Track>,
        recentEvents: List<PlaybackHistoryEvent>,
        moodOrActivityHint: String?,
        currentHourOfDay: Int
    ): String {
        val timeBucketNow = classifyHourBucket(currentHourOfDay)
        val prioritizedTracks = libraryTracks
            .sortedWith(
                compareByDescending<Track> { it.isFavorite }
                    .thenByDescending { it.playCount }
                    .thenByDescending { it.lastPlayed }
            )
            .take(60)

        val topPlayedSummary = libraryTracks
            .filter { it.playCount > 0 }
            .sortedByDescending { it.playCount }
            .take(6)
            .joinToString("; ") { "\"${it.title}\" by ${it.artist} (${it.playCount} plays)" }
            .ifBlank { "No recorded play counts yet" }

        val topArtists = libraryTracks
            .groupBy { it.artist }
            .mapValues { (_, list) -> list.sumOf { it.playCount } }
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .joinToString(", ") { "${it.key} (${it.value} plays)" }
            .ifBlank { libraryTracks.map { it.artist }.distinct().take(5).joinToString(", ") }

        val favoriteSummary = libraryTracks
            .filter { it.isFavorite }
            .take(8)
            .joinToString("; ") { "\"${it.title}\" (${it.artist})" }
            .ifBlank { "None explicitly favorited yet" }

        val historyBuckets = recentEvents
            .groupingBy { event ->
                val cal = Calendar.getInstance().apply { timeInMillis = event.timestamp }
                classifyHourBucket(cal.get(Calendar.HOUR_OF_DAY))
            }
            .eachCount()

        val habitBucketSummary = if (historyBuckets.isEmpty()) {
            "No timestamped playback history yet; infer context from current session ($timeBucketNow) and library metadata."
        } else {
            historyBuckets.entries
                .sortedByDescending { it.value }
                .joinToString(", ") { "${it.key}: ${it.value} plays" }
        }

        val timeFmt = SimpleDateFormat("EEE HH:mm", Locale.US)
        val recentSequence = recentEvents
            .take(10)
            .joinToString("; ") { ev ->
                val whenStr = timeFmt.format(Date(ev.timestamp))
                "\"${ev.track.title}\" by ${ev.track.artist} [$whenStr]"
            }
            .ifBlank { "None yet" }

        val catalogJson = JSONArray()
        for (track in prioritizedTracks) {
            val lyricsSnippet = cleanLyricsSnippet(track.lyrics)
            catalogJson.put(
                JSONObject().apply {
                    put("id", track.id)
                    put("title", track.title)
                    put("artist", track.artist)
                    put("album", track.album)
                    put("durationSec", (track.duration / 1000L).coerceAtLeast(0L))
                    put("playCount", track.playCount)
                    put("favorite", track.isFavorite)
                    if (lyricsSnippet != null) {
                        put("lyricsSnippet", lyricsSnippet)
                    }
                }
            )
        }

        val desiredCount = libraryTracks.size.coerceIn(3, 12)
        val hintSection = if (!moodOrActivityHint.isNullOrBlank()) {
            "- Optional User Mood / Intent Hint: \"${moodOrActivityHint.trim()}\"\n"
        } else {
            "- Optional User Mood / Intent Hint: None (automatically infer the best mood and direction from listening habits and track metadata)\n"
        }

        return """
            You are an intelligent music curator for a minimalist high-fidelity music player.
            Analyze the user's listening habits and detect the prevailing emotional mood, atmosphere, and sonic texture from the library's track metadata (titles, artists, albums, durations, play counts, and available lyrics).

            LISTENING HABITS PROFILE:
            - Current Session Window: $timeBucketNow (hour=$currentHourOfDay)
            - Time-of-Day Listening Pattern: $habitBucketSummary
            - Top Repeated Tracks: $topPlayedSummary
            - Artist Affinity: $topArtists
            - Favorited Tracks: $favoriteSummary
            - Most Recent Sequence: $recentSequence
            $hintSection
            AVAILABLE LIBRARY CATALOG (JSON):
            $catalogJson

            TASK:
            1. Detect the dominant mood and energy arc from the track metadata and listening habits (plus user hint if provided).
            2. Summarize the user's listening habit pattern concisely in 1 sentence.
            3. Curate an ordered playlist of up to $desiredCount track IDs strictly chosen from AVAILABLE LIBRARY CATALOG above (only return IDs that exist in the catalog; order them for smooth emotional flow).
            4. Provide a concise, evocative monochrome editorial title (2-5 words, no emojis).

            Respond strictly as a single valid JSON object matching this exact schema:
            {
              "title": "Short Playlist Title",
              "detectedMood": "2-4 word detected mood",
              "habitSummary": "One concise sentence describing the detected listening habit.",
              "reasoning": "One or two concise sentences explaining how the metadata mood and listening habits shaped this track selection.",
              "moodTags": ["tag1", "tag2", "tag3"],
              "trackIds": [10001, 10002]
            }
        """.trimIndent()
    }

    internal fun extractCandidateText(responseJson: String): String? {
        return try {
            val root = JSONObject(responseJson)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
            val parts = content.optJSONArray("parts") ?: return null
            val builder = StringBuilder()
            for (i in 0 until parts.length()) {
                val partText = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                if (partText.isNotEmpty()) {
                    builder.append(partText)
                }
            }
            builder.toString().ifBlank { null }
        } catch (e: Exception) {
            Log.e(tag, "Failed to parse Gemini candidate envelope", e)
            null
        }
    }

    internal fun parseGeminiPlaylistPayload(
        rawModelText: String,
        libraryTracks: List<Track>
    ): GeminiSmartPlaylist {
        val cleaned = stripMarkdownFences(rawModelText)
        val json = JSONObject(cleaned)

        val title = json.optString("title", "Curated Mix").trim().ifBlank { "Curated Mix" }
        val detectedMood = json.optString("detectedMood", "Focused & Reflective")
            .trim()
            .ifBlank { "Focused & Reflective" }
        val habitSummary = json.optString("habitSummary", "Shaped by your recent listening rotation.")
            .trim()
            .ifBlank { "Shaped by your recent listening rotation." }
        val reasoning = json.optString("reasoning", "Selected from metadata mood cues and play history.")
            .trim()
            .ifBlank { "Selected from metadata mood cues and play history." }

        val moodTags = mutableListOf<String>()
        val tagsArray = json.optJSONArray("moodTags")
        if (tagsArray != null) {
            for (i in 0 until tagsArray.length()) {
                val tagItem = tagsArray.optString(i, "").trim()
                if (tagItem.isNotEmpty()) moodTags.add(tagItem)
            }
        }

        val tracksById = libraryTracks.associateBy { it.id }
        val selectedTracks = mutableListOf<Track>()
        val seenIds = mutableSetOf<Long>()
        val idsArray = json.optJSONArray("trackIds")
        if (idsArray != null) {
            for (i in 0 until idsArray.length()) {
                val rawId = idsArray.opt(i)
                val parsedId = when (rawId) {
                    is Number -> rawId.toLong()
                    is String -> rawId.trim().toLongOrNull()
                    else -> null
                }
                if (parsedId != null && seenIds.add(parsedId)) {
                    tracksById[parsedId]?.let { selectedTracks.add(it) }
                }
            }
        }

        if (selectedTracks.isEmpty()) {
            throw IllegalStateException("Gemini did not select any valid tracks from your library.")
        }

        return GeminiSmartPlaylist(
            title = title,
            detectedMood = detectedMood,
            habitSummary = habitSummary,
            reasoning = reasoning,
            moodTags = moodTags.take(4),
            tracks = selectedTracks,
            isSaved = false
        )
    }

    private fun parseGeminiErrorMessage(rawBody: String): String? {
        return try {
            val root = JSONObject(rawBody)
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun stripMarkdownFences(text: String): String {
        var clean = text.trim()
        if (clean.startsWith("```json")) {
            clean = clean.removePrefix("```json")
        } else if (clean.startsWith("```")) {
            clean = clean.removePrefix("```")
        }
        if (clean.endsWith("```")) {
            clean = clean.removeSuffix("```")
        }
        return clean.trim()
    }

    private fun cleanLyricsSnippet(lyrics: String?): String? {
        if (lyrics.isNullOrBlank()) return null
        val cleanedLines = lyrics
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !metadataTagRegex.matches(it) }
            .map { it.replace(timestampRegex, "").trim() }
            .filter { it.isNotEmpty() }
            .take(3)
            .joinToString(" / ")
        return cleanedLines.take(140).ifBlank { null }
    }

    private fun classifyHourBucket(hour: Int): String = when (hour) {
        in 5..11 -> "Morning"
        in 12..16 -> "Afternoon"
        in 17..21 -> "Evening"
        else -> "Late Night"
    }
}
