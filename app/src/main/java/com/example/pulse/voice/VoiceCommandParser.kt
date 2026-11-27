package com.example.pulse.voice

import androidx.media3.common.Player
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.Track
import java.util.Locale
import java.util.regex.Pattern

object VoiceCommandParser {

    /**
     * Parses raw spoken transcript into a structured [VoiceCommand].
     * Matches keywords, parameters (time, artist, track, mode) and uses fuzzy library matchers.
     */
    fun parse(
        spokenText: String,
        tracks: List<Track> = emptyList(),
        playlists: List<Playlist> = emptyList()
    ): VoiceCommand {
        val raw = spokenText.trim()
        if (raw.isBlank()) {
            return VoiceCommand.Unknown(raw)
        }

        // Clean text: lowercase, remove leading conversational noise ("hey pulse", "please", "can you", etc.)
        val clean = cleanInput(raw)

        // 1. Playback Transport Controls
        if (isPauseCommand(clean)) return VoiceCommand.Pause
        if (isResumeCommand(clean)) return VoiceCommand.Resume
        if (isNextCommand(clean)) return VoiceCommand.Next
        if (isPreviousCommand(clean)) return VoiceCommand.Previous
        if (isRandomCommand(clean)) return VoiceCommand.PlayRandom

        // 2. Info / Telemetry ("what song is this", "what is playing", "who is singing")
        if (isWhatIsPlayingCommand(clean)) return VoiceCommand.WhatIsPlaying

        // 3. Seeking & Fast Forward / Rewind
        val seekRelative = parseSeekRelative(clean)
        if (seekRelative != null) return seekRelative

        val seekTo = parseSeekTo(clean)
        if (seekTo != null) return seekTo

        // 4. Favorites & Library Actions
        if (isLikeCommand(clean)) return VoiceCommand.FavoriteCurrent(true)
        if (isUnlikeCommand(clean)) return VoiceCommand.FavoriteCurrent(false)

        // 5. Sleep Timer Commands
        val sleepTimer = parseSleepTimer(clean)
        if (sleepTimer != null) return sleepTimer
        if (isCancelSleepTimerCommand(clean)) return VoiceCommand.CancelSleepTimer

        // 6. Queue & Mode Settings (Shuffle, Repeat, Speed)
        val shuffle = parseShuffle(clean)
        if (shuffle != null) return shuffle

        val repeat = parseRepeat(clean)
        if (repeat != null) return repeat

        val speed = parseSpeed(clean)
        if (speed != null) return speed

        // 7. Audio DSP & Equalizer FX
        val bassBoost = parseBassBoost(clean)
        if (bassBoost != null) return bassBoost

        val eqPreset = parseEqualizerPreset(clean)
        if (eqPreset != null) return eqPreset

        if (isToggleEqOn(clean)) return VoiceCommand.ToggleEqualizer(true)
        if (isToggleEqOff(clean)) return VoiceCommand.ToggleEqualizer(false)

        // 8. Navigation Shortcuts
        val nav = parseNavigation(clean)
        if (nav != null) return nav

        // 9. Targeted Library Playback: Play songs by [Artist], Play album [Album], Play playlist [Playlist]
        val artistPlay = parsePlayArtist(clean, tracks)
        if (artistPlay != null) return artistPlay

        val albumPlay = parsePlayAlbum(clean, tracks)
        if (albumPlay != null) return albumPlay

        val playlistPlay = parsePlayPlaylist(clean, playlists)
        if (playlistPlay != null) return playlistPlay

        // 10. Direct "Play [Song]" or "Search [Query]"
        val playTrack = parsePlayTrack(clean, tracks)
        if (playTrack != null) return playTrack

        val search = parseSearch(clean)
        if (search != null) return search

        // If the query starts with nothing specific but matches a local song title closely, treat as PlayTrack
        val directSongMatch = findBestTrackMatch(clean, tracks)
        if (directSongMatch != null) {
            return VoiceCommand.PlayTrack(directSongMatch.title)
        }

        return VoiceCommand.Unknown(raw)
    }

    private fun cleanInput(input: String): String {
        var text = input.lowercase(Locale.getDefault())
            .replace(Regex("[.,?!;:'\"]"), "")
            .trim()

        val prefixesToRemove = listOf(
            "hey pulse", "pulse", "ok pulse", "okay pulse",
            "please", "can you", "could you", "would you",
            "i want to listen to", "i want to hear", "let's listen to",
            "play me", "put on", "turn on", "start playing", "play"
        )

        // Note: We keep track of the stripped prefix context when needed,
        // but for keyword matching we trim greeting fillers
        val greetingPrefixes = listOf("hey pulse", "ok pulse", "okay pulse", "pulse", "please", "can you", "could you")
        for (prefix in greetingPrefixes) {
            if (text.startsWith("$prefix ")) {
                text = text.removePrefix("$prefix ").trim()
            }
        }
        return text
    }

    private fun isPauseCommand(text: String): Boolean {
        return text in listOf("pause", "pause music", "pause playback", "stop", "stop music", "stop playback", "quiet", "silence", "freeze", "hold on") ||
                text.startsWith("pause") || text.startsWith("stop playing")
    }

    private fun isResumeCommand(text: String): Boolean {
        return text in listOf("play", "resume", "continue", "resume music", "resume playback", "start music", "unpause", "keep playing")
    }

    private fun isNextCommand(text: String): Boolean {
        return text in listOf("next", "skip", "next song", "next track", "skip song", "skip track", "forward track", "skip this") ||
                text.startsWith("skip to next") || text.startsWith("next track")
    }

    private fun isPreviousCommand(text: String): Boolean {
        return text in listOf("previous", "prev", "previous song", "previous track", "last song", "last track", "back", "go back", "replay", "restart song", "start over") ||
                text.startsWith("go back to previous")
    }

    private fun isRandomCommand(text: String): Boolean {
        return text in listOf("play random", "play random song", "play something", "surprise me", "shuffle play", "play anything", "random music") ||
                text.startsWith("play random") || text.startsWith("surprise me")
    }

    private fun isWhatIsPlayingCommand(text: String): Boolean {
        return text in listOf("what song is this", "what is playing", "what is this song", "who is singing", "current track", "what track is this", "song info", "what's playing", "current song") ||
                text.contains("what song") || text.contains("who is this") || text.contains("what's playing")
    }

    private fun parseSeekRelative(text: String): VoiceCommand.SeekRelative? {
        val forwardRegex = Regex("(?:fast forward|forward|skip ahead|jump ahead|advance)\\s+(?:by\\s+)?(\\d+)\\s*(?:seconds|sec|s)?")
        forwardRegex.find(text)?.let {
            val seconds = it.groupValues[1].toIntOrNull() ?: 15
            return VoiceCommand.SeekRelative(seconds)
        }

        val rewindRegex = Regex("(?:rewind|go back|skip back|step back|jump back)\\s+(?:by\\s+)?(\\d+)\\s*(?:seconds|sec|s)?")
        rewindRegex.find(text)?.let {
            val seconds = it.groupValues[1].toIntOrNull() ?: 15
            return VoiceCommand.SeekRelative(-seconds)
        }

        if (text.contains("fast forward")) return VoiceCommand.SeekRelative(15)
        if (text.contains("rewind")) return VoiceCommand.SeekRelative(-15)

        return null
    }

    private fun parseSeekTo(text: String): VoiceCommand.SeekTo? {
        val timeRegex = Regex("(?:seek to|jump to|go to|skip to)\\s+(\\d+)(?::(\\d+)|\\s*(?:minutes|min|m)(?:\\s*(\\d+)\\s*(?:seconds|sec|s))?)")
        timeRegex.find(text)?.let { match ->
            val minStr = match.groupValues[1]
            val secStr = if (match.groupValues[2].isNotBlank()) match.groupValues[2] else match.groupValues[3]
            val minutes = minStr.toLongOrNull() ?: 0L
            val seconds = secStr.toLongOrNull() ?: 0L
            return VoiceCommand.SeekTo(minutes * 60 + seconds)
        }
        return null
    }

    private fun isLikeCommand(text: String): Boolean {
        return text in listOf("like this", "like this song", "add to favorites", "favorite this", "favorite this song", "i like this song", "save to favorites", "i love this") ||
                text.startsWith("add to favorite") || text.startsWith("like this")
    }

    private fun isUnlikeCommand(text: String): Boolean {
        return text in listOf("unlike", "unlike this song", "remove from favorites", "unfavorite", "unfavorite this song", "dislike this") ||
                text.startsWith("remove from favorite") || text.startsWith("unlike")
    }

    private fun parseSleepTimer(text: String): VoiceCommand.SetSleepTimer? {
        val timerRegex = Regex("(?:sleep timer|sleep in|stop playing in|turn off in|stop in)\\s+(\\d+)\\s*(?:minutes|mins|min|m|hours|hour|h)?")
        timerRegex.find(text)?.let { match ->
            val num = match.groupValues[1].toIntOrNull() ?: 15
            val isHour = text.contains("hour") || text.contains("hours") || text.contains(" h")
            val totalMinutes = if (isHour) num * 60 else num
            return VoiceCommand.SetSleepTimer(totalMinutes)
        }
        return null
    }

    private fun isCancelSleepTimerCommand(text: String): Boolean {
        return text in listOf("cancel sleep timer", "stop sleep timer", "turn off sleep timer", "disable sleep timer")
    }

    private fun parseShuffle(text: String): VoiceCommand.SetShuffle? {
        if (text in listOf("shuffle on", "turn on shuffle", "enable shuffle", "shuffle songs", "start shuffle")) {
            return VoiceCommand.SetShuffle(true)
        }
        if (text in listOf("shuffle off", "turn off shuffle", "disable shuffle", "stop shuffle")) {
            return VoiceCommand.SetShuffle(false)
        }
        if (text in listOf("toggle shuffle", "shuffle")) {
            return VoiceCommand.SetShuffle(null)
        }
        return null
    }

    private fun parseRepeat(text: String): VoiceCommand.SetRepeat? {
        if (text.contains("repeat one") || text.contains("repeat this song") || text.contains("loop this song") || text.contains("loop track")) {
            return VoiceCommand.SetRepeat(Player.REPEAT_MODE_ONE)
        }
        if (text.contains("repeat all") || text.contains("repeat playlist") || text.contains("loop all")) {
            return VoiceCommand.SetRepeat(Player.REPEAT_MODE_ALL)
        }
        if (text.contains("repeat off") || text.contains("turn off repeat") || text.contains("stop loop") || text.contains("no repeat")) {
            return VoiceCommand.SetRepeat(Player.REPEAT_MODE_OFF)
        }
        return null
    }

    private fun parseSpeed(text: String): VoiceCommand.SetPlaybackSpeed? {
        val speedRegex = Regex("(?:set speed|playback speed|speed)\\s+(\\d+(?:\\.\\d+)?)\\s*x?")
        speedRegex.find(text)?.let {
            val speed = it.groupValues[1].toFloatOrNull() ?: 1.0f
            return VoiceCommand.SetPlaybackSpeed(speed.coerceIn(0.5f, 2.0f))
        }
        if (text.contains("speed up") || text.contains("faster")) return VoiceCommand.SetPlaybackSpeed(1.25f)
        if (text.contains("slow down") || text.contains("slower")) return VoiceCommand.SetPlaybackSpeed(0.8f)
        if (text.contains("normal speed") || text.contains("reset speed")) return VoiceCommand.SetPlaybackSpeed(1.0f)
        return null
    }

    private fun parseBassBoost(text: String): VoiceCommand.SetBassBoost? {
        if (text.contains("bass boost max") || text.contains("max bass") || text.contains("maximum bass")) {
            return VoiceCommand.SetBassBoost(1.0f)
        }
        if (text.contains("bass boost high") || text.contains("heavy bass")) {
            return VoiceCommand.SetBassBoost(0.8f)
        }
        if (text.contains("bass boost medium") || text.contains("boost bass") || text.contains("bass boost on")) {
            return VoiceCommand.SetBassBoost(0.5f)
        }
        if (text.contains("bass boost off") || text.contains("no bass boost") || text.contains("flat bass")) {
            return VoiceCommand.SetBassBoost(0.0f)
        }
        return null
    }

    private fun parseEqualizerPreset(text: String): VoiceCommand.SetEqualizerPreset? {
        val presets = listOf("flat", "bass", "rock", "pop", "jazz", "electronic", "vocal", "acoustic", "classical")
        for (preset in presets) {
            if (text.contains("preset $preset") || text.contains("equalizer $preset") || text.contains("eq $preset") || text.contains("set $preset")) {
                return VoiceCommand.SetEqualizerPreset(preset)
            }
        }
        return null
    }

    private fun isToggleEqOn(text: String): Boolean {
        return text in listOf("enable equalizer", "equalizer on", "turn on equalizer", "turn on eq", "enable eq")
    }

    private fun isToggleEqOff(text: String): Boolean {
        return text in listOf("disable equalizer", "equalizer off", "turn off equalizer", "turn off eq", "disable eq")
    }

    private fun parseNavigation(text: String): VoiceCommand.NavigateTo? {
        if (text.contains("open equalizer") || text.contains("go to equalizer") || text.contains("show equalizer") || text.contains("sound preset")) {
            return VoiceCommand.NavigateTo("Settings")
        }
        if (text.contains("go to library") || text.contains("open library") || text.contains("my music")) {
            return VoiceCommand.NavigateTo("Library")
        }
        if (text.contains("go to playlists") || text.contains("open playlists")) {
            return VoiceCommand.NavigateTo("Playlists")
        }
        if (text.contains("go to settings") || text.contains("open settings")) {
            return VoiceCommand.NavigateTo("Settings")
        }
        if (text.contains("go to home") || text.contains("go home")) {
            return VoiceCommand.NavigateTo("Home")
        }
        return null
    }

    private fun parsePlayArtist(text: String, tracks: List<Track>): VoiceCommand.PlayArtist? {
        val artistPrefixes = listOf("play songs by", "play music by", "play tracks by", "play artist", "listen to", "songs by", "music by")
        for (prefix in artistPrefixes) {
            if (text.startsWith(prefix)) {
                val query = text.removePrefix(prefix).trim()
                if (query.isNotBlank()) {
                    return VoiceCommand.PlayArtist(query)
                }
            }
        }
        // Check if query exactly matches any known artist in the library
        val matchedArtist = tracks.map { it.artist }.firstOrNull { it.equals(text, ignoreCase = true) }
        if (matchedArtist != null) {
            return VoiceCommand.PlayArtist(matchedArtist)
        }
        return null
    }

    private fun parsePlayAlbum(text: String, tracks: List<Track>): VoiceCommand.PlayAlbum? {
        val albumPrefixes = listOf("play album", "play the album", "listen to album", "album")
        for (prefix in albumPrefixes) {
            if (text.startsWith(prefix)) {
                val query = text.removePrefix(prefix).trim()
                if (query.isNotBlank()) {
                    return VoiceCommand.PlayAlbum(query)
                }
            }
        }
        return null
    }

    private fun parsePlayPlaylist(text: String, playlists: List<Playlist>): VoiceCommand.PlayPlaylist? {
        if (text in listOf("play favorites", "play my favorites", "play favorite songs", "listen to favorites")) {
            return VoiceCommand.PlayPlaylist("Favorites")
        }
        val playlistPrefixes = listOf("play playlist", "play my playlist", "listen to playlist", "playlist")
        for (prefix in playlistPrefixes) {
            if (text.startsWith(prefix)) {
                val query = text.removePrefix(prefix).trim()
                if (query.isNotBlank()) {
                    return VoiceCommand.PlayPlaylist(query)
                }
            }
        }
        // Match against existing playlist names
        val matchedPlaylist = playlists.firstOrNull { it.name.equals(text, ignoreCase = true) }
        if (matchedPlaylist != null) {
            return VoiceCommand.PlayPlaylist(matchedPlaylist.name)
        }
        return null
    }

    private fun parsePlayTrack(text: String, tracks: List<Track>): VoiceCommand.PlayTrack? {
        val playPrefixes = listOf("play song", "play track", "play the song", "play", "listen to song", "listen to")
        for (prefix in playPrefixes) {
            if (text.startsWith(prefix)) {
                val query = text.removePrefix(prefix).trim()
                if (query.isNotBlank()) {
                    return VoiceCommand.PlayTrack(query)
                }
            }
        }
        return null
    }

    private fun parseSearch(text: String): VoiceCommand.Search? {
        val searchPrefixes = listOf("search for", "search", "find song", "find artist", "find music", "find", "look for")
        for (prefix in searchPrefixes) {
            if (text.startsWith(prefix)) {
                val query = text.removePrefix(prefix).trim()
                if (query.isNotBlank()) {
                    return VoiceCommand.Search(query)
                }
            }
        }
        return null
    }

    fun findBestTrackMatch(query: String, tracks: List<Track>): Track? {
        if (tracks.isEmpty() || query.isBlank()) return null
        val q = query.lowercase(Locale.getDefault())

        // 1. Exact title match
        tracks.firstOrNull { it.title.lowercase(Locale.getDefault()) == q }?.let { return it }

        // 2. Starts with query
        tracks.firstOrNull { it.title.lowercase(Locale.getDefault()).startsWith(q) }?.let { return it }

        // 3. Contains query
        tracks.firstOrNull { it.title.lowercase(Locale.getDefault()).contains(q) }?.let { return it }

        // 4. Combined title + artist match
        tracks.firstOrNull {
            "${it.title} ${it.artist}".lowercase(Locale.getDefault()).contains(q)
        }?.let { return it }

        return null
    }
}
