package com.huort4.smartclockclicker.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import com.huort4.smartclockclicker.ClickerSettings

/**
 * Full-screen, non-touchable overlay that draws the clock circle, its center and the
 * Stop/Start points, so Kaya can check the calibration visually.
 */
class MarkerView(context: Context) : View(context) {
    private var settings: ClickerSettings = ClickerSettings()
    private val density = resources.displayMetrics.density

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.rgb(255, 152, 0)
    }
    private val regionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.argb(180, 255, 235, 59)
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.rgb(255, 152, 0)
    }
    private val stopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.rgb(67, 160, 71)
    }
    private val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        color = Color.rgb(30, 136, 229)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * density
        color = Color.WHITE
        strokeWidth = 3f * density
        style = Paint.Style.FILL_AND_STROKE
        setShadowLayer(2f * density, 0f, 0f, Color.BLACK)
    }

    fun updateSettings(s: ClickerSettings) {
        settings = s
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = settings
        val cx = s.centerX.toFloat()
        val cy = s.centerY.toFloat()
        val r = s.radius.toFloat()

        if (s.regionW > 0 && s.regionH > 0) {
            canvas.drawRect(s.regionX.toFloat(), s.regionY.toFloat(),
                (s.regionX + s.regionW).toFloat(), (s.regionY + s.regionH).toFloat(), regionPaint)
        }
        if (r > 0f) {
            canvas.drawCircle(cx, cy, r, circlePaint)
            // Inner ring that the detector actually scans.
            canvas.drawCircle(cx, cy, r * 0.32f, circlePaint)
            canvas.drawCircle(cx, cy, r * 0.74f, circlePaint)
            val c = 14f * density
            canvas.drawLine(cx - c, cy, cx + c, cy, centerPaint)
            canvas.drawLine(cx, cy - c, cx, cy + c, centerPaint)
            canvas.drawText("مرکز", cx + c, cy - c, textPaint)
        }
        if (s.stopX > 0 && s.stopY > 0) {
            drawPoint(canvas, s.stopX.toFloat(), s.stopY.toFloat(), stopPaint, "Stop")
        }
        if (s.startX > 0 && s.startY > 0) {
            drawPoint(canvas, s.startX.toFloat(), s.startY.toFloat(), startPaint, "Start")
        }
    }

    private fun drawPoint(canvas: Canvas, x: Float, y: Float, paint: Paint, label: String) {
        val rr = 16f * density
        canvas.drawCircle(x, y, rr, paint)
        canvas.drawLine(x - rr * 1.6f, y, x + rr * 1.6f, y, paint)
        canvas.drawLine(x, y - rr * 1.6f, x, y + rr * 1.6f, paint)
        canvas.drawText("$label (${x.toInt()}, ${y.toInt()})", x + rr * 1.8f, y - rr, textPaint)
    }
}
