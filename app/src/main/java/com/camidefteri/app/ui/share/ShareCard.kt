package com.camidefteri.app.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.camidefteri.app.R
import com.camidefteri.app.domain.ProfileStats
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Texts for the card, taken from resources so the card follows the app language. */
data class ShareCardLabels(
    val appName: String,
    val bigLabel: String,
    val famous: String,
    val districts: String,
    val achievements: String,
    val thisMonth: String,
    val verified: String,
    val city: String,
    val date: String,
) {
    companion object {
        fun from(context: Context, stats: ProfileStats) = ShareCardLabels(
            // Locale-aware: "Cami Defteri" -> "CAMİ DEFTERİ" in Turkish.
            appName = context.getString(R.string.app_name).uppercase(context.resources.configuration.locales[0]),
            bigLabel = context.getString(R.string.share_card_big_label),
            famous = context.getString(R.string.goal_famous50),
            districts = context.getString(R.string.share_card_districts),
            achievements = context.getString(R.string.share_card_achievements),
            thisMonth = context.getString(R.string.share_card_month),
            verified = context.getString(R.string.share_card_verified, stats.mosques),
            city = context.getString(R.string.share_card_city),
            date = DateFormat.getDateInstance(DateFormat.LONG).format(Date()),
        )
    }
}

/**
 * Draws the share card: a 1080x1350 (4:5) image that looks good in WhatsApp and Instagram.
 * Plain Canvas drawing, so it works offline and needs no screen.
 */
object ShareCard {
    const val WIDTH = 1080
    const val HEIGHT = 1350

    private const val TEAL_TOP = 0xFF0F5C55.toInt()
    private const val TEAL_BOTTOM = 0xFF08332F.toInt()
    private const val GOLD = 0xFFC9A227.toInt()
    private const val CREAM = 0xFFFBF8F1.toInt()
    private const val CREAM_DIM = 0xB3FBF8F1.toInt()
    private const val SKYLINE = 0xFF115750.toInt()
    private const val TILE = 0x1FFBF8F1

    fun render(stats: ProfileStats, labels: ShareCardLabels, name: String?): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = WIDTH.toFloat()

        // Background and skyline.
        c.drawRect(0f, 0f, w, HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), TEAL_TOP, TEAL_BOTTOM, Shader.TileMode.CLAMP)
        })
        drawSkyline(c, baseY = HEIGHT.toFloat(), scale = 0.4f)

        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fun text(size: Float, color: Int, typeface: Typeface = Typeface.DEFAULT, align: Paint.Align = Paint.Align.LEFT, spacing: Float = 0f) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size; this.color = color; this.typeface = typeface; textAlign = align; letterSpacing = spacing
            }

        val left = 90f
        // Header: app name, then the user's name.
        c.drawText(labels.appName, left, 150f, text(40f, GOLD, bold, spacing = 0.25f))
        c.drawRect(left, 178f, left + 90f, 184f, Paint().apply { color = GOLD })
        if (!name.isNullOrBlank()) c.drawText(name.take(24), left, 260f, text(56f, CREAM, bold))

        // The big number.
        c.drawText(stats.collection.toString(), left - 8f, 520f, text(260f, CREAM, bold))
        c.drawText(labels.bigLabel, left, 590f, text(46f, CREAM_DIM))

        // Famous 50 progress bar.
        val barTop = 680f
        c.drawText(labels.famous, left, barTop, text(40f, CREAM, bold))
        c.drawText("${stats.famous50} / ${ProfileStats.FAMOUS_TOTAL}", w - left, barTop, text(40f, GOLD, bold, Paint.Align.RIGHT))
        val bar = RectF(left, barTop + 30f, w - left, barTop + 62f)
        c.drawRoundRect(bar, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TILE })
        val frac = (stats.famous50.toFloat() / ProfileStats.FAMOUS_TOTAL).coerceIn(0f, 1f)
        if (frac > 0f) {
            val fill = RectF(bar.left, bar.top, bar.left + maxOf(bar.height(), bar.width() * frac), bar.bottom)
            c.drawRoundRect(fill, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD })
        }

        // Three tiles.
        val tiles = listOf(
            stats.districtsComplete.toString() to labels.districts,
            stats.achievements.toString() to labels.achievements,
            stats.monthMosques.toString() to labels.thisMonth,
        )
        val gap = 30f
        val tileW = (w - 2 * left - 2 * gap) / 3
        val tileTop = 800f
        tiles.forEachIndexed { i, (value, label) ->
            val x = left + i * (tileW + gap)
            c.drawRoundRect(RectF(x, tileTop, x + tileW, tileTop + 220f), 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TILE })
            c.drawText(value, x + tileW / 2, tileTop + 120f, text(96f, CREAM, bold, Paint.Align.CENTER))
            drawFitted(c, label, x + tileW / 2, tileTop + 180f, tileW - 30f, text(32f, CREAM_DIM, align = Paint.Align.CENTER))
        }

        // Footer.
        c.drawText("✓ " + labels.verified, left, 1090f, text(34f, CREAM_DIM))
        c.drawText(labels.city + " · " + labels.date, left, 1138f, text(34f, CREAM_DIM))
        return bmp
    }

    /** Shrinks the text to fit [maxWidth]. */
    private fun drawFitted(c: Canvas, s: String, x: Float, y: Float, maxWidth: Float, paint: Paint) {
        while (paint.measureText(s) > maxWidth && paint.textSize > 18f) paint.textSize -= 1f
        c.drawText(s, x, y, paint)
    }

    /** A quiet silhouette of domes and minarets along the bottom edge. */
    private fun drawSkyline(c: Canvas, baseY: Float, scale: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SKYLINE }
        c.save()
        // Scale the silhouette around the bottom centre.
        c.scale(scale, scale, WIDTH / 2f, baseY)
        // (centre x, dome radius)
        val domes = listOf(120f to 70f, 330f to 120f, 560f to 170f, 790f to 110f, 980f to 80f)
        for ((x, r) in domes) {
            c.drawRect(x - r, baseY - r * 0.5f, x + r, baseY, paint)
            c.drawArc(RectF(x - r, baseY - r * 1.5f, x + r, baseY + r * 0.5f), 180f, 180f, true, paint)
            // little finial
            c.drawRect(x - 3f, baseY - r * 1.5f - 30f, x + 3f, baseY - r * 1.5f, paint)
        }
        // minarets: (x, height)
        for ((x, mh) in listOf(225f to 330f, 420f to 420f, 700f to 420f, 890f to 300f)) {
            c.drawRect(x - 12f, baseY - mh, x + 12f, baseY, paint)
            c.drawRect(x - 20f, baseY - mh * 0.7f, x + 20f, baseY - mh * 0.7f + 12f, paint)
            val cone = Path().apply {
                moveTo(x - 14f, baseY - mh); lineTo(x, baseY - mh - 70f); lineTo(x + 14f, baseY - mh); close()
            }
            c.drawPath(cone, paint)
        }
        c.restore()
    }

    /** Saves the card and opens the share sheet. */
    fun share(context: Context, bitmap: Bitmap, text: String) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "cami-defteri.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
