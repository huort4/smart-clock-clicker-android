package com.huort4.smartclockclicker

import android.util.Log

/**
 * In-app diagnostics. The services write their state and last errors here, and MainActivity
 * shows them so the user can see where the clicker is stuck. Everything also goes to logcat
 * with the tag "SmartClock".
 */
object Diagnostics {
    private const val TAG = "SmartClock"
    private val lines = mutableListOf<String>()

    @Volatile
    var accessibilityConnected: Boolean = false

    @Volatile
    var overlayError: String? = null

    @Volatile
    var captureError: String? = null

    @Volatile
    var lastError: String? = null

    @Volatile
    var framesSeen: Long = 0L

    @Synchronized
    fun log(tag: String, message: String) {
        Log.d(TAG, "$tag: $message")
        add("$tag: $message")
    }

    @Synchronized
    fun error(tag: String, message: String, e: Throwable? = null) {
        val text = if (e == null) message else "$message (${e.javaClass.simpleName}: ${e.message})"
        Log.e(TAG, "$tag: $text", e)
        lastError = "$tag: $text"
        add("$tag: $text")
    }

    private fun add(line: String) {
        lines.add(line)
        while (lines.size > 10) lines.removeAt(0)
    }

    @Synchronized
    fun recentLog(): String = lines.joinToString("\n")
}
