package com.example

import com.example.pulse.ui.screens.parseLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSyncTest {

    @Test
    fun parseLyrics_parsesStandardAndColonTimestampsAndSorts() {
        val raw = """
            [ti:Test Song]
            [00:25:50] Second line
            [00:10.25] First line
            [00:40.00][01:15.00] Repeated chorus
        """.trimIndent()

        val parsed = parseLyrics(raw, songDurationMs = 120_000L)
        assertEquals(4, parsed.size)
        assertEquals(10_250L, parsed[0].timestampMs)
        assertEquals("First line", parsed[0].text)
        assertEquals(25_500L, parsed[1].timestampMs)
        assertEquals("Second line", parsed[1].text)
        assertEquals(40_000L, parsed[2].timestampMs)
        assertEquals("Repeated chorus", parsed[2].text)
        assertEquals(75_000L, parsed[3].timestampMs)
        assertEquals("Repeated chorus", parsed[3].text)
    }

    @Test
    fun parseLyrics_appliesLrcOffsetTag() {
        val raw = """
            [offset:500]
            [00:05.00] Line one
            [00:00.20] Intro
        """.trimIndent()

        val parsed = parseLyrics(raw)
        assertEquals(2, parsed.size)
        assertEquals(0L, parsed[0].timestampMs)
        assertEquals("Intro", parsed[0].text)
        assertEquals(4_500L, parsed[1].timestampMs)
        assertEquals("Line one", parsed[1].text)
    }

    @Test
    fun parseLyrics_untimedLyricsDistributeWithinSongDuration() {
        val raw = (1..20).joinToString("\n") { "Lyric line number $it with enough words to read" }
        val durationMs = 45_000L

        val parsed = parseLyrics(raw, songDurationMs = durationMs)
        assertEquals(20, parsed.size)
        assertTrue(parsed.first().timestampMs >= 0L)
        assertTrue(parsed.last().timestampMs < durationMs)
        for (i in 1 until parsed.size) {
            assertTrue(parsed[i].timestampMs > parsed[i - 1].timestampMs)
        }
    }
}
