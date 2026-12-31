package com.apom.music.feature.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.apom.music.core.model.LyricLine
import com.apom.music.core.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Renders a crisp 1080x1920 vertical story card PNG (cover backdrop, rounded artwork,
 * bold lyric line, optional RTL translation, track metadata, and APOM mark) and opens
 * the Android share sheet via FileProvider.
 */
suspend fun shareLyricStoryCardAsImage(
    context: Context,
    track: Track,
    line: LyricLine,
    accentColor: Color,
) {
    val file = withContext(Dispatchers.IO) {
        val artwork = loadArtworkBitmap(context, track.artworkUrl)
        val bitmap = renderStoryCardBitmap(artwork, track, line, accentColor.toArgb())
        val outDir = File(context.cacheDir, "shared_lyrics").apply { mkdirs() }
        val outFile = File(outDir, "apom_lyric_card.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
        }
        bitmap.recycle()
        outFile
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share lyric card"))
}

private suspend fun loadArtworkBitmap(context: Context, url: String?): Bitmap? {
    if (url.isNullOrBlank()) return null
    return runCatching {
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(512)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(req)
        ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()
}

private fun renderStoryCardBitmap(
    artwork: Bitmap?,
    track: Track,
    line: LyricLine,
    accentArgb: Int,
): Bitmap {
    val w = 1080
    val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // 1. Rich background gradient derived from cover accent
    val darkBase = AndroidColor.rgb(11, 13, 18)
    val topColor = blendColors(accentArgb, darkBase, 0.35f)
    val midColor = blendColors(accentArgb, darkBase, 0.65f)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(topColor, midColor, darkBase),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

    // 2. Soft low-res stretched artwork glow behind card
    if (artwork != null && !artwork.isRecycled) {
        val tiny = Bitmap.createScaledBitmap(artwork, 36, 36, true)
        val softPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = 115 }
        canvas.drawBitmap(tiny, null, RectF(-120f, -120f, w + 120f, h + 120f), softPaint)
        tiny.recycle()
        val dimPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    AndroidColor.argb(110, 8, 10, 14),
                    AndroidColor.argb(165, 8, 10, 14),
                    AndroidColor.argb(235, 8, 10, 14),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dimPaint)
    }

    // 3. Elevated frosted central card
    val cardRect = RectF(84f, 360f, w - 84f, h - 380f)
    val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(205, 22, 25, 32)
    }
    canvas.drawRoundRect(cardRect, 64f, 64f, cardBg)
    val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = AndroidColor.argb(48, 255, 255, 255)
    }
    canvas.drawRoundRect(cardRect, 64f, 64f, cardStroke)

    // 4. Header: rounded square cover + title + artist
    val artSize = 152f
    val artRect = RectF(cardRect.left + 64f, cardRect.top + 68f, cardRect.left + 64f + artSize, cardRect.top + 68f + artSize)
    if (artwork != null && !artwork.isRecycled) {
        val clipPath = Path().apply { addRoundRect(artRect, 34f, 34f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(artwork, null, artRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        canvas.restore()
    } else {
        val placeholder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentArgb }
        canvas.drawRoundRect(artRect, 34f, 34f, placeholder)
    }

    val textStartX = artRect.right + 36f
    val metaMaxW = (cardRect.right - 64f - textStartX).toInt().coerceAtLeast(200)
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 46f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(200, 255, 255, 255)
        textSize = 34f
    }
    val titleLayout = StaticLayout.Builder.obtain(track.title, 0, track.title.length, titlePaint, metaMaxW)
        .setMaxLines(2)
        .setEllipsize(android.text.TextUtils.TruncateAt.END)
        .build()
    canvas.save()
    canvas.translate(textStartX, artRect.top + 18f)
    titleLayout.draw(canvas)
    canvas.restore()

    val artistLayout = StaticLayout.Builder.obtain(track.artist, 0, track.artist.length, artistPaint, metaMaxW)
        .setMaxLines(1)
        .setEllipsize(android.text.TextUtils.TruncateAt.END)
        .build()
    canvas.save()
    canvas.translate(textStartX, artRect.top + 28f + titleLayout.height)
    artistLayout.draw(canvas)
    canvas.restore()

    // 5. Lyric text (centered vertically in the body)
    val bodyW = (cardRect.width() - 128f).toInt()
    val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = if (line.text.length > 70) 54f else 66f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val lyricLayout = StaticLayout.Builder.obtain(line.text, 0, line.text.length, lyricPaint, bodyW)
        .setLineSpacing(12f, 1.08f)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .build()

    val translation = line.persianTranslation?.takeIf { it.isNotBlank() }
    val transPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(225, 235, 240, 255)
        textSize = 44f
    }
    val transLayout = translation?.let {
        StaticLayout.Builder.obtain(it, 0, it.length, transPaint, bodyW)
            .setLineSpacing(10f, 1.15f)
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
            .build()
    }

    val totalTextH = lyricLayout.height + (transLayout?.let { it.height + 44f } ?: 0f)
    val bodyTop = artRect.bottom + 80f
    val bodyBottom = cardRect.bottom - 140f
    val startY = (bodyTop + (bodyBottom - bodyTop - totalTextH) / 2f).coerceAtLeast(bodyTop)

    // Decorative quote bar
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blendColors(accentArgb, AndroidColor.WHITE, 0.45f) }
    canvas.drawRoundRect(RectF(cardRect.left + 64f, startY - 34f, cardRect.left + 150f, startY - 22f), 6f, 6f, barPaint)

    canvas.save()
    canvas.translate(cardRect.left + 64f, startY)
    lyricLayout.draw(canvas)
    if (transLayout != null) {
        canvas.translate(0f, lyricLayout.height + 44f)
        transLayout.draw(canvas)
    }
    canvas.restore()

    // 6. Minimalist footer brand
    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(165, 255, 255, 255)
        textSize = 30f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        letterSpacing = 0.08f
    }
    canvas.drawText("apom  •  Alfred's Part of Mind", cardRect.left + 64f, cardRect.bottom - 62f, footerPaint)

    return bmp
}

private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
    val inv = 1f - ratio
    val r = (AndroidColor.red(c1) * inv + AndroidColor.red(c2) * ratio).toInt().coerceIn(0, 255)
    val g = (AndroidColor.green(c1) * inv + AndroidColor.green(c2) * ratio).toInt().coerceIn(0, 255)
    val b = (AndroidColor.blue(c1) * inv + AndroidColor.blue(c2) * ratio).toInt().coerceIn(0, 255)
    return AndroidColor.rgb(r, g, b)
}
