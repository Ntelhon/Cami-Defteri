package com.camidefteri.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the Play Store icon and feature graphic into store/ when run with
 * -DstoreDir=<path>; does nothing in normal test runs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class StoreGraphicsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val outDir: String? = System.getProperty("storeDir")

    private fun save(bmp: Bitmap, name: String) {
        File(outDir!!, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun drawIcon(c: Canvas, x: Int, y: Int, size: Int, zoom: Float = 1f) {
        // Adaptive icon: the foreground is designed on a 108dp canvas with a 72dp safe zone.
        c.save(); c.clipRect(x, y, x + size, y + size)
        c.drawRect(x.toFloat(), y.toFloat(), (x + size).toFloat(), (y + size).toFloat(),
            Paint().apply { color = ContextCompat.getColor(context, R.color.ic_launcher_background) })
        ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)!!.apply {
            val grow = ((zoom - 1f) * size / 2).toInt()
            setBounds(x - grow, y - grow, x + size + grow, y + size + grow)
            draw(c)
        }
        c.restore()
    }

    @Test
    fun renderStoreGraphics() {
        if (outDir == null) return
        val icon = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        drawIcon(Canvas(icon), 0, 0, 512, zoom = 1.3f)
        save(icon, "icon-512.png")

        val fg = Bitmap.createBitmap(1024, 500, Bitmap.Config.ARGB_8888)
        val c = Canvas(fg)
        c.drawRect(0f, 0f, 1024f, 500f, Paint().apply {
            shader = LinearGradient(0f, 0f, 1024f, 500f, 0xFF0F5C55.toInt(), 0xFF08332F.toInt(), Shader.TileMode.CLAMP)
        })
        // Icon tile with rounded corners.
        val tile = Bitmap.createBitmap(260, 260, Bitmap.Config.ARGB_8888)
        drawIcon(Canvas(tile), 0, 0, 260)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.BitmapShader(tile, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        c.save(); c.translate(90f, 120f); c.drawRoundRect(0f, 0f, 260f, 260f, 56f, 56f, p); c.restore()
        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        c.drawText("Cami Defteri", 400f, 235f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 84f; color = 0xFFFBF8F1.toInt(); typeface = bold })
        c.drawText("İstanbul'un camilerini keşfet,", 404f, 305f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 38f; color = 0xCCFBF8F1.toInt() })
        c.drawText("defterini doldur.", 404f, 353f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 38f; color = 0xCCFBF8F1.toInt() })
        c.drawRect(404f, 260f - 2f, 404f + 80f, 262f, Paint().apply { color = 0xFFC9A227.toInt() })
        save(fg, "feature-graphic-1024x500.png")
    }
}
