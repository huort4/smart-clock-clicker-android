package com.huort4.keepersignal

import android.util.Log

/** In-app event log and error state, shown on the main screen. */
object Diagnostics {
    private const val TAG = "KeeperSignal"
    private val lines = ArrayDeque<String>()

    @Volatile
    var accessibilityConnected: Boolean = false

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
        lines.addLast(line)
        while (lines.size > 16) lines.removeFirst()
    }

    @Synchronized
    fun recentLog(): String = lines.joinToString("\n")
}
