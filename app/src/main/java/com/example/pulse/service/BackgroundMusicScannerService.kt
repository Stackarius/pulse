package com.example.pulse.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.pulse.PulseApplication
import com.example.pulse.domain.model.Track
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BackgroundMusicScannerService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var scanJob: Job? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_FULL_SCAN
        when (action) {
            ACTION_START_FULL_SCAN -> {
                startForegroundNotification("Pulse Music Scanner", "Initializing library scan and lyrics discovery...", 0, 100, true)
                startFullScanAndLyricsFetch()
            }
            ACTION_START_LYRICS_ONLY -> {
                startForegroundNotification("Pulse Lyrics Fetcher", "Searching for tracks with missing lyrics...", 0, 100, true)
                startMissingLyricsFetchOnly()
            }
            ACTION_CANCEL_SCAN -> {
                cancelScan()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scanJob?.cancel()
        serviceScope.cancel()
        _scannerState.value = ScannerServiceState.Idle
        super.onDestroy()
    }

    private fun startFullScanAndLyricsFetch() {
        scanJob?.cancel()
        scanJob = serviceScope.launch {
            try {
                _scannerState.value = ScannerServiceState.Scanning(
                    message = "Scanning local music files & MediaStore...",
                    progress = 0.1f,
                    currentSong = null
                )
                updateNotification("Scanning local storage...", "Indexing songs and album artwork", 10, 100, true)

                val repository = PulseApplication.instance.musicRepository
                val scanResult = repository.scanLocalMusic()
                val scannedCount = scanResult.getOrDefault(0)

                delay(500)

                _scannerState.value = ScannerServiceState.Scanning(
                    message = "Found $scannedCount audio files. Discovering missing lyrics...",
                    progress = 0.3f,
                    currentSong = null
                )

                fetchLyricsForMissingTracks(scannedCount)
            } catch (e: CancellationException) {
                Log.d(TAG, "Scan job cancelled")
                _scannerState.value = ScannerServiceState.Idle
            } catch (e: Exception) {
                Log.e(TAG, "Error in background music scanner service", e)
                _scannerState.value = ScannerServiceState.Failed(e.message ?: "Unknown error occurred")
                updateNotification("Scan Failed", e.message ?: "Error scanning music", 0, 0, false)
            } finally {
                delay(2000)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startMissingLyricsFetchOnly() {
        scanJob?.cancel()
        scanJob = serviceScope.launch {
            try {
                fetchLyricsForMissingTracks(0)
            } catch (e: CancellationException) {
                Log.d(TAG, "Lyrics fetch job cancelled")
                _scannerState.value = ScannerServiceState.Idle
            } catch (e: Exception) {
                Log.e(TAG, "Error in lyrics fetching", e)
                _scannerState.value = ScannerServiceState.Failed(e.message ?: "Failed to fetch lyrics")
            } finally {
                delay(2000)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun fetchLyricsForMissingTracks(scannedTracksCount: Int) {
        val repository = PulseApplication.instance.musicRepository
        val missingTracks = repository.getTracksWithMissingLyrics()

        if (missingTracks.isEmpty()) {
            _scannerState.value = ScannerServiceState.Completed(
                tracksScanned = scannedTracksCount,
                lyricsFetched = 0
            )
            updateNotification(
                "All Lyrics Up-to-Date",
                "Your audio library is completely indexed with synchronized lyrics.",
                100, 100, false
            )
            return
        }

        var fetchedCount = 0
        val total = missingTracks.size

        missingTracks.forEachIndexed { index, track ->
            val progressFraction = (index + 1).toFloat() / total
            _scannerState.value = ScannerServiceState.FetchingLyrics(
                currentSong = track.title,
                artist = track.artist,
                currentIndex = index + 1,
                totalMissing = total,
                lyricsFoundCount = fetchedCount,
                progress = progressFraction
            )

            updateNotification(
                "Fetching Lyrics (${index + 1}/$total)",
                "Downloading: ${track.title} - ${track.artist}",
                index + 1,
                total,
                false
            )

            val fetchResult = repository.fetchAndStoreLyrics(track.id)
            val lyrics = fetchResult.getOrNull()
            if (!lyrics.isNullOrBlank()) {
                fetchedCount++
                Log.d(TAG, "Successfully fetched lyrics for: ${track.title}")
            }

            // Polite delay between requests to respect API rate limits
            delay(350)
        }

        _scannerState.value = ScannerServiceState.Completed(
            tracksScanned = scannedTracksCount,
            lyricsFetched = fetchedCount
        )

        updateNotification(
            "Library & Lyrics Sync Complete",
            "Scanned $scannedTracksCount tracks • $fetchedCount new lyrics downloaded.",
            100, 100, false
        )
    }

    private fun cancelScan() {
        scanJob?.cancel()
        _scannerState.value = ScannerServiceState.Idle
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Music Library Scanner & Lyrics Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows real-time progress for background music indexing and automated online lyrics downloading."
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun startForegroundNotification(title: String, content: String, progress: Int, max: Int, indeterminate: Boolean) {
        val notification = buildNotification(title, content, progress, max, indeterminate)
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(title: String, content: String, progress: Int, max: Int, indeterminate: Boolean) {
        val notification = buildNotification(title, content, progress, max, indeterminate)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(title: String, content: String, progress: Int, max: Int, indeterminate: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, BackgroundMusicScannerService::class.java).apply {
            action = ACTION_CANCEL_SCAN
        }
        val cancelPendingIntent = PendingIntent.getService(
            this, 1, cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPendingIntent)

        if (max > 0 || indeterminate) {
            builder.setProgress(max, progress, indeterminate)
        }

        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "pulse_music_scanner_channel"
        const val NOTIFICATION_ID = 2004

        const val ACTION_START_FULL_SCAN = "com.example.pulse.action.START_FULL_SCAN"
        const val ACTION_START_LYRICS_ONLY = "com.example.pulse.action.START_LYRICS_ONLY"
        const val ACTION_CANCEL_SCAN = "com.example.pulse.action.CANCEL_SCAN"

        private const val TAG = "MusicScannerService"

        private val _scannerState = MutableStateFlow<ScannerServiceState>(ScannerServiceState.Idle)
        val scannerState: StateFlow<ScannerServiceState> = _scannerState.asStateFlow()

        fun startFullScan(context: Context) {
            val intent = Intent(context, BackgroundMusicScannerService::class.java).apply {
                action = ACTION_START_FULL_SCAN
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun startLyricsFetchOnly(context: Context) {
            val intent = Intent(context, BackgroundMusicScannerService::class.java).apply {
                action = ACTION_START_LYRICS_ONLY
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopScan(context: Context) {
            val intent = Intent(context, BackgroundMusicScannerService::class.java).apply {
                action = ACTION_CANCEL_SCAN
            }
            context.startService(intent)
        }
    }
}

sealed class ScannerServiceState {
    object Idle : ScannerServiceState()

    data class Scanning(
        val message: String,
        val progress: Float,
        val currentSong: String?
    ) : ScannerServiceState()

    data class FetchingLyrics(
        val currentSong: String,
        val artist: String,
        val currentIndex: Int,
        val totalMissing: Int,
        val lyricsFoundCount: Int,
        val progress: Float
    ) : ScannerServiceState()

    data class Completed(
        val tracksScanned: Int,
        val lyricsFetched: Int,
        val timestamp: Long = System.currentTimeMillis()
    ) : ScannerServiceState()

    data class Failed(
        val reason: String
    ) : ScannerServiceState()
}
