package com.huort4.keepersignal.ui

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.huort4.keepersignal.Diagnostics
import com.huort4.keepersignal.engine.KeeperEngine
import com.huort4.keepersignal.service.KeeperAccessibilityService
import kotlin.math.abs

/** A small draggable card that shows the current signal above Keeper. No trade controls. */
object SignalOverlay {
    private var panel: LinearLayout? = null
    private var titleView: TextView? = null
    private var signalView: TextView? = null
    private var statusView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var wm: WindowManager? = null

    fun attach(service: KeeperAccessibilityService) {
        detach()
        wm = service.getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager
        val density = service.resources.displayMetrics.density
        val manager = wm ?: return
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(225, 15, 20, 28))
                cornerRadius = 14f * density
                setStroke((1 * density).toInt(), Color.argb(200, 55, 70, 90))
            }
            elevation = 8f * density
        }
        val title = TextView(service).apply {
            text = "Keeper Signal • فقط سیگنال"
            textSize = 11f
            setTextColor(Color.parseColor("#8AB4F8"))
        }
        val signal = TextView(service).apply {
            text = KeeperEngine.signalText
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(0, (5 * density).toInt(), 0, (4 * density).toInt())
            maxWidth = (250 * density).toInt()
        }
        val status = TextView(service).apply {
            text = ""
            textSize = 10f
            setTextColor(Color.parseColor("#AAB4C0"))
            maxWidth = (250 * density).toInt()
        }
        val close = TextView(service).apply {
            text = "✕"
            textSize = 12f
            setTextColor(Color.parseColor("#CCCCCC"))
            setPadding((6 * density).toInt(), 0, (6 * density).toInt(), 0)
            gravity = Gravity.CENTER
        }
        val header = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(close, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(header)
        root.addView(signal)
        root.addView(status)

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (10 * density).toInt()
            y = (110 * density).toInt()
        }

        var startX = 0
        var startY = 0
        var viewX = 0
        var viewY = 0
        var dragging = false
        root.setOnTouchListener { v: View, event: MotionEvent ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX.toInt()
                    startY = event.rawY.toInt()
                    viewX = layoutParams.x
                    viewY = layoutParams.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX.toInt() - startX
                    val dy = event.rawY.toInt() - startY
                    if (abs(dx) > 10 || abs(dy) > 10) dragging = true
                    if (dragging) {
                        layoutParams.x = viewX + dx
                        layoutParams.y = viewY + dy
                        try {
                            manager.updateViewLayout(v, layoutParams)
                        } catch (e: Exception) {
                            // ignored
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> true
                else -> false
            }
        }
        close.setOnClickListener { root.visibility = View.GONE }

        try {
            manager.addView(root, layoutParams)
            panel = root
            titleView = title
            signalView = signal
            statusView = status
            params = layoutParams
            Diagnostics.log("Overlay", "signal overlay shown")
            refresh()
        } catch (e: Exception) {
            Diagnostics.error("Overlay", "accessibility overlay failed", e)
            if (Settings.canDrawOverlays(service)) {
                layoutParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                try {
                    manager.addView(root, layoutParams)
                    panel = root
                    titleView = title
                    signalView = signal
                    statusView = status
                    params = layoutParams
                    refresh()
                } catch (e2: Exception) {
                    Diagnostics.error("Overlay", "app overlay failed", e2)
                }
            }
        }
    }

    fun refresh() {
        val signal = signalView ?: return
        signal.text = KeeperEngine.signalText
        statusView?.text = KeeperEngine.statusText + if (KeeperEngine.detailText.isBlank()) "" else "\n" + KeeperEngine.detailText
        titleView?.text = when {
            !KeeperEngine.running -> "Keeper Signal • متوقف"
            KeeperEngine.lastSignal != null -> "Keeper Signal • سیگنال فعال"
            else -> "Keeper Signal • بررسی نمودار"
        }
    }

    fun detach() {
        val manager = wm
        val view = panel
        try {
            if (manager != null && view != null) manager.removeView(view)
        } catch (e: Exception) {
            // ignored
        }
        panel = null
        titleView = null
        signalView = null
        statusView = null
        params = null
        wm = null
    }
}
