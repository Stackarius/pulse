package com.example.pulse.voice

import androidx.media3.common.Player
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.Track
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

object VoiceCommandParser {

    /**
     * Evaluates N-best speech recognition hypotheses and picks the best matching command.
     * Prefers candidates that resolve to an actionable command or match actual items in the library.
     */
    fun parseBestCandidate(
        candidates: List<String>,
        tracks: List<Track> = emptyList(),
        playlists: List<Playlist> = emptyList()
    ): Pair<String, VoiceCommand> {
        val nonBlank = candidates
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.getDefault()) }
        if (nonBlank.isEmpty()) return "" to VoiceCommand.Unknown("")

        var bestCandidate = nonBlank.first()
        var bestCommand = parse(bestCandidate, tracks, playlists)
        var bestScore = scoreParsedCommand(bestCandidate, bestCommand, tracks, playlists)

        for (i in 1 until nonBlank.size) {
            val candidate = nonBlank[i]
            val parsed = parse(candidate, tracks, playlists)
            // Small rank decay keeps ties with top STT hypothesis while allowing clear library matches to win
            val score = scoreParsedCommand(candidate, parsed, tracks, playlists) - (i * 0.025)
            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidate
                bestCommand = parsed
            }
        }

        return bestCandidate to bestCommand
    }

    private fun scoreParsedCommand(
        rawCandidate: String,
        command: VoiceCommand,
        tracks: List<Track>,
        playlists: List<Playlist>
    ): Double {
        val cleanQuery = stripPlayPrefix(normalizeTranscript(rawCandidate))
        return when (command) {
            is VoiceCommand.Unknown -> 0.0
            is VoiceCommand.CompoundCommand -> {
                if (command.steps.isEmpty()) 0.0
                else 1.55 + (command.steps.sumOf {
                    scoreParsedCommand(rawCandidate, it, tracks, playlists) - 1.4
                } / command.steps.size.coerceAtLeast(1)).coerceAtLeast(0.0)
            }
            is VoiceCommand.PlayTrack -> {
                val match = findBestTrackMatchWithScore(command.trackQuery, tracks)
                if (match != null) {
                    val rawQuality = scoreTextMatch(cleanQuery.ifBlank { command.trackQuery }, match.first.title)
                    1.5 + max(rawQuality, match.second * 0.95)
                } else 0.75
            }
            is VoiceCommand.PlayArtist -> {
                val match = findBestArtistMatchWithScore(command.artistName, tracks)
                if (match != null) {
                    val rawQuality = scoreTextMatch(cleanQuery.ifBlank { command.artistName }, match.first)
                    1.5 + max(rawQuality, match.second * 0.95)
                } else 0.75
            }
            is VoiceCommand.PlayAlbum -> {
                val match = findBestAlbumMatchWithScore(command.albumName, tracks)
                if (match != null) {
                    val rawQuality = scoreTextMatch(cleanQuery.ifBlank { command.albumName }, match.first)
                    1.5 + max(rawQuality, match.second * 0.95)
                } else 0.75
            }
            is VoiceCommand.PlayPlaylist -> {
                if (command.playlistName.equals("Favorites", ignoreCase = true)) {
                    2.5
                } else {
                    val match = findBestPlaylistMatchWithScore(command.playlistName, playlists)
                    if (match != null) {
                        val rawQuality = scoreTextMatch(cleanQuery.ifBlank { command.playlistName }, match.first.name)
                        1.5 + max(rawQuality, match.second * 0.95)
                    } else 0.75
                }
            }
            is VoiceCommand.PlaySmartCollection -> 2.4
            is VoiceCommand.OpenWrapped -> 2.2
            else -> 1.55
        }
    }

    /**
     * Parses raw spoken transcript into a structured [VoiceCommand].
     * Supports single commands and chained multi-task automation ("shuffle on and play Starboy").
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

        val clean = normalizeTranscript(raw)
        if (clean.isBlank()) {
            return VoiceCommand.Unknown(raw)
        }

        // Check chained multi-task commands unless the whole utterance directly matches a library item
        parseCompoundCommand(clean, tracks, playlists)?.let { return it }

        return parseSingleClean(clean, raw, tracks, playlists)
    }

    private fun parseCompoundCommand(
        clean: String,
        tracks: List<Track>,
        playlists: List<Playlist>
    ): VoiceCommand.CompoundCommand? {
        val separators = listOf(" and then ", " then ", " and ")
        for (sep in separators) {
            if (!clean.contains(sep)) continue

            // Avoid splitting song/album/playlist titles like "Rock and Roll"
            val strippedQuery = stripPlayPrefix(clean)
            val directTrack = findBestTrackMatchWithScore(strippedQuery, tracks)
            val directAlbum = findBestAlbumMatchWithScore(strippedQuery, tracks)
            val directPlaylist = findBestPlaylistMatchWithScore(strippedQuery, playlists)
            val maxDirectScore = maxOf(
                directTrack?.second ?: 0.0,
                directAlbum?.second ?: 0.0,
                directPlaylist?.second ?: 0.0
            )
            if (maxDirectScore >= 0.85) continue

            val parts = clean.split(sep).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size in 2..3) {
                val parsedSteps = parts.map { part ->
                    parseSingleClean(part, part, tracks, playlists, allowUnmatchedPlayFallback = false)
                }
                if (parsedSteps.none { it is VoiceCommand.Unknown }) {
                    return VoiceCommand.CompoundCommand(parsedSteps)
                }
            }
        }
        return null
    }

    private fun parseSingleClean(
        clean: String,
        raw: String,
        tracks: List<Track>,
        playlists: List<Playlist>,
        allowUnmatchedPlayFallback: Boolean = true
    ): VoiceCommand {
        // 1. Playback Transport Controls
        if (isPauseCommand(clean)) return VoiceCommand.Pause
        if (isResumeCommand(clean)) return VoiceCommand.Resume
        if (isNextCommand(clean)) return VoiceCommand.Next
        if (isPreviousCommand(clean)) return VoiceCommand.Previous
        if (isRandomCommand(clean)) return VoiceCommand.PlayRandom

        // 2. Music Wrapped (Monthly / Yearly)
        parseOpenWrapped(clean)?.let { return it }

        // 3. Info / Telemetry & Lyrics / A-B Loop
        if (isWhatIsPlayingCommand(clean)) return VoiceCommand.WhatIsPlaying
        if (isToggleLyricsCommand(clean)) return VoiceCommand.ToggleLyrics
        parseAbLoopCommand(clean)?.let { return it }

        // 4. Seeking & Fast Forward / Rewind
        parseSeekRelative(clean)?.let { return it }
        parseSeekTo(clean)?.let { return it }

        // 5. Favorites & Library Actions
        if (isLikeCommand(clean)) return VoiceCommand.FavoriteCurrent(true)
        if (isUnlikeCommand(clean)) return VoiceCommand.FavoriteCurrent(false)

        // 6. Sleep Timer Commands
        parseSleepTimer(clean)?.let { return it }
        if (isCancelSleepTimerCommand(clean)) return VoiceCommand.CancelSleepTimer

        // 7. Queue & Mode Settings (Shuffle, Repeat, Speed)
        parseShuffle(clean)?.let { return it }
        parseRepeat(clean)?.let { return it }
        parseSpeed(clean)?.let { return it }

        // 8. Audio DSP & Equalizer FX
        parseBassBoost(clean)?.let { return it }
        parseEqualizerPreset(clean)?.let { return it }
        if (isToggleEqOn(clean)) return VoiceCommand.ToggleEqualizer(true)
        if (isToggleEqOff(clean)) return VoiceCommand.ToggleEqualizer(false)

        // 9. Navigation Shortcuts
        parseNavigation(clean)?.let { return it }

        // 10. Smart Collections ("play most played", "play recently played")
        parseSmartCollectionPlay(clean)?.let { return it }

        // 11. Explicit Targeted Library Playback: Play songs by [Artist], Play album [Album], Play playlist [Playlist]
        parsePlayArtist(clean, tracks)?.let { return it }
        parsePlayAlbum(clean, tracks)?.let { return it }
        parsePlayPlaylist(clean, playlists)?.let { return it }

        // 12. Direct "Play [Query]" or "Listen to [Query]" with smart Track/Artist/Album/Playlist fallback
        parsePlayMedia(clean, tracks, playlists, allowUnmatchedPlayFallback)?.let { return it }

        // 13. Search
        parseSearch(clean)?.let { return it }

        // 14. Direct utterance matching a library track, artist, album, or playlist without "play"
        findSmartLibraryFallback(clean, tracks, playlists)?.let { return it }

        return VoiceCommand.Unknown(raw)
    }

    internal fun normalizeTranscript(input: String): String {
        var text = input.lowercase(Locale.getDefault())
            .replace("’", "'")
            .replace("what's", "what is")
            .replace("who's", "who is")
            .replace("let's", "let us")
            .replace("i'm", "i am")
            .replace("i'd", "i would")
            .replace("don't", "do not")
            .replace("can't", "can not")
            .replace("it's", "it is")
            .replace("equaliser", "equalizer")
            .replace("equalise", "equalize")
            .replace("favourite", "favorite")
            .replace("favourites", "favorites")
            .replace(Regex("\\bbase boost\\b"), "bass boost")
            .replace(Regex("\\bpreset base\\b"), "preset bass")
            .replace(Regex("\\bbase preset\\b"), "bass preset")
            .replace(Regex("\\bre peat\\b"), "repeat")
            .replace(Regex("\\b(shovel|shaful)\\b"), "shuffle")
            .replace(Regex("[.,?!;:\"'()]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Strip iterative conversational prefixes/fillers
        val greetingPrefixes = listOf(
            "hey pulse", "ok pulse", "okay pulse", "pulse",
            "please", "can you", "could you", "would you",
            "will you", "i want you to", "i would like you to", "i want to",
            "go ahead and", "just", "hey", "ok", "okay", "um", "uh"
        )
        var changed = true
        while (changed) {
            changed = false
            for (prefix in greetingPrefixes) {
                if (text.startsWith("$prefix ")) {
                    text = text.removePrefix("$prefix ").trim()
                    changed = true
                }
            }
        }

        // Strip trailing polite/conversational fillers
        val trailingFillers = listOf(
            "thank you", "thanks", "please", "for me", "right now", "now", "pulse"
        )
        var suffixChanged = true
        while (suffixChanged) {
            suffixChanged = false
            for (suffix in trailingFillers) {
                if (text.endsWith(" $suffix") && text.length > suffix.length + 2) {
                    text = text.removeSuffix(" $suffix").trim()
                    suffixChanged = true
                }
            }
        }

        // Common speech-to-text misrecognition for "pause" (checked after prefix/suffix cleanup)
        if (text in setOf("paws", "pos", "paus", "pods", "paws music", "paws playback", "paws song", "paws the music", "pos music")) {
            text = text.replaceFirst(Regex("^(paws|pos|paus|pods)\\b"), "pause")
        }

        return normalizeSpokenNumbers(text)
    }

    internal fun normalizeSpokenNumbers(text: String): String {
        var result = text
            .replace(Regex("\\bhalf an hour\\b"), "30 minutes")
            .replace(Regex("\\bhalf a minute\\b"), "30 seconds")
            .replace(Regex("\\ba couple(?: of)? (minutes|mins|seconds|secs)\\b"), "2 $1")
            .replace(Regex("\\ba (minute|min|second|sec|hour)\\b"), "1 $1")
            .replace(Regex("\\ban (hour)\\b"), "1 $1")
            .replace(Regex("\\b(repeat|loop)\\s+won\\b"), "$1 1")
            .replace(Regex("\\bfor\\s+(minutes|mins|seconds|secs)\\b"), "4 $1")
            .replace(Regex("\\b(too|to)\\s+(minutes|mins|seconds|secs)\\b"), "2 $2")
            .replace(Regex("\\bdate\\s+(minutes|mins|seconds|secs)\\b"), "8 $1")

        // Handle "one point five" / "one point two five" for playback speed
        val decimalRegex = Regex("\\b(zero|one|two)\\s+point\\s+(zero|one|two|three|four|five|six|seven|eight|nine)(?:\\s+(zero|one|two|three|four|five|six|seven|eight|nine))?\\b")
        result = decimalRegex.replace(result) { match ->
            val whole = WORD_TO_DIGIT[match.groupValues[1]] ?: 1
            val d1 = WORD_TO_DIGIT[match.groupValues[2]] ?: 0
            val d2 = match.groupValues[3].takeIf { it.isNotBlank() }?.let { WORD_TO_DIGIT[it] }
            if (d2 != null) "$whole.$d1$d2" else "$whole.$d1"
        }

        // Handle compound tens + ones e.g. "twenty five" -> "25", "forty-five" -> "45"
        val compoundRegex = Regex("\\b(twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)[-\\s]+(one|two|three|four|five|six|seven|eight|nine)\\b")
        result = compoundRegex.replace(result) { match ->
            val tens = WORD_TO_NUM[match.groupValues[1]] ?: 0
            val ones = WORD_TO_DIGIT[match.groupValues[2]] ?: 0
            (tens + ones).toString()
        }

        // Handle standalone number words in numeric command contexts
        val singleWordRegex = Regex("\\b(${WORD_TO_NUM.keys.joinToString("|")})\\b")
        val hasNumericCommandContext = listOf(
            "second", "sec", "minute", "min", "hour", "repeat", "loop",
            "seek", "jump", "forward", "rewind", "sleep", "speed", "timer", "by"
        ).any { result.contains(it) }

        if (hasNumericCommandContext) {
            result = singleWordRegex.replace(result) { match ->
                WORD_TO_NUM[match.value]?.toString() ?: match.value
            }
        }

        return result
    }

    private fun stripPlayPrefix(clean: String): String {
        return clean.replace(
            Regex("^(?:play the song called|play song called|play the track called|play the song|play song|play the track|play track|play songs by|play music by|play tracks by|play artist|play the album|play album|play my playlist|play the playlist|play playlist|listen to the song|listen to song|listen to|put on|play me|switch to|play)\\s+"),
            ""
        ).trim()
    }

    private fun isPauseCommand(text: String): Boolean {
        return text in listOf(
            "pause", "pause music", "pause playback", "pause song", "pause track",
            "pause the music", "pause the song", "stop", "stop music", "stop playback",
            "stop the music", "quiet", "silence", "freeze", "hold on", "hold the music"
        ) || text.startsWith("pause ") || text.startsWith("stop playing")
    }

    private fun isResumeCommand(text: String): Boolean {
        return text in listOf(
            "play", "resume", "continue", "resume music", "resume playback",
            "resume the music", "start music", "start the music", "start playing",
            "unpause", "keep playing", "play music", "play again", "continue playing"
        )
    }

    private fun isNextCommand(text: String): Boolean {
        return text in listOf(
            "next", "skip", "next song", "next track", "next one", "skip song",
            "skip track", "skip this", "skip this song", "skip this track",
            "forward track", "play next", "play next song", "play the next song",
            "skip to next", "skip to the next song", "change song", "another song", "move on"
        ) || text.startsWith("skip to next") || text.startsWith("next track") || text.startsWith("next song")
    }

    private fun isPreviousCommand(text: String): Boolean {
        return text in listOf(
            "previous", "prev", "previous song", "previous track", "previous one",
            "last song", "last track", "back", "go back", "replay", "restart",
            "restart song", "restart track", "start over", "play previous",
            "play previous song", "play the last song", "back a song", "back a track"
        ) || text.startsWith("go back to previous")
    }

    private fun isRandomCommand(text: String): Boolean {
        return text in listOf(
            "play random", "play a random song", "play random song", "play random music",
            "play something", "play something random", "surprise me", "shuffle play",
            "play anything", "random music", "random song", "mix it up"
        ) || text.startsWith("play random") || text.startsWith("surprise me")
    }

    private fun parseOpenWrapped(text: String): VoiceCommand.OpenWrapped? {
        val mentionsWrap = text.contains("wrap") || text.contains("wrapped") ||
            text.contains("listening report") || text.contains("year in review") ||
            text.contains("month in review") || text.contains("music recap")
        if (!mentionsWrap) return null

        val isMonthly = text.contains("month") || text.contains("monthly")
        return VoiceCommand.OpenWrapped(isAnnual = !isMonthly)
    }

    private fun isWhatIsPlayingCommand(text: String): Boolean {
        return text in listOf(
            "what song is this", "what is playing", "what is this song", "who is singing",
            "who sings this", "who is the artist", "current track", "what track is this",
            "song info", "current song", "name of this song", "what song is playing"
        ) || text.contains("what song") || text.contains("who is this") ||
            text.contains("what is playing") || text.contains("who sings this")
    }

    private fun isToggleLyricsCommand(text: String): Boolean {
        return text in listOf(
            "show lyrics", "open lyrics", "view lyrics", "lyrics", "hide lyrics", "toggle lyrics"
        )
    }

    private fun parseAbLoopCommand(text: String): VoiceCommand.SetAbLoop? {
        if (text in listOf("set point a", "set loop a", "loop point a", "mark point a", "mark a", "start loop here", "set a")) {
            return VoiceCommand.SetAbLoop(AbLoopVoiceAction.SET_A)
        }
        if (text in listOf("set point b", "set loop b", "loop point b", "mark point b", "mark b", "end loop here", "set b")) {
            return VoiceCommand.SetAbLoop(AbLoopVoiceAction.SET_B)
        }
        if (text in listOf("clear loop", "clear a b loop", "clear ab loop", "stop a b loop", "remove loop", "reset loop")) {
            return VoiceCommand.SetAbLoop(AbLoopVoiceAction.CLEAR)
        }
        return null
    }

    private fun parseSeekRelative(text: String): VoiceCommand.SeekRelative? {
        val forwardRegex = Regex("(?:fast forward|forward|skip ahead|jump ahead|advance|skip forward|go forward)\\s+(?:by\\s+)?(\\d+)\\s*(?:seconds|second|secs|sec|s|minutes|minute|mins|min|m)?")
        forwardRegex.find(text)?.let { match ->
            val value = match.groupValues[1].toIntOrNull() ?: 15
            val isMinutes = match.value.contains("min")
            return VoiceCommand.SeekRelative(if (isMinutes) value * 60 else value)
        }

        val rewindRegex = Regex("(?:rewind|go back|skip back|step back|jump back|back up|back)\\s+(?:by\\s+)?(\\d+)\\s*(?:seconds|second|secs|sec|s|minutes|minute|mins|min|m)?")
        rewindRegex.find(text)?.let { match ->
            val value = match.groupValues[1].toIntOrNull() ?: 15
            val isMinutes = match.value.contains("min")
            return VoiceCommand.SeekRelative(-(if (isMinutes) value * 60 else value))
        }

        if (text.contains("fast forward") || text == "skip ahead") return VoiceCommand.SeekRelative(15)
        if (text.contains("rewind") || text == "skip back") return VoiceCommand.SeekRelative(-15)

        return null
    }

    private fun parseSeekTo(text: String): VoiceCommand.SeekTo? {
        val timeRegex = Regex("(?:seek to|jump to|go to|skip to)\\s+(\\d+)(?:\\s*:\\s*(\\d+)|\\s*(?:minutes|minute|mins|min|m)(?:\\s*(?:and\\s*)?(\\d+)\\s*(?:seconds|second|secs|sec|s))?)")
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
        return text in listOf(
            "like this", "like this song", "like this track", "add to favorites",
            "add this to favorites", "favorite this", "favorite this song",
            "i like this song", "save to favorites", "i love this", "heart this",
            "thumbs up", "bookmark this", "star this song"
        ) || text.startsWith("add to favorite") || text.startsWith("add this to favorite") ||
            text.startsWith("like this")
    }

    private fun isUnlikeCommand(text: String): Boolean {
        return text in listOf(
            "unlike", "unlike this", "unlike this song", "remove from favorites",
            "remove this from favorites", "unfavorite", "unfavorite this song", "dislike this"
        ) || text.startsWith("remove from favorite") || text.startsWith("remove this from favorite") ||
            text.startsWith("unlike")
    }

    private fun parseSleepTimer(text: String): VoiceCommand.SetSleepTimer? {
        val timerRegex = Regex("(?:set\\s+(?:a\\s+)?sleep timer(?:\\s+for)?|sleep timer(?:\\s+for)?|sleep in|stop playing in|turn off in|stop in|pause in)\\s+(\\d+)\\s*(?:minutes|minute|mins|min|m|hours|hour|hrs|hr|h)?")
        timerRegex.find(text)?.let { match ->
            val num = match.groupValues[1].toIntOrNull() ?: 15
            val isHour = match.value.contains("hour") || Regex("\\b\\d+\\s*(?:hrs|hr|h)\\b").containsMatchIn(match.value)
            val totalMinutes = if (isHour) num * 60 else num
            return VoiceCommand.SetSleepTimer(totalMinutes.coerceAtLeast(1))
        }
        return null
    }

    private fun isCancelSleepTimerCommand(text: String): Boolean {
        return text in listOf(
            "cancel sleep timer", "stop sleep timer", "turn off sleep timer",
            "disable sleep timer", "clear sleep timer", "cancel the sleep timer"
        )
    }

    private fun parseShuffle(text: String): VoiceCommand.SetShuffle? {
        if (text in listOf(
                "shuffle on", "turn on shuffle", "turn shuffle on", "enable shuffle",
                "shuffle songs", "start shuffle", "shuffle mode on", "turn on the shuffle"
            )
        ) {
            return VoiceCommand.SetShuffle(true)
        }
        if (text in listOf(
                "shuffle off", "turn off shuffle", "turn shuffle off", "disable shuffle",
                "stop shuffle", "shuffle mode off", "turn off the shuffle"
            )
        ) {
            return VoiceCommand.SetShuffle(false)
        }
        if (text in listOf("toggle shuffle", "shuffle")) {
            return VoiceCommand.SetShuffle(null)
        }
        return null
    }

    private fun parseRepeat(text: String): VoiceCommand.SetRepeat? {
        if (text.contains("repeat 1") || text.contains("repeat one") || text.contains("repeat this song") ||
            text.contains("loop this song") || text.contains("loop track") || text.contains("loop 1")
        ) {
            return VoiceCommand.SetRepeat(Player.REPEAT_MODE_ONE)
        }
        if (text.contains("repeat all") || text.contains("repeat playlist") || text.contains("loop all") ||
            text == "repeat on" || text == "turn on repeat" || text == "turn repeat on"
        ) {
            return VoiceCommand.SetRepeat(Player.REPEAT_MODE_ALL)
        }
        if (text.contains("repeat off") || text.contains("turn off repeat") || text.contains("turn repeat off") ||
            text.contains("stop loop") || text.contains("no repeat") || text.contains("disable repeat")
        ) {
            return VoiceCommand.SetRepeat(Player.REPEAT_MODE_OFF)
        }
        return null
    }

    private fun parseSpeed(text: String): VoiceCommand.SetPlaybackSpeed? {
        val speedRegex = Regex("(?:set speed(?: to)?|playback speed(?: to)?|speed(?: to)?)\\s+(\\d+(?:\\.\\d+)?)\\s*x?")
        speedRegex.find(text)?.let {
            val speed = it.groupValues[1].toFloatOrNull() ?: 1.0f
            return VoiceCommand.SetPlaybackSpeed(speed.coerceIn(0.5f, 2.0f))
        }
        if (text.contains("speed up") || text.contains("faster")) return VoiceCommand.SetPlaybackSpeed(1.25f)
        if (text.contains("slow down") || text.contains("slower")) return VoiceCommand.SetPlaybackSpeed(0.8f)
        if (text.contains("normal speed") || text.contains("reset speed") || text.contains("default speed")) {
            return VoiceCommand.SetPlaybackSpeed(1.0f)
        }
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
            if (text.contains("preset $preset") || text.contains("$preset preset") ||
                text.contains("equalizer $preset") || text.contains("eq $preset") ||
                text.contains("set $preset") || text.contains("switch to $preset")
            ) {
                return VoiceCommand.SetEqualizerPreset(preset)
            }
        }
        return null
    }

    private fun isToggleEqOn(text: String): Boolean {
        return text in listOf("enable equalizer", "equalizer on", "turn on equalizer", "turn equalizer on", "turn on eq", "enable eq")
    }

    private fun isToggleEqOff(text: String): Boolean {
        return text in listOf("disable equalizer", "equalizer off", "turn off equalizer", "turn equalizer off", "turn off eq", "disable eq")
    }

    private fun parseNavigation(text: String): VoiceCommand.NavigateTo? {
        if (text.contains("open equalizer") || text.contains("go to equalizer") || text.contains("show equalizer") || text.contains("sound preset")) {
            return VoiceCommand.NavigateTo("Settings")
        }
        if (text.contains("go to library") || text.contains("open library") || text == "my music") {
            return VoiceCommand.NavigateTo("Library")
        }
        if (text.contains("go to playlists") || text.contains("open playlists") || text.contains("show playlists")) {
            return VoiceCommand.NavigateTo("Playlists")
        }
        if (text.contains("go to settings") || text.contains("open settings") || text.contains("show settings")) {
            return VoiceCommand.NavigateTo("Settings")
        }
        if (text.contains("go to home") || text.contains("go home") || text.contains("open home")) {
            return VoiceCommand.NavigateTo("Home")
        }
        return null
    }

    private fun parseSmartCollectionPlay(text: String): VoiceCommand.PlaySmartCollection? {
        if (text in listOf("play most played", "play heavy rotation", "play top songs", "play my top songs")) {
            return VoiceCommand.PlaySmartCollection("MOST_PLAYED")
        }
        if (text in listOf("play recently played", "play history", "play recent songs")) {
            return VoiceCommand.PlaySmartCollection("RECENTLY_PLAYED")
        }
        return null
    }

    private fun parsePlayArtist(text: String, tracks: List<Track>): VoiceCommand.PlayArtist? {
        val artistPrefixes = listOf(
            "play songs by", "play songs buy", "play songs bye",
            "play music by", "play music buy", "play music bye",
            "play tracks by", "play tracks buy", "play tracks bye",
            "play something by", "play a song by", "play artist",
            "songs by", "songs buy", "songs bye",
            "music by", "tracks by"
        )
        for (prefix in artistPrefixes) {
            if (text.startsWith("$prefix ")) {
                val query = text.removePrefix("$prefix ").trim()
                if (query.isNotBlank()) {
                    val matchedArtist = findBestArtistMatch(query, tracks)
                    return VoiceCommand.PlayArtist(matchedArtist ?: query)
                }
            }
        }
        return null
    }

    private fun parsePlayAlbum(text: String, tracks: List<Track>): VoiceCommand.PlayAlbum? {
        val albumPrefixes = listOf("play the album", "play album", "listen to album", "listen to the album", "album")
        for (prefix in albumPrefixes) {
            if (text.startsWith("$prefix ")) {
                val query = text.removePrefix("$prefix ").trim()
                if (query.isNotBlank()) {
                    val matchedAlbum = findBestAlbumMatch(query, tracks)
                    return VoiceCommand.PlayAlbum(matchedAlbum ?: query)
                }
            }
        }
        return null
    }

    private fun parsePlayPlaylist(text: String, playlists: List<Playlist>): VoiceCommand.PlayPlaylist? {
        if (text in listOf("play favorites", "play my favorites", "play favorite songs", "listen to favorites", "play my favorite songs")) {
            return VoiceCommand.PlayPlaylist("Favorites")
        }
        val playlistPrefixes = listOf("play my playlist", "play the playlist", "play playlist", "listen to playlist", "playlist")
        for (prefix in playlistPrefixes) {
            if (text.startsWith("$prefix ")) {
                val query = text.removePrefix("$prefix ").trim()
                if (query.isNotBlank()) {
                    val matched = findBestPlaylistMatch(query, playlists)
                    return VoiceCommand.PlayPlaylist(matched?.name ?: query)
                }
            }
        }
        return null
    }

    private fun parsePlayMedia(
        text: String,
        tracks: List<Track>,
        playlists: List<Playlist>,
        allowUnmatchedFallback: Boolean = true
    ): VoiceCommand? {
        val playPrefixes = listOf(
            "play the song called", "play song called", "play the track called",
            "play the song", "play song", "play the track", "play track",
            "listen to the song", "listen to song", "listen to",
            "put on", "play me", "i want to listen to", "i want to hear",
            "switch to", "play some", "play"
        )
        for (prefix in playPrefixes) {
            if (text.startsWith("$prefix ")) {
                val query = text.removePrefix("$prefix ").trim()
                if (query.isBlank()) continue

                // Handle "play <song> by <artist>" (or STT mishearing "buy"/"bye" for "by")
                val byMatch = Regex("^(.+?)\\s+(?:by|buy|bye)\\s+(.+)$").find(query)
                if (byMatch != null && !prefix.contains("song")) {
                    val titlePart = byMatch.groupValues[1].trim()
                    val artistPart = byMatch.groupValues[2].trim()
                    val combinedMatch = findBestTrackMatch("$titlePart $artistPart", tracks)
                    if (combinedMatch != null) {
                        return VoiceCommand.PlayTrack(combinedMatch.title)
                    }
                }

                // Compare best match across Track, Artist, Album, Playlist
                val trackCandidate = findBestTrackMatchWithScore(query, tracks)
                val artistCandidate = findBestArtistMatchWithScore(query, tracks)
                val albumCandidate = findBestAlbumMatchWithScore(query, tracks)
                val playlistCandidate = findBestPlaylistMatchWithScore(query, playlists)

                val bestTrackScore = trackCandidate?.second ?: 0.0
                val bestArtistScore = artistCandidate?.second ?: 0.0
                val bestAlbumScore = albumCandidate?.second ?: 0.0
                val bestPlaylistScore = playlistCandidate?.second ?: 0.0

                val maxScore = maxOf(bestTrackScore, bestArtistScore, bestAlbumScore, bestPlaylistScore)
                if (maxScore >= MIN_MATCH_THRESHOLD) {
                    return when {
                        bestTrackScore == maxScore && trackCandidate != null -> VoiceCommand.PlayTrack(trackCandidate.first.title)
                        bestArtistScore == maxScore && artistCandidate != null -> VoiceCommand.PlayArtist(artistCandidate.first)
                        bestAlbumScore == maxScore && albumCandidate != null -> VoiceCommand.PlayAlbum(albumCandidate.first)
                        playlistCandidate != null -> VoiceCommand.PlayPlaylist(playlistCandidate.first.name)
                        else -> if (allowUnmatchedFallback) VoiceCommand.PlayTrack(query) else null
                    }
                }

                return if (allowUnmatchedFallback) VoiceCommand.PlayTrack(query) else null
            }
        }
        return null
    }

    private fun parseSearch(text: String): VoiceCommand.Search? {
        val searchPrefixes = listOf(
            "search for", "search library for", "search",
            "find song", "find artist", "find music", "find", "look for"
        )
        for (prefix in searchPrefixes) {
            if (text.startsWith("$prefix ")) {
                val query = text.removePrefix("$prefix ").trim()
                if (query.isNotBlank()) {
                    return VoiceCommand.Search(query)
                }
            }
        }
        return null
    }

    private fun findSmartLibraryFallback(
        text: String,
        tracks: List<Track>,
        playlists: List<Playlist>
    ): VoiceCommand? {
        val trackCandidate = findBestTrackMatchWithScore(text, tracks)
        val artistCandidate = findBestArtistMatchWithScore(text, tracks)
        val albumCandidate = findBestAlbumMatchWithScore(text, tracks)
        val playlistCandidate = findBestPlaylistMatchWithScore(text, playlists)

        val bestTrackScore = trackCandidate?.second ?: 0.0
        val bestArtistScore = artistCandidate?.second ?: 0.0
        val bestAlbumScore = albumCandidate?.second ?: 0.0
        val bestPlaylistScore = playlistCandidate?.second ?: 0.0

        val maxScore = maxOf(bestTrackScore, bestArtistScore, bestAlbumScore, bestPlaylistScore)
        if (maxScore < 0.70) return null

        return when {
            bestTrackScore == maxScore && trackCandidate != null -> VoiceCommand.PlayTrack(trackCandidate.first.title)
            bestArtistScore == maxScore && artistCandidate != null -> VoiceCommand.PlayArtist(artistCandidate.first)
            bestAlbumScore == maxScore && albumCandidate != null -> VoiceCommand.PlayAlbum(albumCandidate.first)
            playlistCandidate != null -> VoiceCommand.PlayPlaylist(playlistCandidate.first.name)
            else -> null
        }
    }

    fun findBestTrackMatch(query: String, tracks: List<Track>): Track? {
        return findBestTrackMatchWithScore(query, tracks)?.first
    }

    fun findTracksForArtist(artistQuery: String, tracks: List<Track>): List<Track> {
        if (tracks.isEmpty() || artistQuery.isBlank()) return emptyList()
        val matchedArtist = findBestArtistMatch(artistQuery, tracks)
        if (matchedArtist != null) {
            val matchedTracks = tracks.filter { it.artist.equals(matchedArtist, ignoreCase = true) }
            if (matchedTracks.isNotEmpty()) return matchedTracks
        }
        return tracks.filter { scoreTextMatch(artistQuery, it.artist) >= MIN_MATCH_THRESHOLD }
    }

    fun findTracksForAlbum(albumQuery: String, tracks: List<Track>): List<Track> {
        if (tracks.isEmpty() || albumQuery.isBlank()) return emptyList()
        val matchedAlbum = findBestAlbumMatch(albumQuery, tracks)
        if (matchedAlbum != null) {
            val matchedTracks = tracks.filter { it.album.equals(matchedAlbum, ignoreCase = true) }
            if (matchedTracks.isNotEmpty()) return matchedTracks
        }
        return tracks.filter { scoreTextMatch(albumQuery, it.album) >= MIN_MATCH_THRESHOLD }
    }

    fun findBestPlaylistMatch(query: String, playlists: List<Playlist>): Playlist? {
        return findBestPlaylistMatchWithScore(query, playlists)?.first
    }

    private fun findBestTrackMatchWithScore(query: String, tracks: List<Track>): Pair<Track, Double>? {
        if (tracks.isEmpty() || query.isBlank()) return null
        var best: Track? = null
        var bestScore = 0.0

        for (track in tracks) {
            val titleScore = scoreTextMatch(query, track.title)
            val combinedScore = scoreTextMatch(query, "${track.title} ${track.artist}") * 0.96
            val score = max(titleScore, combinedScore)
            if (score > bestScore) {
                bestScore = score
                best = track
            }
        }

        return if (best != null && bestScore >= MIN_MATCH_THRESHOLD) best to bestScore else null
    }

    private fun findBestArtistMatch(query: String, tracks: List<Track>): String? {
        return findBestArtistMatchWithScore(query, tracks)?.first
    }

    private fun findBestArtistMatchWithScore(query: String, tracks: List<Track>): Pair<String, Double>? {
        val artists = tracks.map { it.artist }.filter { it.isNotBlank() }.distinct()
        var best: String? = null
        var bestScore = 0.0
        for (artist in artists) {
            val score = scoreTextMatch(query, artist)
            if (score > bestScore) {
                bestScore = score
                best = artist
            }
        }
        return if (best != null && bestScore >= MIN_MATCH_THRESHOLD) best to bestScore else null
    }

    private fun findBestAlbumMatch(query: String, tracks: List<Track>): String? {
        return findBestAlbumMatchWithScore(query, tracks)?.first
    }

    private fun findBestAlbumMatchWithScore(query: String, tracks: List<Track>): Pair<String, Double>? {
        val albums = tracks.map { it.album }.filter { it.isNotBlank() }.distinct()
        var best: String? = null
        var bestScore = 0.0
        for (album in albums) {
            val score = scoreTextMatch(query, album)
            if (score > bestScore) {
                bestScore = score
                best = album
            }
        }
        return if (best != null && bestScore >= MIN_MATCH_THRESHOLD) best to bestScore else null
    }

    private fun findBestPlaylistMatchWithScore(query: String, playlists: List<Playlist>): Pair<Playlist, Double>? {
        if (playlists.isEmpty() || query.isBlank()) return null
        var best: Playlist? = null
        var bestScore = 0.0
        for (playlist in playlists) {
            val score = scoreTextMatch(query, playlist.name)
            if (score > bestScore) {
                bestScore = score
                best = playlist
            }
        }
        return if (best != null && bestScore >= MIN_MATCH_THRESHOLD) best to bestScore else null
    }

    /**
     * Computes a 0.0..1.0 similarity score between a spoken query and a library metadata string,
     * resilient to punctuation, "(feat. ...)", missing/extra spaces ("star boy" vs "Starboy"),
     * stop-word omissions, character bigram shifts, and phonetic STT variants ("the weekend" vs "The Weeknd").
     */
    internal fun scoreTextMatch(query: String, target: String): Double {
        val nq = cleanMetadataForMatch(query)
        val nt = cleanMetadataForMatch(target)
        if (nq.isBlank() || nt.isBlank()) return 0.0

        if (nq == nt) return 1.0

        val nqNoSpace = nq.replace(" ", "")
        val ntNoSpace = nt.replace(" ", "")
        if (nqNoSpace == ntNoSpace) return 0.97

        if (nt.startsWith(nq) && nq.length >= 3) {
            return 0.90 + (0.05 * (nq.length.toDouble() / nt.length.coerceAtLeast(1)))
        }
        if (nt.contains(nq) && nq.length >= 3) {
            return 0.84 + (0.05 * (nq.length.toDouble() / nt.length.coerceAtLeast(1)))
        }
        if (nq.contains(nt) && nt.length >= 3) {
            return 0.82
        }

        // Token-level overlap + fuzzy token alignment (also evaluate stop-word-filtered tokens for longer titles)
        val qTokens = nq.split(" ").filter { it.isNotBlank() }
        val tTokens = nt.split(" ").filter { it.isNotBlank() }
        val tokenScore = computeTokenSimilarity(qTokens, tTokens)

        val qCore = qTokens.filterNot { it in STOP_WORDS }
        val tCore = tTokens.filterNot { it in STOP_WORDS }
        val coreTokenScore = if (qCore.isNotEmpty() && tCore.isNotEmpty()) {
            computeTokenSimilarity(qCore, tCore) * 0.96
        } else 0.0

        val wholeEditScore = levenshteinSimilarity(nqNoSpace, ntNoSpace)
        val bigramScore = bigramSimilarity(nqNoSpace, ntNoSpace)
        val phoneticScore = levenshteinSimilarity(phoneticNormalize(nqNoSpace), phoneticNormalize(ntNoSpace))
        val phoneticBigramScore = bigramSimilarity(phoneticNormalize(nqNoSpace), phoneticNormalize(ntNoSpace))

        return maxOf(
            tokenScore,
            coreTokenScore,
            wholeEditScore,
            bigramScore * 0.95,
            phoneticScore * 0.95,
            phoneticBigramScore * 0.92
        )
    }

    private fun computeTokenSimilarity(qTokens: List<String>, tTokens: List<String>): Double {
        if (qTokens.isEmpty() || tTokens.isEmpty()) return 0.0
        val matchedWeight = qTokens.sumOf { qt ->
            tTokens.maxOf { tt ->
                maxOf(
                    levenshteinSimilarity(qt, tt),
                    levenshteinSimilarity(phoneticNormalize(qt), phoneticNormalize(tt)),
                    bigramSimilarity(qt, tt) * 0.94
                )
            }
        }
        return matchedWeight / max(qTokens.size, tTokens.size).toDouble()
    }

    private fun bigramSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val bigramsA = (0 until a.length - 1).map { a.substring(it, it + 2) }
        val bigramsB = (0 until b.length - 1).map { b.substring(it, it + 2) }.toMutableList()
        var matches = 0
        for (bg in bigramsA) {
            val idx = bigramsB.indexOf(bg)
            if (idx >= 0) {
                matches++
                bigramsB.removeAt(idx)
            }
        }
        return (2.0 * matches) / (bigramsA.size + (b.length - 1)).toDouble()
    }

    private fun cleanMetadataForMatch(raw: String): String {
        return raw.lowercase(Locale.getDefault())
            .replace(Regex("\\.(mp3|flac|wav|m4a|aac|ogg|opus)$"), "")
            .replace(Regex("\\((?:feat\\.?|ft\\.?|featuring|official|audio|video|lyrics|remaster).*?\\)"), " ")
            .replace(Regex("\\[(?:feat\\.?|ft\\.?|featuring|official|audio|video|lyrics|remaster).*?\\]"), " ")
            .replace(Regex("^\\d{1,3}\\s*[-.]\\s+"), "")
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun phoneticNormalize(text: String): String {
        if (text.isBlank()) return ""
        return text
            .replace("tion", "shn")
            .replace("sion", "shn")
            .replace("ph", "f")
            .replace("ck", "k")
            .replace("qu", "k")
            .replace("kn", "n")
            .replace("wr", "r")
            .replace("gh", "")
            .replace("dg", "j")
            .replace("x", "ks")
            .replace(Regex("c(?=[eiy])"), "s")
            .replace("c", "k")
            .replace("sh", "x")
            .replace("ch", "x")
            .replace("th", "t")
            .replace("ee", "i")
            .replace("ea", "i")
            .replace("oo", "u")
            .replace("ou", "o")
            .replace("ow", "o")
            .replace(Regex("([a-z])\\1+"), "$1")
            // Drop unstressed interior vowels after the first character for consonant-skeleton matching ("weeknd" <-> "weekend")
            .let { s ->
                if (s.length <= 3) s
                else s.first() + s.drop(1).replace(Regex("[aeiou]"), "")
            }
    }

    private fun levenshteinSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val maxLen = max(a.length, b.length)
        val dist = levenshteinDistance(a, b)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) {
                    prev
                } else {
                    1 + min(prev, min(dp[j], dp[j - 1]))
                }
                prev = temp
            }
        }
        return dp[b.length]
    }

    private const val MIN_MATCH_THRESHOLD = 0.58

    private val STOP_WORDS = setOf("the", "a", "an", "of", "in", "on", "to", "and")

    private val WORD_TO_DIGIT = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
        "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9
    )

    private val WORD_TO_NUM = WORD_TO_DIGIT + mapOf(
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
        "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
    )
}
