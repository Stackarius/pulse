package com.example

import androidx.media3.common.Player
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.Track
import com.example.pulse.voice.VoiceCommand
import com.example.pulse.voice.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandParserTest {

    private val sampleTracks = listOf(
        Track(
            id = 1L,
            title = "Blinding Lights (Official Audio)",
            artist = "The Weeknd",
            album = "After Hours",
            duration = 200_000L,
            path = "/music/blinding_lights.mp3",
            albumArtUri = null
        ),
        Track(
            id = 2L,
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            duration = 230_000L,
            path = "/music/starboy.mp3",
            albumArtUri = null
        ),
        Track(
            id = 3L,
            title = "Midnight Rain",
            artist = "Taylor Swift",
            album = "Midnights",
            duration = 175_000L,
            path = "/music/midnight_rain.mp3",
            albumArtUri = null
        )
    )

    private val samplePlaylists = listOf(
        Playlist(id = 10L, name = "Late Night Drive", trackCount = 12, isSmart = false, createdAt = 1000L)
    )

    @Test
    fun parse_handlesSpokenNumbersForSeekTimerRepeatAndSpeed() {
        assertEquals(
            VoiceCommand.SeekRelative(30),
            VoiceCommandParser.parse("fast forward thirty seconds", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetSleepTimer(25),
            VoiceCommandParser.parse("sleep in twenty five minutes", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetRepeat(Player.REPEAT_MODE_ONE),
            VoiceCommandParser.parse("repeat one", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetPlaybackSpeed(1.5f),
            VoiceCommandParser.parse("set speed to one point five", sampleTracks, samplePlaylists)
        )
    }

    @Test
    fun parse_handlesContractionsFillersAndSttHomophones() {
        assertEquals(
            VoiceCommand.WhatIsPlaying,
            VoiceCommandParser.parse("Hey Pulse, what's playing?", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.Pause,
            VoiceCommandParser.parse("paws", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetBassBoost(1.0f),
            VoiceCommandParser.parse("can you please base boost max", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetShuffle(true),
            VoiceCommandParser.parse("turn shuffle on", sampleTracks, samplePlaylists)
        )
    }

    @Test
    fun parse_handlesFuzzySpaceCollapsedAndPhoneticLibraryMatches() {
        val starboyCmd = VoiceCommandParser.parse("play star boy", sampleTracks, samplePlaylists)
        assertTrue(starboyCmd is VoiceCommand.PlayTrack)
        assertEquals("Starboy", (starboyCmd as VoiceCommand.PlayTrack).trackQuery)

        val artistCmd = VoiceCommandParser.parse("play songs by the weekend", sampleTracks, samplePlaylists)
        assertTrue(artistCmd is VoiceCommand.PlayArtist)
        assertEquals("The Weeknd", (artistCmd as VoiceCommand.PlayArtist).artistName)

        val listenToSongCmd = VoiceCommandParser.parse("listen to blinding lights", sampleTracks, samplePlaylists)
        assertTrue(listenToSongCmd is VoiceCommand.PlayTrack)
        assertEquals("Blinding Lights (Official Audio)", (listenToSongCmd as VoiceCommand.PlayTrack).trackQuery)
    }

    @Test
    fun parseBestCandidate_picksMatchingHypothesisFromNBestList() {
        val (chosen, cmd) = VoiceCommandParser.parseBestCandidate(
            candidates = listOf("play blind in light", "play blinding lights"),
            tracks = sampleTracks,
            playlists = samplePlaylists
        )
        assertEquals("play blinding lights", chosen)
        assertTrue(cmd is VoiceCommand.PlayTrack)
        assertEquals("Blinding Lights (Official Audio)", (cmd as VoiceCommand.PlayTrack).trackQuery)

        val (chosenControl, controlCmd) = VoiceCommandParser.parseBestCandidate(
            candidates = listOf("cause", "pause"),
            tracks = sampleTracks,
            playlists = samplePlaylists
        )
        assertEquals("pause", chosenControl)
        assertEquals(VoiceCommand.Pause, controlCmd)
    }
}
