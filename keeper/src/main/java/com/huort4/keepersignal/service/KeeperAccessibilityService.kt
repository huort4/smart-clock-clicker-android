package com.huort4.keepersignal.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.huort4.keepersignal.Diagnostics
import com.huort4.keepersignal.detector.ScreenTextItem
import com.huort4.keepersignal.engine.KeeperEngine
import com.huort4.keepersignal.ui.SignalOverlay

/**
 * Reads window text (price, axis labels, Keeper screen) and draws the signal overlay.
 * It never performs gestures and never touches trade buttons.
 */
class KeeperAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: KeeperAccessibilityService? = null
            private set
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastScan = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Diagnostics.accessibilityConnected = true
        Diagnostics.log("Accessibility", "connected")
        mainHandler.post {
            try {
                SignalOverlay.attach(this)
            } catch (e: Exception) {
                Diagnostics.error("Overlay", "attach failed", e)
            }
        }
        scanActiveWindow()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val now = System.currentTimeMillis()
        if (now - lastScan < 1000) return
        lastScan = now
        val pkg = event?.packageName?.toString()
        scanActiveWindow(pkg)
    }

    private fun scanActiveWindow(packageName: String? = null) {
        try {
            val root = rootInActiveWindow ?: return
            val items = ArrayList<ScreenTextItem>()
            collectText(root, items, 0)
            val pkg = packageName ?: root.packageName?.toString()
            val metrics = resources.displayMetrics
            KeeperEngine.onScreenTexts(pkg, items, metrics.widthPixels, metrics.heightPixels)
        } catch (e: Exception) {
            Diagnostics.error("Accessibility", "text scan failed", e)
        }
    }

    private fun collectText(node: AccessibilityNodeInfo, out: ArrayList<ScreenTextItem>, depth: Int) {
        if (depth > 40 || out.size > 250) return
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            out.add(ScreenTextItem(text, rect.left, rect.top, rect.right, rect.bottom))
        }
        for (i in 0 until node.childCount) {
            val child = try {
                node.getChild(i)
            } catch (e: Exception) {
                null
            }
            if (child != null) collectText(child, out, depth + 1)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        Diagnostics.accessibilityConnected = false
        try {
            SignalOverlay.detach()
        } catch (e: Exception) {
            // ignored
        }
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun postOverlayRefresh() {
        mainHandler.post {
            try {
                SignalOverlay.refresh()
            } catch (e: Exception) {
                Diagnostics.error("Overlay", "refresh failed", e)
            }
        }
    }
}
