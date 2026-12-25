package com.huort4.smartclockclicker.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.huort4.smartclockclicker.Diagnostics
import com.huort4.smartclockclicker.FEEDBACK_TEST_BUTTON_WORKS
import com.huort4.smartclockclicker.R
import com.huort4.smartclockclicker.floatingCloseFeedback
import com.huort4.smartclockclicker.floatingToggleFeedback
import com.huort4.smartclockclicker.engine.ClickEngine
import com.huort4.smartclockclicker.service.ClockAccessibilityService
import com.huort4.smartclockclicker.service.ScreenCaptureService
import kotlin.math.abs

/**
 * Floating overlay: a draggable round button that starts and stops the clicker, a status line,
 * and optional calibration markers.
 *
 * With a connected accessibility service the windows use TYPE_ACCESSIBILITY_OVERLAY, so no
 * "display over other apps" permission is needed. If that fails on some phones, or when the
 * overlay is shown as a test from MainActivity, it falls back to TYPE_APPLICATION_OVERLAY
 * (needs the "display over other apps" permission). Errors are stored in [Diagnostics] and
 * shown in the app, instead of being dropped silently.
 */
class OverlayController private constructor(
    private val context: Context,
    private val accessibility: ClockAccessibilityService?,
    private val testMode: Boolean
) {
    companion object {
        private var serviceOverlay: OverlayController? = null
        private var testOverlay: OverlayController? = null

        /** Called by the accessibility service when it connects. */
        fun attachService(service: ClockAccessibilityService) {
            serviceOverlay?.dispose()
            serviceOverlay = OverlayController(service, service, testMode = false).also { it.show() }
        }

        fun detachService() {
            serviceOverlay?.dispose()
            serviceOverlay = null
        }

        /** Removes the floating window after the clicker is turned off. */
        fun hideService() {
            serviceOverlay?.dispose()
            serviceOverlay = null
        }

        /** Shows the floating window again after the clicker is turned on. */
        fun showServiceIfConnected() {
            if (!ClickEngine.powered) return
            val service = ClockAccessibilityService.instance ?: return
            if (serviceOverlay == null) {
                attachService(service)
            } else {
                serviceOverlay?.refresh()
            }
        }

        fun refreshService() {
            serviceOverlay?.refresh()
        }

        /**
         * Shows a temporary floating button above all apps to test drawing.
         * Returns true when the button is on screen. Needs the overlay permission.
         */
        fun showTest(context: Context): Boolean {
            testOverlay?.dispose()
            val c = OverlayController(context.applicationContext, null, testMode = true)
            testOverlay = c
            if (!c.show()) {
                testOverlay = null
                return false
            }
            c.refresh()
            Diagnostics.log("Overlay", "test button shown")
            Handler(Looper.getMainLooper()).postDelayed({
                if (testOverlay === c) {
                    c.dispose()
                    testOverlay = null
                }
            }, 20_000L)
            return true
        }
    }

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density

    private var windowType: Int =
        if (accessibility != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private var panel: LinearLayout? = null
    private var button: TextView? = null
    private var status: TextView? = null
    private var markerView: MarkerView? = null
    private var markerParams: WindowManager.LayoutParams? = null

    private var touchStartX = 0
    private var touchStartY = 0
    private var viewStartX = 0
    private var viewStartY = 0
    private var dragging = false

    /** Add the windows. Returns true when the button panel is on screen. */
    fun show(): Boolean {
        disposeWindows()
        Diagnostics.overlayError = null

        if (accessibility == null) {
            if (!Settings.canDrawOverlays(context)) {
                Diagnostics.overlayError = "اجازه «نمایش روی برنامه‌های دیگر» داده نشده"
                Diagnostics.log("Overlay", "overlay permission missing")
                return false
            }
            val errors = StringBuilder()
            if (tryAddWindows(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, errors)) return true
            return fail(errors)
        }

        val errors = StringBuilder()
        if (tryAddWindows(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, errors)) return true

        // Some phones block accessibility overlay windows. Fall back to the classic app overlay.
        if (Settings.canDrawOverlays(context)) {
            Diagnostics.log("Overlay", "accessibility overlay failed, retry with app overlay")
            disposeWindows()
            val fallbackErrors = StringBuilder()
            if (tryAddWindows(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, fallbackErrors)) return true
            errors.append(" | ").append(fallbackErrors)
        }
        return fail(errors)
    }

    private fun fail(errors: StringBuilder): Boolean {
        Diagnostics.overlayError = errors.toString().ifEmpty { "پنجره شناور اضافه نشد" }
        Diagnostics.log("Overlay", "failed: ${Diagnostics.overlayError}")
        return false
    }

    private fun tryAddWindows(type: Int, errors: StringBuilder): Boolean {
        windowType = type
        addMarkerWindow(errors)
        addPanelWindow(errors)
        val ok = panel != null
        if (ok) {
            Diagnostics.log("Overlay", "button shown (type=$type)")
        } else {
            // Do not leave a half-added marker window behind when the button failed.
            disposeWindows()
            if (errors.isEmpty()) {
                errors.append("پنجره شناور اضافه نشد")
            }
        }
        return ok
    }

    private fun addPanelWindow(errors: StringBuilder) {
        try {
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }

            val statusTv = TextView(context).apply {
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(10, 4, 10, 4)
                background = GradientDrawable().apply {
                    setColor(Color.argb(190, 0, 0, 0))
                    cornerRadius = 8f * density
                }
                maxWidth = (230 * density).toInt()
                if (testMode) {
                    text = "تست دکمه شناور — برای بستن بزنید"
                    visibility = View.VISIBLE
                }
            }
            root.addView(statusTv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (6 * density).toInt() })

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val size = (58 * density).toInt()
            val btn = TextView(context).apply {
                gravity = Gravity.CENTER
                textSize = 22f
                setTextColor(Color.WHITE)
                text = if (testMode) "✔" else "▶"
                setBackgroundResource(R.drawable.bg_btn_start)
            }
            row.addView(btn, LinearLayout.LayoutParams(size, size))

            val closeSize = (36 * density).toInt()
            val closeBtn = TextView(context).apply {
                gravity = Gravity.CENTER
                textSize = 16f
                setTextColor(Color.WHITE)
                text = "✕"
                contentDescription = "خاموش کردن"
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(230, 198, 40, 40))
                    setStroke((2 * density).toInt(), Color.WHITE)
                }
            }
            row.addView(closeBtn, LinearLayout.LayoutParams(closeSize, closeSize).apply {
                marginStart = (6 * density).toInt()
            })
            closeBtn.setOnClickListener {
                if (testMode) {
                    Diagnostics.log("Overlay", "test close tapped")
                    toast(context, "دکمه ✕ زده شد: پنجره تست بسته شد")
                    testOverlay?.dispose()
                    testOverlay = null
                } else {
                    Diagnostics.log("Overlay", "floating close tapped")
                    try {
                        com.huort4.smartclockclicker.Power.shutdown(context)
                    } catch (e: Exception) {
                        Diagnostics.error("Overlay", "close button failed", e)
                    }
                    toast(context, floatingCloseFeedback().text)
                }
            }
            root.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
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
                                Diagnostics.error("Overlay", "move failed", e)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragging) {
                            if (testMode) {
                                Diagnostics.log("Overlay", "test button tapped")
                                toast(context, FEEDBACK_TEST_BUTTON_WORKS)
                                testOverlay?.dispose()
                                testOverlay = null
                            } else {
                                val nowRunning = ClickEngine.toggleRunning()
                                Diagnostics.log("Overlay", "floating button tapped, running=$nowRunning")
                                refresh()
                                toast(context, floatingToggleFeedback(ClickEngine.powered, nowRunning).text)
                            }
                        }
                        true
                    }
                    else -> false
                }
            })

            wm.addView(root, params)
            // Assign only after addView succeeded, so a rejected window is never reported as shown.
            panel = root
            button = btn
            status = statusTv
        } catch (e: Exception) {
            errors.append("پنل: ${e.javaClass.simpleName} ${e.message}; ")
            Diagnostics.error("Overlay", "add panel view failed", e)
        }
    }

    private fun addMarkerWindow(errors: StringBuilder) {
        try {
            val mv = MarkerView(context)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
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
            wm.addView(mv, params)
            markerView = mv
            markerParams = params
        } catch (e: Exception) {
            // The button panel is more important than the markers; keep going.
            errors.append("نشانگر: ${e.javaClass.simpleName} ${e.message}; ")
            Diagnostics.error("Overlay", "add marker view failed", e)
        }
    }

    /** Update button text/color, status line and markers from the current settings and state. */
    fun refresh() {
        if (testMode) {
            button?.let {
                it.text = "✔"
                it.setBackgroundResource(R.drawable.bg_btn_start)
            }
            status?.let {
                it.text = "تست دکمه شناور — برای بستن بزنید"
                it.visibility = View.VISIBLE
            }
            return
        }
        if (!ClickEngine.powered) {
            panel?.visibility = View.GONE
            markerView?.visibility = View.GONE
            return
        }
        panel?.visibility = View.VISIBLE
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
            val want = if (s.showMarkers && ClickEngine.powered) View.VISIBLE else View.GONE
            if (it.visibility != want) {
                it.visibility = want
                if (want == View.VISIBLE && panel != null) {
                    // Re-add so the markers stay below the floating button.
                    try {
                        wm.removeView(it)
                        wm.addView(it, markerParams)
                    } catch (e: Exception) {
                        Diagnostics.error("Overlay", "marker re-add failed", e)
                    }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun dispose() {
        disposeWindows()
    }

    private fun disposeWindows() {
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
        markerParams = null
    }

    private fun toast(context: Context, text: String) {
        try {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Diagnostics.error("Overlay", "toast failed", e)
        }
    }
}
