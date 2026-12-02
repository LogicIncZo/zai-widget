package `in`.cashlessconsumer.zaiwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Horizontal quota bar: rounded track with a colour-coded fill, drawn as a bitmap for RemoteViews. */
object Bar {
    private const val TRACK = 0xFF21262D.toInt()

    fun draw(pct: Int, widthPx: Int = 512, heightPx: Int = 40): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val radius = heightPx / 2f

        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TRACK }
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, track)

        val filled = pct.coerceIn(0, 100)
        if (filled > 0) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Gauge.colorFor(filled) }
            val w = (widthPx * filled / 100f).coerceAtLeast(heightPx.toFloat())
            canvas.drawRoundRect(RectF(0f, 0f, w, heightPx.toFloat()), radius, radius, fill)
        }
        return bmp
    }
}
