package com.example

import androidx.media3.common.Player
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.Track
import com.example.pulse.voice.AbLoopVoiceAction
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
        ),
        Track(
            id = 4L,
            title = "Rock and Roll",
            artist = "Led Zeppelin",
            album = "Led Zeppelin IV",
            duration = 220_000L,
            path = "/music/rock_and_roll.mp3",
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
            VoiceCommandParser.parse("repeat won", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetPlaybackSpeed(1.5f),
            VoiceCommandParser.parse("set speed to one point five", sampleTracks, samplePlaylists)
        )
    }

    @Test
    fun parse_handlesContractionsTrailingFillersAndSttHomophones() {
        assertEquals(
            VoiceCommand.WhatIsPlaying,
            VoiceCommandParser.parse("Hey Pulse, what's playing?", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.Pause,
            VoiceCommandParser.parse("paws please thank you", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetBassBoost(1.0f),
            VoiceCommandParser.parse("can you please base boost max right now", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetShuffle(true),
            VoiceCommandParser.parse("shovel on for me", sampleTracks, samplePlaylists)
        )
    }

    @Test
    fun parse_handlesFuzzySpaceCollapsedAndPhoneticLibraryMatches() {
        val starboyCmd = VoiceCommandParser.parse("play star boy please", sampleTracks, samplePlaylists)
        assertTrue(starboyCmd is VoiceCommand.PlayTrack)
        assertEquals("Starboy", (starboyCmd as VoiceCommand.PlayTrack).trackQuery)

        val artistCmd = VoiceCommandParser.parse("play songs bye the weekend", sampleTracks, samplePlaylists)
        assertTrue(artistCmd is VoiceCommand.PlayArtist)
        assertEquals("The Weeknd", (artistCmd as VoiceCommand.PlayArtist).artistName)

        val listenToSongCmd = VoiceCommandParser.parse("listen to binding lights", sampleTracks, samplePlaylists)
        assertTrue(listenToSongCmd is VoiceCommand.PlayTrack)
        assertEquals("Blinding Lights (Official Audio)", (listenToSongCmd as VoiceCommand.PlayTrack).trackQuery)
    }

    @Test
    fun parse_handlesWrappedAbLoopLyricsAndSmartCollections() {
        assertEquals(
            VoiceCommand.OpenWrapped(isAnnual = false),
            VoiceCommandParser.parse("show monthly wrap", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.OpenWrapped(isAnnual = true),
            VoiceCommandParser.parse("open my yearly music wrapped", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetAbLoop(AbLoopVoiceAction.SET_A),
            VoiceCommandParser.parse("set point a", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetAbLoop(AbLoopVoiceAction.SET_B),
            VoiceCommandParser.parse("mark b", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.SetAbLoop(AbLoopVoiceAction.CLEAR),
            VoiceCommandParser.parse("clear ab loop", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.ToggleLyrics,
            VoiceCommandParser.parse("show lyrics please", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.PlayPlaylist("Favorites"),
            VoiceCommandParser.parse("play favorites", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.PlaySmartCollection("MOST_PLAYED"),
            VoiceCommandParser.parse("play most played", sampleTracks, samplePlaylists)
        )
        assertEquals(
            VoiceCommand.PlaySmartCollection("RECENTLY_PLAYED"),
            VoiceCommandParser.parse("play recently played", sampleTracks, samplePlaylists)
        )
    }

    @Test
    fun parse_handlesCompoundCommandsWithoutSplittingSongTitlesWithAnd() {
        val compound = VoiceCommandParser.parse(
            "turn shuffle on and play starboy",
            sampleTracks,
            samplePlaylists
        )
        assertTrue(compound is VoiceCommand.CompoundCommand)
        val steps = (compound as VoiceCommand.CompoundCommand).steps
        assertEquals(2, steps.size)
        assertEquals(VoiceCommand.SetShuffle(true), steps[0])
        assertTrue(steps[1] is VoiceCommand.PlayTrack)
        assertEquals("Starboy", (steps[1] as VoiceCommand.PlayTrack).trackQuery)

        val directSongWithAnd = VoiceCommandParser.parse(
            "play rock and roll",
            sampleTracks,
            samplePlaylists
        )
        assertTrue(directSongWithAnd is VoiceCommand.PlayTrack)
        assertEquals("Rock and Roll", (directSongWithAnd as VoiceCommand.PlayTrack).trackQuery)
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
