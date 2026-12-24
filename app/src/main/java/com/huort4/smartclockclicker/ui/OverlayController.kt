package com.huort4.smartclockclicker.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.huort4.smartclockclicker.R
import com.huort4.smartclockclicker.engine.ClickEngine
import com.huort4.smartclockclicker.service.ClockAccessibilityService
import com.huort4.smartclockclicker.service.ScreenCaptureService
import kotlin.math.abs

/**
 * Floating overlay (drawn by the accessibility service, so no "draw over apps" permission is
 * needed): a draggable round button that starts and stops the clicker, a status line,
 * and optional calibration markers.
 */
class OverlayController(private val service: ClockAccessibilityService) {
    companion object {
        private var current: OverlayController? = null

        fun hide(service: ClockAccessibilityService) {
            current?.dispose()
            current = null
        }
    }

    private val wm = service.getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager
    private val density = service.resources.displayMetrics.density

    private var panel: LinearLayout? = null
    private var button: TextView? = null
    private var status: TextView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var markerView: MarkerView? = null
    private var markerParams: WindowManager.LayoutParams? = null

    private var touchStartX = 0
    private var touchStartY = 0
    private var viewStartX = 0
    private var viewStartY = 0
    private var dragging = false

    private fun overlayType(): Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    fun show() {
        dispose()
        current = this
        try {
            addMarkerWindow()
            addPanelWindow()
        } catch (e: Exception) {
            // Overlay could not be added. Nothing else to do in this service.
        }
        refresh()
    }

    private fun addPanelWindow() {
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val statusTv = TextView(service).apply {
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(10, 4, 10, 4)
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 0, 0, 0))
                cornerRadius = 8f * density
            }
            maxWidth = (230 * density).toInt()
        }
        root.addView(statusTv, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (6 * density).toInt() })

        val size = (58 * density).toInt()
        val btn = TextView(service).apply {
            gravity = Gravity.CENTER
            textSize = 22f
            setTextColor(Color.WHITE)
            text = "▶"
            setBackgroundResource(R.drawable.bg_btn_start)
        }
        root.addView(btn, LinearLayout.LayoutParams(size, size))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (12 * density).toInt()
            y = (300 * density).toInt()
        }

        root.setOnTouchListener(View.OnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = event.rawX.toInt()
                    touchStartY = event.rawY.toInt()
                    viewStartX = params.x
                    viewStartY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX.toInt() - touchStartX
                    val dy = event.rawY.toInt() - touchStartY
                    if (abs(dx) > 12 || abs(dy) > 12) dragging = true
                    if (dragging) {
                        params.x = viewStartX + dx
                        params.y = viewStartY + dy
                        try {
                            wm.updateViewLayout(v, params)
                        } catch (e: Exception) {
                            // ignored
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        ClickEngine.setRunning(!ClickEngine.running)
                        refresh()
                    }
                    true
                }
                else -> false
            }
        })

        panel = root
        button = btn
        status = statusTv
        panelParams = params
        wm.addView(root, params)
    }

    private fun addMarkerWindow() {
        val mv = MarkerView(service)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        mv.visibility = View.GONE
        markerView = mv
        markerParams = params
        wm.addView(mv, params)
    }

    /** Update button text/color, status line and markers from the current settings and state. */
    fun refresh() {
        val s = ClickEngine.settings
        val running = ClickEngine.running
        button?.let {
            it.text = if (running) "■" else "▶"
            it.setBackgroundResource(if (running) R.drawable.bg_btn_stop else R.drawable.bg_btn_start)
        }
        status?.let {
            val capture = if (ScreenCaptureService.isRunning) "" else "⚠ ضبط صفحه فعال نیست\n"
            val enabled = if (s.enabled) "" else "⚠ کلیکر خاموش است\n"
            it.text = capture + enabled + ClickEngine.statusText
            it.visibility = if (capture.isEmpty() && enabled.isEmpty() && ClickEngine.statusText.isBlank()) View.GONE else View.VISIBLE
        }
        markerView?.let {
            it.updateSettings(s)
            val want = if (s.showMarkers) View.VISIBLE else View.GONE
            if (it.visibility != want) {
                it.visibility = want
                if (want == View.VISIBLE && panel != null) {
                    // Re-add so the markers stay below the floating button.
                    try {
                        wm.removeView(it)
                        wm.addView(it, markerParams)
                    } catch (e: Exception) {
                        // ignored
                    }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun dispose() {
        try {
            panel?.let { wm.removeView(it) }
        } catch (e: Exception) {
            // ignored
        }
        try {
            markerView?.let { wm.removeView(it) }
        } catch (e: Exception) {
            // ignored
        }
        panel = null
        button = null
        status = null
        markerView = null
    }
}
