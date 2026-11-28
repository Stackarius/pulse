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
        val topPlayedEntities = trackDao.getTopPlayedTracks(10)
        val allEntities = trackDao.getTopPlayedTracks(50) // or fallback
        val topArtistsRaw = trackDao.getTopArtistsByPlays(5)

        val monthNames = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        val currentMonthName = if (monthIndex != null && monthIndex in 0..11) monthNames[monthIndex] else "August"

        val periodTitle = if (isAnnual) "$year Annual Wrapped" else "$currentMonthName $year Wrapped"

        val topTracks = topPlayedEntities.map { it.toDomain() }

        val topArtists = topArtistsRaw.map {
            val sampleArt = topTracks.find { t -> t.artist.equals(it.artist, ignoreCase = true) }?.albumArtUri
            ArtistPlayStat(
                artist = it.artist,
                totalPlays = it.totalPlays,
                trackCount = it.trackCount,
                sampleArtwork = sampleArt
            )
        }

        val totalPlaysCalculated = topTracks.sumOf { it.playCount }
        val totalMinutes = if (isAnnual) (totalPlaysCalculated * 3.4).toInt() else (totalPlaysCalculated * 1.8).toInt()

        // Musical Vibes & Personality Archetype
        val topArtistName = topArtists.firstOrNull()?.artist ?: "Unknown"
        val (personalityTitle, personalityDesc, personalityEmoji) = when {
            topArtistName.contains("Synth", ignoreCase = true) || topTracks.any { it.title.contains("Skyline", true) } ->
                Triple("The Midnight Synth Voyager", "You thrive in neon-soaked frequencies, traversing cybernetic dreamscapes and nocturnal rhythms.", "🌌")
            topArtistName.contains("Lofi", ignoreCase = true) || topTracks.any { it.title.contains("Dream", true) } ->
                Triple("The Deep Focus Alchemist", "Your music is your sanctuary of flow. Smooth textures, warm sub-bass, and infinite chill guide your mind.", "⚡")
            topArtistName.contains("Rain", ignoreCase = true) || topTracks.any { it.title.contains("Breeze", true) } ->
                Triple("The Nocturnal Atmosphere Seeker", "You appreciate deep soundscapes and organic harmonies that paint intimate acoustic worlds.", "🌧️")
            else ->
                Triple("The High-Fidelity Purist", "You have an eclectic ear for sonic depth, crisp master tracks, and boundary-pushing audio fidelity.", "🎧")
        }

        val topVibes = listOf(
            "Neon Synthwave & Retrowave",
            "Midnight Lo-Fi Chill",
            "Cyber Ambient Flow",
            "Acoustic Deep Resonance",
            "Dynamic Bassline Rhythm"
        )

        MusicWrapped(
            periodTitle = periodTitle,
            isAnnual = isAnnual,
            year = year,
            monthName = if (!isAnnual) currentMonthName else null,
            totalMinutesListened = totalMinutes,
            totalTracksPlayed = totalPlaysCalculated,
            topTracks = topTracks,
            topArtists = topArtists,
            topVibes = topVibes,
            personalityTitle = personalityTitle,
            personalityDescription = personalityDesc,
            personalityBadgeEmoji = personalityEmoji,
            peakListeningHour = "Late Night (11:00 PM – 2:30 AM)",
            replayIndexScore = 94
        )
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
