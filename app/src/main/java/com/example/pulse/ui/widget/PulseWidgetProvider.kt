package com.example.pulse.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.pulse.PulseApplication
import com.example.pulse.data.local.ThemePreferences
import com.example.pulse.ui.share.ShareCardGenerator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class PulseWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.example.pulse.ACTION_PLAY_PAUSE"
        const val ACTION_SKIP_NEXT = "com.example.pulse.ACTION_SKIP_NEXT"
        const val ACTION_SKIP_PREVIOUS = "com.example.pulse.ACTION_SKIP_PREVIOUS"

        const val EXTRA_WIDGET_ACTION = "pulse_widget_action"
        const val WIDGET_ACTION_VOICE = "VOICE"
        const val WIDGET_ACTION_WRAPPED = "WRAPPED"

        fun updateAllWidgets(context: Context) {
            try {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val thisWidget = ComponentName(context, PulseWidgetProvider::class.java)
                val allWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)
                if (allWidgetIds.isEmpty()) return

                val intent = Intent(context, PulseWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, allWidgetIds)
                }
                context.sendBroadcast(intent)
            } catch (_: Exception) {
                // Ignore when running outside full AppWidget host
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        try {
            val playbackConnection = PulseApplication.instance.playbackConnection
            when (intent.action) {
                ACTION_PLAY_PAUSE -> {
                    if (playbackConnection.isPlaying.value) {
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
                ACTION_SKIP_PREVIOUS -> {
                    playbackConnection.skipToPrevious()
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

        val isDarkTheme = try {
            runBlocking { ThemePreferences(context.applicationContext).isDarkTheme.first() }
        } catch (_: Exception) {
            true
        }

        val bgRes = if (isDarkTheme) R.drawable.pulse_widget_bg else R.drawable.pulse_widget_bg_light
        val fgColor = if (isDarkTheme) Color.WHITE else Color.BLACK
        val mutedColor = if (isDarkTheme) Color.rgb(160, 160, 160) else Color.rgb(96, 96, 96)

        views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
        views.setTextColor(R.id.widget_song_title, fgColor)
        views.setTextColor(R.id.widget_song_artist, mutedColor)

        val iconIds = intArrayOf(
            R.id.widget_prev,
            R.id.widget_play_pause,
            R.id.widget_next,
            R.id.widget_voice,
            R.id.widget_wrapped
        )
        for (id in iconIds) {
            views.setInt(id, "setColorFilter", fgColor)
        }

        try {
            val playbackConnection = PulseApplication.instance.playbackConnection
            val currentTrack = playbackConnection.currentTrack.value
            val isPlaying = playbackConnection.isPlaying.value

            if (currentTrack != null) {
                views.setTextViewText(R.id.widget_song_title, currentTrack.title)
                views.setTextViewText(R.id.widget_song_artist, currentTrack.artist)

                val rawArt = ShareCardGenerator.loadTrackArtworkBitmap(context, currentTrack.albumArtUri)
                if (rawArt != null) {
                    val rounded = createRoundedSquareBitmap(rawArt, 128, 20f)
                    views.setImageViewBitmap(R.id.widget_album_art, rounded)
                    views.setInt(R.id.widget_album_art, "setColorFilter", 0)
                } else {
                    views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_pulse_headphone_splash)
                    views.setInt(R.id.widget_album_art, "setColorFilter", fgColor)
                }
            } else {
                views.setTextViewText(R.id.widget_song_title, "Not Playing")
                views.setTextViewText(R.id.widget_song_artist, "Pulse Audio")
                views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_pulse_headphone_splash)
                views.setInt(R.id.widget_album_art, "setColorFilter", fgColor)
            }

            views.setImageViewResource(
                R.id.widget_play_pause,
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )

            // Transport Broadcast PendingIntents
            views.setOnClickPendingIntent(
                R.id.widget_prev,
                buildBroadcastPendingIntent(context, 10, ACTION_SKIP_PREVIOUS)
            )
            views.setOnClickPendingIntent(
                R.id.widget_play_pause,
                buildBroadcastPendingIntent(context, 11, ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                buildBroadcastPendingIntent(context, 12, ACTION_SKIP_NEXT)
            )

            // Activity Launch & Shortcut PendingIntents
            views.setOnClickPendingIntent(
                R.id.widget_track_info_container,
                buildActivityPendingIntent(context, 20, null)
            )
            views.setOnClickPendingIntent(
                R.id.widget_voice,
                buildActivityPendingIntent(context, 21, WIDGET_ACTION_VOICE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_wrapped,
                buildActivityPendingIntent(context, 22, WIDGET_ACTION_WRAPPED)
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }

        appWidgetManager.updateAppWidget(widgetId, views)
    }

    private fun buildBroadcastPendingIntent(
        context: Context,
        requestCode: Int,
        action: String
    ): PendingIntent {
        val intent = Intent(context, PulseWidgetProvider::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildActivityPendingIntent(
        context: Context,
        requestCode: Int,
        widgetAction: String?
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (widgetAction != null) {
                putExtra(EXTRA_WIDGET_ACTION, widgetAction)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createRoundedSquareBitmap(source: Bitmap, sizePx: Int, radiusPx: Float): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, sizePx, sizePx)
        val rectF = RectF(rect)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(rectF, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, rect, rect, paint)
        return output
    }
}
