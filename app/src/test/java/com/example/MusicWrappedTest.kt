package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pulse.data.local.db.PulseDatabase
import com.example.pulse.data.local.entities.PlaybackHistoryEntity
import com.example.pulse.data.local.entities.TrackEntity
import com.example.pulse.data.repository.MusicRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MusicWrappedTest {

    private lateinit var database: PulseDatabase
    private lateinit var repository: MusicRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PulseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MusicRepositoryImpl(
            context = context,
            trackDao = database.trackDao(),
            playlistDao = database.playlistDao()
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun getMusicWrapped_isolatesMonthlyAndAggregatesAnnualHistoryAccurately() = runBlocking {
        val trackA = TrackEntity(
            id = 1L,
            title = "Midnight Skyline",
            artist = "Nova Pulse",
            album = "Monochrome",
            duration = 180_000L, // 3 mins
            path = "/music/a.mp3",
            albumArtUri = null,
            playCount = 10
        )
        val trackB = TrackEntity(
            id = 2L,
            title = "Quiet Harbor",
            artist = "Echo Vale",
            album = "Static Dawn",
            duration = 240_000L, // 4 mins
            path = "/music/b.mp3",
            albumArtUri = null,
            playCount = 2
        )
        val trackC = TrackEntity(
            id = 3L,
            title = "Last Winter",
            artist = "Archive",
            album = "2025",
            duration = 300_000L, // 5 mins
            path = "/music/c.mp3",
            albumArtUri = null,
            playCount = 4
        )
        database.trackDao().insertTracks(listOf(trackA, trackB, trackC))

        val playlistDao = database.playlistDao()
        // January 2026: 3x trackA (23:00 on Jan 10, 11, 12), 1x trackB (Jan 12 at 23:15)
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 1L, timestamp = timestampFor(2026, Calendar.JANUARY, 10, 23)))
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 1L, timestamp = timestampFor(2026, Calendar.JANUARY, 11, 23)))
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 1L, timestamp = timestampFor(2026, Calendar.JANUARY, 12, 23)))
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 2L, timestamp = timestampFor(2026, Calendar.JANUARY, 12, 23)))

        // March 2026: 2x trackB (Mar 5 at 9 AM)
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 2L, timestamp = timestampFor(2026, Calendar.MARCH, 5, 9)))
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 2L, timestamp = timestampFor(2026, Calendar.MARCH, 5, 9)))

        // November 2025: 2x trackC (should never leak into 2026 monthly or annual)
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 3L, timestamp = timestampFor(2025, Calendar.NOVEMBER, 14, 15)))
        playlistDao.insertHistory(PlaybackHistoryEntity(trackId = 3L, timestamp = timestampFor(2025, Calendar.NOVEMBER, 15, 15)))

        val janWrapped = repository.getMusicWrapped(isAnnual = false, year = 2026, monthIndex = Calendar.JANUARY)
        assertEquals("January 2026 Wrapped", janWrapped.periodTitle)
        assertEquals(4, janWrapped.totalTracksPlayed)
        assertEquals(13, janWrapped.totalMinutesListened) // 3*3 + 1*4 = 13 mins
        assertEquals(2, janWrapped.uniqueTracksCount)
        assertEquals(3, janWrapped.activeDaysCount)
        assertEquals("Monochrome", janWrapped.topAlbum)
        assertEquals("Late Night · 11 PM", janWrapped.peakListeningHour)
        assertEquals(50, janWrapped.replayIndexScore) // 1 - 2/4 = 50%
        assertEquals(3, janWrapped.longestStreakDays) // Jan 10, 11, 12 consecutive days
        assertTrue(janWrapped.milestones.any { it.contains("3-Day") })
        assertEquals("Nova Pulse", janWrapped.topArtists.first().artist)
        assertEquals(3, janWrapped.topArtists.first().totalPlays)
        assertEquals(1L, janWrapped.topTracks.first().id)
        assertEquals(3, janWrapped.topTracks.first().playCount)

        val annual2026 = repository.getMusicWrapped(isAnnual = true, year = 2026)
        assertEquals("2026 Annual Wrapped", annual2026.periodTitle)
        assertEquals(6, annual2026.totalTracksPlayed) // Jan (4) + Mar (2)
        assertEquals(21, annual2026.totalMinutesListened) // 3*3 + 3*4 = 21 mins
        assertEquals(2, annual2026.uniqueTracksCount)
        assertEquals(4, annual2026.activeDaysCount)
        assertTrue(annual2026.topTracks.none { it.id == 3L })

        val emptyFeb = repository.getMusicWrapped(isAnnual = false, year = 2026, monthIndex = Calendar.FEBRUARY)
        assertEquals(0, emptyFeb.totalTracksPlayed)
        assertEquals(0, emptyFeb.totalMinutesListened)
        assertEquals("No Listening Data", emptyFeb.personalityTitle)
        assertTrue(emptyFeb.topTracks.isEmpty())
    }

    private fun timestampFor(year: Int, month: Int, day: Int, hour: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 10)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
