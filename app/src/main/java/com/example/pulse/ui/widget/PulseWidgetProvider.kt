package com.example.pulse.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.pulse.PulseApplication
import com.example.R

class PulseWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.example.pulse.ACTION_PLAY_PAUSE"
        const val ACTION_SKIP_NEXT = "com.example.pulse.ACTION_SKIP_NEXT"

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val thisWidget = ComponentName(context, PulseWidgetProvider::class.java)
            val allWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)
            
            val intent = Intent(context, PulseWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, allWidgetIds)
            }
            context.sendBroadcast(intent)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        try {
            val playbackConnection = PulseApplication.instance.playbackConnection
            when (intent.action) {
                ACTION_PLAY_PAUSE -> {
                    val isPlaying = playbackConnection.isPlaying.value
                    if (isPlaying) {
                        playbackConnection.pause()
                    } else {
                        playbackConnection.play()
                    }
                    updateAllWidgets(context)
                }
                ACTION_SKIP_NEXT -> {
                    playbackConnection.skipToNext()
                    updateAllWidgets(context)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    private fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.pulse_widget_layout)

        try {
            val playbackConnection = PulseApplication.instance.playbackConnection
            val currentTrack = playbackConnection.currentTrack.value
            val isPlaying = playbackConnection.isPlaying.value

            if (currentTrack != null) {
                views.setTextViewText(R.id.widget_song_title, currentTrack.title)
                views.setTextViewText(R.id.widget_song_artist, currentTrack.artist)
            } else {
                views.setTextViewText(R.id.widget_song_title, "Not Playing")
                views.setTextViewText(R.id.widget_song_artist, "Pulse Player")
            }

            val playPauseIcon = if (isPlaying) {
                android.R.drawable.ic_media_pause
            } else {
                android.R.drawable.ic_media_play
            }
            views.setImageViewResource(R.id.widget_play_pause, playPauseIcon)

            // Setup Intents using FLAG_IMMUTABLE
            val playPauseIntent = Intent(context, PulseWidgetProvider::class.java).apply {
                action = ACTION_PLAY_PAUSE
            }
            val playPausePI = PendingIntent.getBroadcast(
                context, 0, playPauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_play_pause, playPausePI)

            val nextIntent = Intent(context, PulseWidgetProvider::class.java).apply {
                action = ACTION_SKIP_NEXT
            }
            val nextPI = PendingIntent.getBroadcast(
                context, 1, nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_next, nextPI)

        } catch (e: Exception) {
            e.printStackTrace()
        }

        appWidgetManager.updateAppWidget(widgetId, views)
    }
}
