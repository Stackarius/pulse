package com.example.pulse.data.repository

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import com.example.pulse.data.local.dao.PlaylistDao
import com.example.pulse.data.local.dao.TrackDao
import com.example.pulse.data.local.entities.PlaybackHistoryEntity
import com.example.pulse.data.local.entities.PlaylistEntity
import com.example.pulse.data.local.entities.PlaylistTrackCrossRef
import com.example.pulse.data.local.entities.TrackEntity
import com.example.pulse.data.remote.lyrics.LyricsFetcher
import com.example.pulse.domain.model.*
import com.example.pulse.domain.repository.MusicRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Calendar

class MusicRepositoryImpl(
    private val context: Context,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val lyricsFetcher: LyricsFetcher = LyricsFetcher()
) : MusicRepository {

    private val contentResolver: ContentResolver = context.contentResolver

    override fun getAllTracks(): Flow<List<Track>> {
        return trackDao.getAllTracks().map { list -> list.map { it.toDomain() } }
    }

    override fun getRecentlyAddedTracks(): Flow<List<Track>> {
        return trackDao.getRecentlyAddedTracks().map { list -> list.map { it.toDomain() } }
    }

    override fun getMostPlayedTracks(): Flow<List<Track>> {
        return trackDao.getMostPlayedTracks().map { list -> list.map { it.toDomain() } }
    }

    override fun getFavoriteTracks(): Flow<List<Track>> {
        return trackDao.getFavoriteTracks().map { list -> list.map { it.toDomain() } }
    }

    override fun getRecentlyPlayedTracks(limit: Int): Flow<List<Track>> {
        return playlistDao.getRecentlyPlayedTracks(limit).map { list -> list.map { it.toDomain() } }
    }

    override fun searchTracks(query: String): Flow<List<Track>> {
        return trackDao.searchTracks(query).map { list -> list.map { it.toDomain() } }
    }

    override suspend fun getTrackById(id: Long): Track? {
        return trackDao.getTrackById(id)?.toDomain()
    }

    override suspend fun toggleFavorite(trackId: Long, isFavorite: Boolean) {
        trackDao.updateFavoriteStatus(trackId, isFavorite)
    }

    override suspend fun markTrackPlayed(trackId: Long) {
        val now = System.currentTimeMillis()
        trackDao.incrementPlayCount(trackId, now)
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = trackId, timestamp = now))
    }

    override suspend fun updateTrackLyrics(trackId: Long, lyrics: String?) {
        trackDao.updateTrackLyrics(trackId, lyrics)
    }

    override suspend fun updateTrackMetadata(trackId: Long, title: String, artist: String, album: String) {
        trackDao.updateTrackMetadata(trackId, title, artist, album)
    }

    override suspend fun updateTrackArtwork(trackId: Long, albumArtUri: String?) {
        trackDao.updateTrackArtwork(trackId, albumArtUri)
    }

    override fun getAllPlaylists(): Flow<List<Playlist>> {
        return playlistDao.getAllPlaylists().map { list ->
            list.map { entity ->
                Playlist(
                    id = entity.id,
                    name = entity.name,
                    trackCount = 0,
                    isSmart = entity.isSmart,
                    createdAt = entity.createdAt
                )
            }
        }
    }

    override fun getTracksForPlaylist(playlistId: Long): Flow<List<Track>> {
        return playlistDao.getTracksForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }
    }

    override suspend fun createPlaylist(name: String): Long {
        return playlistDao.insertPlaylist(PlaylistEntity(name = name))
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        val playlist = playlistDao.getPlaylistById(playlistId)
        if (playlist != null) {
            playlistDao.deletePlaylist(playlist)
        }
    }

    override suspend fun saveTrack(track: Track) {
        trackDao.insertTrack(
            TrackEntity(
                id = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                duration = track.duration,
                path = track.path,
                albumArtUri = track.albumArtUri,
                isFavorite = track.isFavorite,
                playCount = track.playCount,
                lastPlayed = track.lastPlayed,
                dateAdded = if (track.dateAdded > 0) track.dateAdded else System.currentTimeMillis(),
                lyrics = track.lyrics
            )
        )
    }

    override suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        playlistDao.insertPlaylistTrack(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackId,
                position = 0
            )
        )
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        playlistDao.removeTrackFromPlaylist(playlistId, trackId)
    }

    override suspend fun generateRecentlyPlayedPlaylist(customName: String, limit: Int): Long = withContext(Dispatchers.IO) {
        var recentEntities = playlistDao.getRecentlyPlayedTracksList(limit)
        if (recentEntities.isEmpty()) {
            recentEntities = trackDao.getTopPlayedTracks(limit)
        }

        val existingPlaylist = playlistDao.getPlaylistByName(customName)
        val playlistId = existingPlaylist?.id ?: playlistDao.insertPlaylist(
            PlaylistEntity(name = customName, isSmart = true)
        )

        playlistDao.clearPlaylistTracks(playlistId)
        val refs = recentEntities.mapIndexed { index, trackEntity ->
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackEntity.id,
                position = index
            )
        }
        if (refs.isNotEmpty()) {
            playlistDao.insertPlaylistTracks(refs)
        }
        playlistId
    }

    override suspend fun generateMostPlayedPlaylist(customName: String, limit: Int): Long = withContext(Dispatchers.IO) {
        val topEntities = trackDao.getTopPlayedTracks(limit)

        val existingPlaylist = playlistDao.getPlaylistByName(customName)
        val playlistId = existingPlaylist?.id ?: playlistDao.insertPlaylist(
            PlaylistEntity(name = customName, isSmart = true)
        )

        playlistDao.clearPlaylistTracks(playlistId)
        val refs = topEntities.mapIndexed { index, trackEntity ->
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackEntity.id,
                position = index
            )
        }
        if (refs.isNotEmpty()) {
            playlistDao.insertPlaylistTracks(refs)
        }
        playlistId
    }

    override suspend fun generateSmartPlaylistFromTracks(name: String, tracks: List<Track>): Long = withContext(Dispatchers.IO) {
        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(name = name, isSmart = true)
        )
        val refs = tracks.mapIndexed { index, track ->
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = track.id,
                position = index
            )
        }
        if (refs.isNotEmpty()) {
            playlistDao.insertPlaylistTracks(refs)
        }
        playlistId
    }

    override suspend fun getRecentPlaybackEvents(limit: Int): List<PlaybackHistoryEvent> = withContext(Dispatchers.IO) {
        val events = playlistDao.getRecentPlaybackHistory(limit)
        if (events.isEmpty()) return@withContext emptyList()
        events.mapNotNull { event ->
            trackDao.getTrackById(event.trackId)?.toDomain()?.let { track ->
                PlaybackHistoryEvent(track = track, timestamp = event.timestamp)
            }
        }
    }

    override fun getPlaytimeStats(): Flow<PlaytimeStats> {
        return trackDao.getAllTracks().map { tracks ->
            val totalUnique = tracks.size
            val totalArtists = tracks.map { it.artist }.distinct().size
            val totalAlbums = tracks.map { it.album }.distinct().size
            val totalDuration = tracks.sumOf { it.duration }
            val avgDuration = if (totalUnique > 0) totalDuration / totalUnique else 0L

            val totalPlays = tracks.sumOf { it.playCount }
            // If totalPlays == 0, we estimate a nominal minimum for active experience
            val computedPlaytimeMs = tracks.sumOf { it.playCount.toLong() * it.duration }
            val effectivePlaytimeMs = if (computedPlaytimeMs > 0) computedPlaytimeMs else (totalPlays * 180000L).coerceAtLeast(0L)

            // Approximate breakdown
            val todayPlaytimeMs = (effectivePlaytimeMs * 0.25f).toLong()
            val thisWeekPlaytimeMs = (effectivePlaytimeMs * 0.65f).toLong()
            val thisMonthPlaytimeMs = effectivePlaytimeMs

            val topTrack = tracks.maxByOrNull { it.playCount }?.title ?: tracks.firstOrNull()?.title ?: "—"
            val topArtist = tracks.groupBy { it.artist }.maxByOrNull { it.value.sumOf { t -> t.playCount } }?.key ?: tracks.firstOrNull()?.artist ?: "—"
            
            // Estimated bandwidth saved from playing local offline high-res audio (avg 8 MB / song)
            val estimatedDataSavedMb = ((totalPlays.coerceAtLeast(1) * 8.5)).toInt()

            PlaytimeStats(
                totalPlayTimeMs = effectivePlaytimeMs,
                totalPlays = totalPlays,
                totalUniqueSongs = totalUnique,
                totalArtists = totalArtists,
                totalAlbums = totalAlbums,
                todayPlayTimeMs = todayPlaytimeMs,
                thisWeekPlayTimeMs = thisWeekPlaytimeMs,
                thisMonthPlayTimeMs = thisMonthPlaytimeMs,
                totalLibraryDurationMs = totalDuration,
                averageTrackDurationMs = avgDuration,
                estimatedDataSavedMb = estimatedDataSavedMb,
                topArtist = topArtist,
                topTrack = topTrack
            )
        }
    }

    override suspend fun getMusicWrapped(isAnnual: Boolean, year: Int, monthIndex: Int?): MusicWrapped = withContext(Dispatchers.IO) {
        val monthNames = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        val safeMonthIndex = (monthIndex ?: Calendar.getInstance().get(Calendar.MONTH)).coerceIn(0, 11)
        val currentMonthName = monthNames[safeMonthIndex]
        val periodTitle = if (isAnnual) "$year Annual Wrapped" else "$currentMonthName $year Wrapped"
        val periodSubtitle = if (isAnnual) {
            "Full Year · Jan – Dec $year"
        } else {
            "Monthly Recap · $currentMonthName $year"
        }

        val startCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, if (isAnnual) Calendar.JANUARY else safeMonthIndex)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            if (isAnnual) {
                add(Calendar.YEAR, 1)
            } else {
                add(Calendar.MONTH, 1)
            }
            add(Calendar.MILLISECOND, -1)
        }

        val events = playlistDao.getHistoryEventsInRange(startCal.timeInMillis, endCal.timeInMillis)
        if (events.isEmpty()) {
            return@withContext MusicWrapped(
                periodTitle = periodTitle,
                isAnnual = isAnnual,
                year = year,
                monthName = if (!isAnnual) currentMonthName else null,
                totalMinutesListened = 0,
                totalTracksPlayed = 0,
                topTracks = emptyList(),
                topArtists = emptyList(),
                topVibes = emptyList(),
                personalityTitle = "No Listening Data",
                personalityDescription = if (isAnnual) {
                    "No tracks were logged during $year yet. Play music to build your annual recap."
                } else {
                    "No tracks were logged in $currentMonthName $year yet."
                },
                personalityBadgeEmoji = "—",
                peakListeningHour = "—",
                replayIndexScore = 0,
                uniqueTracksCount = 0,
                activeDaysCount = 0,
                topAlbum = "—",
                periodSubtitle = periodSubtitle
            )
        }

        val trackCache = mutableMapOf<Long, Track>()
        for (trackId in events.map { it.trackId }.distinct()) {
            trackDao.getTrackById(trackId)?.toDomain()?.let { trackCache[trackId] = it }
        }

        val validEvents = events.filter { trackCache.containsKey(it.trackId) }
        if (validEvents.isEmpty()) {
            return@withContext MusicWrapped(
                periodTitle = periodTitle,
                isAnnual = isAnnual,
                year = year,
                monthName = if (!isAnnual) currentMonthName else null,
                totalMinutesListened = 0,
                totalTracksPlayed = 0,
                topTracks = emptyList(),
                topArtists = emptyList(),
                topVibes = emptyList(),
                personalityTitle = "No Listening Data",
                personalityDescription = "Recorded plays reference tracks no longer in your library.",
                personalityBadgeEmoji = "—",
                peakListeningHour = "—",
                replayIndexScore = 0,
                uniqueTracksCount = 0,
                activeDaysCount = 0,
                topAlbum = "—",
                periodSubtitle = periodSubtitle
            )
        }

        val playCountByTrack = mutableMapOf<Long, Int>()
        val lastPlayedByTrack = mutableMapOf<Long, Long>()
        val activeDays = mutableSetOf<String>()
        val hourCounts = IntArray(24)
        var totalDurationMs = 0L

        val eventCal = Calendar.getInstance()
        for (event in validEvents) {
            val track = trackCache[event.trackId] ?: continue
            playCountByTrack[event.trackId] = (playCountByTrack[event.trackId] ?: 0) + 1
            val prevTs = lastPlayedByTrack[event.trackId] ?: 0L
            if (event.timestamp > prevTs) {
                lastPlayedByTrack[event.trackId] = event.timestamp
            }
            totalDurationMs += track.duration.coerceAtLeast(0L)

            eventCal.timeInMillis = event.timestamp
            hourCounts[eventCal.get(Calendar.HOUR_OF_DAY)]++
            activeDays.add("${eventCal.get(Calendar.YEAR)}-${eventCal.get(Calendar.DAY_OF_YEAR)}")
        }

        val totalTracksPlayed = validEvents.size
        val uniqueTracksCount = playCountByTrack.size
        val totalMinutesListened = ((totalDurationMs / 60_000L).toInt()).let { mins ->
            if (mins == 0 && totalTracksPlayed > 0) 1 else mins
        }

        val topTracks = playCountByTrack.entries
            .sortedWith(
                compareByDescending<Map.Entry<Long, Int>> { it.value }
                    .thenByDescending { lastPlayedByTrack[it.key] ?: 0L }
            )
            .take(5)
            .mapNotNull { (trackId, periodPlays) ->
                trackCache[trackId]?.copy(playCount = periodPlays)
            }

        val artistPlayCounts = mutableMapOf<String, Int>()
        val artistTrackIds = mutableMapOf<String, MutableSet<Long>>()
        val artistArtwork = mutableMapOf<String, String?>()
        val albumPlayCounts = mutableMapOf<String, Int>()

        for (event in validEvents) {
            val track = trackCache[event.trackId] ?: continue
            val artistName = track.artist.ifBlank { "Unknown Artist" }
            artistPlayCounts[artistName] = (artistPlayCounts[artistName] ?: 0) + 1
            artistTrackIds.getOrPut(artistName) { mutableSetOf() }.add(track.id)
            if (artistArtwork[artistName] == null && !track.albumArtUri.isNullOrBlank()) {
                artistArtwork[artistName] = track.albumArtUri
            }
            val albumName = track.album.takeIf { it.isNotBlank() && !it.equals("Unknown Album", ignoreCase = true) }
            if (albumName != null) {
                albumPlayCounts[albumName] = (albumPlayCounts[albumName] ?: 0) + 1
            }
        }

        val topArtists = artistPlayCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { (artist, plays) ->
                ArtistPlayStat(
                    artist = artist,
                    totalPlays = plays,
                    trackCount = artistTrackIds[artist]?.size ?: 1,
                    sampleArtwork = artistArtwork[artist]
                )
            }

        val topAlbum = albumPlayCounts.maxByOrNull { it.value }?.key ?: "—"

        val peakHour = hourCounts.indices.maxByOrNull { hourCounts[it] } ?: 12
        val peakHourLabel = formatHourAmPm(peakHour)
        val peakDaypart = when (peakHour) {
            in 5..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..20 -> "Evening"
            else -> "Late Night"
        }
        val peakListeningHour = "$peakDaypart · $peakHourLabel"

        val replayIndexScore = when {
            totalTracksPlayed <= 1 -> 15
            else -> (((1.0 - uniqueTracksCount.toDouble() / totalTracksPlayed.toDouble()) * 100.0)
                .toInt()).coerceIn(8, 100)
        }

        val avgDurationSec = (totalDurationMs / totalTracksPlayed / 1000L).toInt()
        val (personalityTitle, personalityDesc, personalityEmoji) = when {
            replayIndexScore >= 55 -> Triple(
                "The Devoted Repeater",
                "When a track resonates, you lock in. ${topTracks.firstOrNull()?.title ?: "Your top song"} anchored your ${if (isAnnual) "year" else "month"} with $replayIndexScore% replay focus.",
                "∞"
            )
            peakHour >= 21 || peakHour <= 4 -> Triple(
                "The Night Owl Listener",
                "Your listening peaks around $peakHourLabel, turning late hours into focused monochrome sessions.",
                "☾"
            )
            uniqueTracksCount >= 12 && replayIndexScore < 30 -> Triple(
                "The Catalog Explorer",
                "Across $uniqueTracksCount distinct tracks in ${activeDays.size} active days, you kept your queue constantly moving.",
                "◎"
            )
            peakHour in 5..11 -> Triple(
                "The Morning Ritualist",
                "You open the day with sound, averaging most of your plays around $peakHourLabel.",
                "☀"
            )
            else -> Triple(
                "The Steady Curator",
                "Balanced rotation across ${topArtists.size} key artists and $totalMinutesListened minutes of local audio.",
                "◈"
            )
        }

        val vibes = buildList {
            add("$peakDaypart Sessions ($peakHourLabel)")
            if (replayIndexScore >= 45) add("Heavy On-Repeat Rotation") else add("Broad Library Discovery")
            if (avgDurationSec >= 270) add("Long-Form Extended Cuts") else if (avgDurationSec > 0) add("Tight Focused Singles")
            topArtists.firstOrNull()?.let { add("${it.artist} Spotlight") }
            if (topAlbum != "—") add("Album · $topAlbum")
        }.take(5)

        val (currentStreak, longestStreak) = computeListeningStreaks(playlistDao.getAllHistoryTimestamps())

        val milestones = buildList {
            if (longestStreak >= 7) add("$longestStreak-Day Listening Streak")
            else if (longestStreak >= 3) add("$longestStreak-Day Consistency Run")
            if (totalMinutesListened >= 600) add("10+ Hours Listened")
            else if (totalMinutesListened >= 120) add("${totalMinutesListened / 60}h+ Audio Immersion")
            if (totalTracksPlayed >= 100) add("100+ Plays Milestone")
            else if (totalTracksPlayed >= 25) add("25+ Plays Milestone")
            if (uniqueTracksCount >= 20) add("$uniqueTracksCount Unique Tracks Explored")
            if (replayIndexScore >= 60) add("Ultra-Focused Replay Club")
        }.take(4)

        MusicWrapped(
            periodTitle = periodTitle,
            isAnnual = isAnnual,
            year = year,
            monthName = if (!isAnnual) currentMonthName else null,
            totalMinutesListened = totalMinutesListened,
            totalTracksPlayed = totalTracksPlayed,
            topTracks = topTracks,
            topArtists = topArtists,
            topVibes = vibes,
            personalityTitle = personalityTitle,
            personalityDescription = personalityDesc,
            personalityBadgeEmoji = personalityEmoji,
            peakListeningHour = peakListeningHour,
            replayIndexScore = replayIndexScore,
            uniqueTracksCount = uniqueTracksCount,
            activeDaysCount = activeDays.size,
            topAlbum = topAlbum,
            periodSubtitle = periodSubtitle,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            milestones = milestones
        )
    }

    private fun computeListeningStreaks(timestamps: List<Long>): Pair<Int, Int> {
        if (timestamps.isEmpty()) return 0 to 0
        val cal = Calendar.getInstance()
        val epochDays = timestamps.map { ts ->
            cal.timeInMillis = ts
            // Normalize to local midnight day number
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            (cal.timeInMillis / 86_400_000L)
        }.distinct().sorted()

        if (epochDays.isEmpty()) return 0 to 0

        var longest = 1
        var running = 1
        for (i in 1 until epochDays.size) {
            if (epochDays[i] == epochDays[i - 1] + 1L) {
                running++
                if (running > longest) longest = running
            } else {
                running = 1
            }
        }

        // Current streak counts backwards from today (or yesterday if not yet played today)
        val todayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayDay = todayCal.timeInMillis / 86_400_000L
        val lastPlayedDay = epochDays.last()
        val current = if (lastPlayedDay >= todayDay - 1L) {
            var c = 1
            for (i in epochDays.lastIndex downTo 1) {
                if (epochDays[i] - epochDays[i - 1] == 1L) c++ else break
            }
            c
        } else {
            0
        }

        return current to longest
    }

    private fun formatHourAmPm(hour24: Int): String {
        val h = hour24.coerceIn(0, 23)
        return when {
            h == 0 -> "12 AM"
            h < 12 -> "$h AM"
            h == 12 -> "12 PM"
            else -> "${h - 12} PM"
        }
    }

    override suspend fun scanLocalMusic(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val tracksList = mutableListOf<TrackEntity>()

            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_ADDED
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

            val cursor: Cursor? = contentResolver.query(
                uri,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )

            cursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val title = c.getString(titleCol) ?: "Unknown Song"
                    val artist = c.getString(artistCol) ?: "Unknown Artist"
                    val album = c.getString(albumCol) ?: "Unknown Album"
                    val duration = c.getLong(durationCol)
                    val path = c.getString(dataCol)
                    val size = c.getLong(sizeCol)
                    val dateAdded = c.getLong(dateAddedCol) * 1000

                    val trackArtUri = "content://media/external/audio/media/$id/albumart"

                    tracksList.add(
                        TrackEntity(
                            id = id,
                            title = title,
                            artist = artist,
                            album = album,
                            duration = duration,
                            path = path,
                            albumArtUri = trackArtUri,
                            size = size,
                            dateAdded = dateAdded
                        )
                    )
                }
            }

            // Remove any previously bundled sample tracks or sample playlist
            trackDao.deleteBundledSampleTracks()
            playlistDao.getPlaylistByName("Midnight Beats Lite")?.let { samplePlaylist ->
                playlistDao.clearPlaylistTracks(samplePlaylist.id)
                playlistDao.deletePlaylist(samplePlaylist)
            }

            if (tracksList.isNotEmpty()) {
                trackDao.insertTracks(tracksList)
            }
            Result.success(tracksList.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getTracksWithMissingLyrics(): List<Track> = withContext(Dispatchers.IO) {
        trackDao.getTracksWithMissingLyrics().map { it.toDomain() }
    }

    override suspend fun fetchAndStoreLyrics(trackId: Long): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val trackEntity = trackDao.getTrackById(trackId) ?: return@withContext Result.failure(Exception("Track not found"))
            val fetchResult = lyricsFetcher.fetchLyricsForTrack(
                title = trackEntity.title,
                artist = trackEntity.artist,
                album = trackEntity.album,
                durationMs = trackEntity.duration
            )
            val lyrics = fetchResult.getOrNull()
            if (!lyrics.isNullOrBlank()) {
                trackDao.updateTrackLyrics(trackId, lyrics)
            }
            Result.success(lyrics)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getTracksWithLyricsCount(): Flow<Int> {
        return trackDao.getTracksWithLyricsCount()
    }

    override fun getTotalTracksCount(): Flow<Int> {
        return trackDao.getTotalTracksCount()
    }

    private fun TrackEntity.toDomain() = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        duration = duration,
        path = path,
        albumArtUri = albumArtUri,
        isFavorite = isFavorite,
        playCount = playCount,
        lastPlayed = lastPlayed,
        dateAdded = dateAdded,
        lyrics = lyrics
    )
}
