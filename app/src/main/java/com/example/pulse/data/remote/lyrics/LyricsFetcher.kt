package com.example.pulse.data.remote.lyrics

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LyricsFetcher(
    private val lrclibApi: LrclibApi = LyricsApiClient.lrclibApi,
    private val lyricsOvhApi: LyricsOvhApi = LyricsApiClient.lyricsOvhApi
) {

    /**
     * Fetch lyrics for a track with multi-tier online strategy:
     * 1. LRCLIB exact get (provides synced timestamped lyrics)
     * 2. LRCLIB search fallback
     * 3. Lyrics.ovh fallback (plain text)
     */
    suspend fun fetchLyricsForTrack(
        title: String,
        artist: String,
        album: String? = null,
        durationMs: Long? = null
    ): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val cleanedTitle = cleanTrackTitle(title)
            val cleanedArtist = cleanArtistName(artist)
            val durationSec = durationMs?.let { (it / 1000).toInt() }

            // 1. Try LRCLIB exact query
            try {
                val lrclibResponse = lrclibApi.getLyrics(
                    trackName = cleanedTitle,
                    artistName = cleanedArtist,
                    albumName = album?.takeIf { it.isNotBlank() && !it.contains("Unknown", true) },
                    durationInSeconds = durationSec?.takeIf { it > 0 }
                )
                if (lrclibResponse.isSuccessful) {
                    val body = lrclibResponse.body()
                    val lyrics = body?.syncedLyrics?.takeIf { it.isNotBlank() }
                        ?: body?.plainLyrics?.takeIf { it.isNotBlank() }
                    if (!lyrics.isNullOrBlank()) {
                        return@withContext Result.success(lyrics.trim())
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "LRCLIB exact match failed for $cleanedTitle: ${e.message}")
            }

            // 2. Try LRCLIB search query
            try {
                val searchResponse = lrclibApi.searchLyrics(
                    trackName = cleanedTitle,
                    artistName = cleanedArtist
                )
                if (searchResponse.isSuccessful) {
                    val list = searchResponse.body().orEmpty()
                    val matched = list.firstOrNull {
                        !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()
                    }
                    if (matched != null) {
                        val lyrics = matched.syncedLyrics?.takeIf { it.isNotBlank() }
                            ?: matched.plainLyrics?.takeIf { it.isNotBlank() }
                        if (!lyrics.isNullOrBlank()) {
                            return@withContext Result.success(lyrics.trim())
                        }
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "LRCLIB search fallback failed for $cleanedTitle: ${e.message}")
            }

            // 3. Try Lyrics.ovh fallback
            try {
                val ovhResponse = lyricsOvhApi.getLyrics(
                    artist = cleanedArtist,
                    title = cleanedTitle
                )
                if (ovhResponse.isSuccessful) {
                    val body = ovhResponse.body()
                    val lyrics = body?.lyrics?.takeIf { it.isNotBlank() }
                    if (!lyrics.isNullOrBlank()) {
                        return@withContext Result.success(lyrics.trim())
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Lyrics.ovh fallback failed for $cleanedTitle: ${e.message}")
            }

            Result.success(null)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching lyrics for '$title' by '$artist'", e)
            Result.failure(e)
        }
    }

    private fun cleanTrackTitle(title: String): String {
        return title
            .replace(Regex("\\(.*?(official|audio|video|lyrics|remaster|hd|4k|feat|ft\\.).*?\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\[.*?(official|audio|video|lyrics|remaster|hd|4k|feat|ft\\.).*?\\]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(?i)\\b(feat\\.|ft\\.|featuring).*"), "")
            .replace(Regex("[_\\-]"), " ")
            .trim()
    }

    private fun cleanArtistName(artist: String): String {
        return artist
            .replace(Regex("(?i)\\b(feat\\.|ft\\.|featuring|,|&).*"), "")
            .replace("Unknown Artist", "")
            .trim()
    }

    companion object {
        private const val TAG = "LyricsFetcher"
    }
}
