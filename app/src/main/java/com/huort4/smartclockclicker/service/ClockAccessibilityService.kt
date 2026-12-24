package com.huort4.smartclockclicker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.huort4.smartclockclicker.engine.ClickEngine
import com.huort4.smartclockclicker.ui.OverlayController

/**
 * Accessibility service: draws the floating overlay button and sends tap gestures.
 */
class ClockAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: ClockAccessibilityService? = null
            private set
    }

    private var overlay: OverlayController? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlay = OverlayController(this).also { it.show() }
        ClickEngine.attachAccessibility(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        OverlayController.hide(this)
        overlay = null
        ClickEngine.detachAccessibility(this)
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Taps the screen at screen coordinates (x, y). Safe to call from any thread. */
    fun tap(x: Float, y: Float): Boolean {
        if (x <= 0f || y <= 0f) return false
        return try {
            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 48L))
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            false
        }
    }

    /** Refresh the overlay button and status text on the main thread. */
    fun postOverlayRefresh() {
        mainHandler.post {
            overlay?.refresh()
        }
    }
}
