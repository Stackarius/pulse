package com.example.pulse.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.pulse.domain.model.MusicWrapped
import com.example.pulse.domain.model.Track
import java.io.File
import java.io.FileOutputStream

/**
 * Renders high-contrast monochrome editorial PNG cards for Music Wrapped recaps and Lyrics quotes,
 * and exports them securely through [FileProvider] without requiring external storage permissions.
 */
object ShareCardGenerator {

    private const val CARD_WIDTH = 1080
    private const val CARD_HEIGHT = 1350

    fun renderWrappedCardBitmap(
        wrapped: MusicWrapped,
        isDarkTheme: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bg = if (isDarkTheme) Color.BLACK else Color.WHITE
        val surface = if (isDarkTheme) Color.rgb(18, 18, 18) else Color.rgb(245, 245, 245)
        val fg = if (isDarkTheme) Color.WHITE else Color.BLACK
        val muted = if (isDarkTheme) Color.rgb(165, 165, 165) else Color.rgb(95, 95, 95)
        val border = if (isDarkTheme) Color.rgb(46, 46, 46) else Color.rgb(218, 218, 218)

        canvas.drawColor(bg)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = border
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = surface
        }

        // Outer editorial frame
        canvas.drawRoundRect(RectF(40f, 40f, CARD_WIDTH - 40f, CARD_HEIGHT - 40f), 42f, 42f, strokePaint)

        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 58f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val statValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 52f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val smallMutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        var y = 118f
        canvas.drawText("PULSE · MUSIC WRAPPED", 84f, y, labelPaint)
        y += 72f

        val titleLayout = StaticLayout.Builder.obtain(
            wrapped.periodTitle,
            0,
            wrapped.periodTitle.length,
            titlePaint,
            CARD_WIDTH - 168
        ).setMaxLines(2).build()
        canvas.save()
        canvas.translate(84f, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 16f

        canvas.drawText(
            wrapped.personalityTitle + if (wrapped.currentStreakDays > 1) " · ${wrapped.currentStreakDays}d streak" else "",
            84f,
            y,
            smallMutedPaint
        )
        y += 46f

        // 2x2 Summary Stat Grid
        val cardLeft = 84f
        val cardGap = 24f
        val cellWidth = (CARD_WIDTH - 168f - cardGap) / 2f
        val cellHeight = 148f

        val stats = listOf(
            "MINUTES" to wrapped.totalMinutesListened.toString(),
            "PLAYS" to wrapped.totalTracksPlayed.toString(),
            "UNIQUE TRACKS" to wrapped.uniqueTracksCount.toString(),
            "PEAK HOUR" to wrapped.peakListeningHour
        )
        stats.forEachIndexed { idx, (label, value) ->
            val col = idx % 2
            val row = idx / 2
            val left = cardLeft + col * (cellWidth + cardGap)
            val top = y + row * (cellHeight + cardGap)
            val rect = RectF(left, top, left + cellWidth, top + cellHeight)
            canvas.drawRoundRect(rect, 26f, 26f, fillPaint)
            canvas.drawRoundRect(rect, 26f, 26f, strokePaint)
            canvas.drawText(label, left + 28f, top + 46f, labelPaint)
            val valueSizePaint = if (value.length > 10) boldBodyPaint else statValuePaint
            val displayValue = ellipsize(value, 18)
            canvas.drawText(displayValue, left + 28f, top + 110f, valueSizePaint)
        }
        y += cellHeight * 2 + cardGap + 48f

        // Top Artists
        if (wrapped.topArtists.isNotEmpty()) {
            canvas.drawText("TOP ARTISTS", 84f, y, labelPaint)
            y += 28f
            val boxTop = y
            val artists = wrapped.topArtists.take(3)
            val boxHeight = 32f + artists.size * 64f
            val boxRect = RectF(84f, boxTop, CARD_WIDTH - 84f, boxTop + boxHeight)
            canvas.drawRoundRect(boxRect, 26f, 26f, fillPaint)
            canvas.drawRoundRect(boxRect, 26f, 26f, strokePaint)

            var rowY = boxTop + 56f
            artists.forEachIndexed { i, artist ->
                canvas.drawText("#${i + 1}  ${ellipsize(artist.artist, 28)}", 116f, rowY, boldBodyPaint)
                val playsText = "${artist.totalPlays} plays"
                val playsW = smallMutedPaint.measureText(playsText)
                canvas.drawText(playsText, CARD_WIDTH - 116f - playsW, rowY, smallMutedPaint)
                rowY += 62f
            }
            y = boxTop + boxHeight + 44f
        }

        // Top Tracks
        if (wrapped.topTracks.isNotEmpty()) {
            canvas.drawText("TOP TRACKS", 84f, y, labelPaint)
            y += 28f
            val boxTop = y
            val tracks = wrapped.topTracks.take(3)
            val boxHeight = 32f + tracks.size * 64f
            val boxRect = RectF(84f, boxTop, CARD_WIDTH - 84f, boxTop + boxHeight)
            canvas.drawRoundRect(boxRect, 26f, 26f, fillPaint)
            canvas.drawRoundRect(boxRect, 26f, 26f, strokePaint)

            var rowY = boxTop + 56f
            tracks.forEachIndexed { i, track ->
                canvas.drawText("#${i + 1}  ${ellipsize(track.title, 26)}", 116f, rowY, bodyPaint)
                val countText = "${track.playCount}×"
                val countW = boldBodyPaint.measureText(countText)
                canvas.drawText(countText, CARD_WIDTH - 116f - countW, rowY, boldBodyPaint)
                rowY += 62f
            }
        }

        // Footer
        canvas.drawText("PULSE AUDIO", 84f, CARD_HEIGHT - 84f, labelPaint)
        val badgeText = "REPLAY INDEX ${wrapped.replayIndexScore}%"
        val badgeW = labelPaint.measureText(badgeText)
        canvas.drawText(badgeText, CARD_WIDTH - 84f - badgeW, CARD_HEIGHT - 84f, labelPaint)

        return bitmap
    }

    fun renderLyricCardBitmap(
        track: Track,
        lyricLines: List<String>,
        isDarkTheme: Boolean,
        artworkBitmap: Bitmap? = null
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bg = if (isDarkTheme) Color.BLACK else Color.WHITE
        val surface = if (isDarkTheme) Color.rgb(18, 18, 18) else Color.rgb(245, 245, 245)
        val fg = if (isDarkTheme) Color.WHITE else Color.BLACK
        val muted = if (isDarkTheme) Color.rgb(165, 165, 165) else Color.rgb(95, 95, 95)
        val border = if (isDarkTheme) Color.rgb(46, 46, 46) else Color.rgb(218, 218, 218)

        canvas.drawColor(bg)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = border
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = surface
        }

        canvas.drawRoundRect(RectF(40f, 40f, CARD_WIDTH - 40f, CARD_HEIGHT - 40f), 42f, 42f, strokePaint)

        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 48f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val trackTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        // Top Track Header Pill
        val headerRect = RectF(84f, 92f, CARD_WIDTH - 84f, 248f)
        canvas.drawRoundRect(headerRect, 28f, 28f, fillPaint)
        canvas.drawRoundRect(headerRect, 28f, 28f, strokePaint)

        val artSize = 112f
        val artRect = RectF(108f, 114f, 108f + artSize, 114f + artSize)
        if (artworkBitmap != null) {
            canvas.save()
            val clipPath = android.graphics.Path().apply {
                addRoundRect(artRect, 18f, 18f, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(artworkBitmap, null, artRect, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
            canvas.drawRoundRect(artRect, 18f, 18f, strokePaint)
        } else {
            canvas.drawRoundRect(artRect, 18f, 18f, strokePaint)
            val initial = track.title.take(1).uppercase()
            canvas.drawText(initial, artRect.centerX() - 14f, artRect.centerY() + 16f, trackTitlePaint)
        }

        canvas.drawText(ellipsize(track.title, 26), 248f, 164f, trackTitlePaint)
        canvas.drawText(ellipsize(track.artist, 32), 248f, 206f, artistPaint)

        // Lyric Quote Body
        val cleanedLines = lyricLines
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(5)
        val quoteBody = if (cleanedLines.isNotEmpty()) {
            cleanedLines.joinToString("\n\n")
        } else {
            "\"${track.title}\"\n${track.artist}"
        }

        val quoteLayout = StaticLayout.Builder.obtain(
            quoteBody,
            0,
            quoteBody.length,
            quotePaint,
            CARD_WIDTH - 176
        ).setLineSpacing(10f, 1.0f)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()

        val availableTop = 320f
        val availableBottom = CARD_HEIGHT - 160f
        val quoteY = (availableTop + (availableBottom - availableTop - quoteLayout.height) / 2f)
            .coerceAtLeast(availableTop)

        canvas.save()
        canvas.translate(88f, quoteY)
        quoteLayout.draw(canvas)
        canvas.restore()

        // Footer
        canvas.drawText("LYRICS · PULSE AUDIO", 84f, CARD_HEIGHT - 84f, labelPaint)
        val albumLabel = track.album.takeIf { it.isNotBlank() && !it.equals("Unknown Album", true) }
        if (albumLabel != null) {
            val truncatedAlbum = ellipsize(albumLabel.uppercase(), 24)
            val w = labelPaint.measureText(truncatedAlbum)
            canvas.drawText(truncatedAlbum, CARD_WIDTH - 84f - w, CARD_HEIGHT - 84f, labelPaint)
        }

        return bitmap
    }

    fun loadTrackArtworkBitmap(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        if (uriString.startsWith("http://", true) || uriString.startsWith("https://", true)) return null
        return try {
            val uri = Uri.parse(uriString)
            val stream = context.contentResolver.openInputStream(uri) ?: return null
            stream.use { input ->
                BitmapFactory.decodeStream(input)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun saveBitmapAndCreateShareIntent(
        context: Context,
        bitmap: Bitmap,
        filenamePrefix: String,
        shareSubject: String
    ): Intent {
        val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        dir.listFiles()?.forEach { old ->
            if (old.lastModified() < cutoff) old.delete()
        }

        val safeName = filenamePrefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40)
        val outFile = File(dir, "${safeName}_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, shareSubject)
    }

    private fun ellipsize(text: String, maxChars: Int): String {
        val clean = text.trim()
        return if (clean.length <= maxChars) clean else clean.take((maxChars - 1).coerceAtLeast(1)) + "…"
    }
}
