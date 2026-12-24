package com.huort4.smartclockclicker

import android.content.Context
import android.content.Intent
import com.huort4.smartclockclicker.engine.ClickEngine
import com.huort4.smartclockclicker.service.ScreenCaptureService
import com.huort4.smartclockclicker.ui.OverlayController

/**
 * Turns the clicker completely off or back on. Used by the main screen button and by the
 * close (✕) button in the floating window.
 */
object Power {
    /** Turns the clicker off: stops the round, stops screen capture and removes the floating window. */
    fun shutdown(context: Context) {
        ClickEngine.shutdown()
        try {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
        } catch (e: Exception) {
            Diagnostics.error("Power", "stop capture service failed", e)
        }
        Diagnostics.framesSeen = 0L
        OverlayController.hideService()
        Diagnostics.log("Power", "clicker turned off")
    }

    /** Turns the clicker back on and shows the floating button again if accessibility is connected. */
    fun turnOn() {
        ClickEngine.powerOn()
        OverlayController.showServiceIfConnected()
        Diagnostics.log("Power", "clicker turned on")
    }
}
