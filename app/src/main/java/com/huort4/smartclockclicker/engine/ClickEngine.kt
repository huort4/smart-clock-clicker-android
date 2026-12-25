package com.huort4.smartclockclicker.engine

import com.huort4.smartclockclicker.ClickerSettings
import com.huort4.smartclockclicker.detector.ClickPlan
import com.huort4.smartclockclicker.detector.ClockHandDetector
import com.huort4.smartclockclicker.detector.HandTracker
import com.huort4.smartclockclicker.detector.PixelSource
import com.huort4.smartclockclicker.detector.RectI
import com.huort4.smartclockclicker.service.ClockAccessibilityService
import kotlin.math.abs

/**
 * State machine that reads every screen frame, tracks the hand and taps Stop when the hand
 * reaches 12 o'clock. Also taps Start at the beginning of each round when autoStart is on.
 *
 * Round phases:
 *  WAITING  -> green Stop button is not visible. If autoStart: tap Start point.
 *  ARMED    -> green Stop button is visible. Track hand. Tap Stop near 12.
 *  COOLDOWN -> Stop was tapped. Wait until the green button disappears.
 */
object ClickEngine {
    private enum class Phase { WAITING, ARMED, COOLDOWN }

    /** Maximum allowed error when the click lands, in degrees. */
    const val TRIGGER_DEG = 5.0f
    /** The hand must travel this far in the round before a click is allowed (avoids clicking at round start). */
    private const val MIN_TRAVEL_DEG = 25.0
    private const val MIN_ACTIVE_MS = 250L
    private const val START_RETRY_MS = 900L
    private const val AFTER_STOP_WAIT_MS = 1500L

    @Volatile
    var settings: ClickerSettings = ClickerSettings()

    @Volatile
    var captureActive: Boolean = false

    const val OFF_TEXT = "کلیکر خاموش است"
    const val ON_TEXT = "کلیکر روشن شد — دکمه شناور ▶ را بزنید"

    @Volatile
    var powered: Boolean = true
        private set

    @Volatile
    var running: Boolean = false
        private set

    @Volatile
    var statusText: String = "آماده — دکمه شناور را بزنید"
        private set

    @Volatile
    var lastPlanText: String = ""
        private set

    @Volatile
    private var accessibility: ClockAccessibilityService? = null

    private val tracker = HandTracker()
    private var phase = Phase.WAITING
    private var lastStartTap = 0L
    private var lastStopTap = 0L
    private var activeSince = 0L
    private var travelDeg = 0.0
    private var prevAngle: Float? = null
    private var lastAngle: Float = Float.NaN
    private var lastSpeed: Float = 0f
    private var lastUiPost = 0L
    private var lastUiText = ""
    private var lastStopAngle: Float = Float.NaN

    fun attachAccessibility(service: ClockAccessibilityService) {
        accessibility = service
        service.postOverlayRefresh()
    }

    fun detachAccessibility(service: ClockAccessibilityService) {
        if (accessibility === service) accessibility = null
    }

    fun setRunning(value: Boolean) {
        if (value && !powered) {
            statusText = OFF_TEXT
            postStatus(true)
            return
        }
        running = value
        resetRound()
        phase = Phase.WAITING
        statusText = if (value) {
            if (lastStopAngle.isNaN()) "در حال اجرا…" else "در حال اجرا… (کلیک قبلی: ${"%.1f".format(lastStopAngle)}°)"
        } else {
            "متوقف شد"
        }
        postStatus(true)
    }

    /** Toggles the running state; returns true when the clicker is now running. */
    fun toggleRunning(): Boolean {
        setRunning(!running)
        return running
    }

    /** Turns the clicker fully off: stops the current round and blocks every frame and tap. */
    fun shutdown() {
        powered = false
        running = false
        phase = Phase.WAITING
        resetRound()
        statusText = OFF_TEXT
        postStatus(true)
    }

    /** Turns the clicker back on. It stays idle until the user presses the floating button. */
    fun powerOn() {
        powered = true
        running = false
        phase = Phase.WAITING
        resetRound()
        statusText = ON_TEXT
        postStatus(true)
    }

    fun resetRound() {
        tracker.reset()
        prevAngle = null
        travelDeg = 0.0
        lastAngle = Float.NaN
        lastSpeed = 0f
    }

    fun refreshStatusNow() {
        postStatus(true)
    }

    /** Called from the capture thread for each new screen frame. */
    fun onFrame(nowMs: Long, pixels: PixelSource) {
        val s = settings
        if (!captureActive || !running || !s.enabled || !powered) return

        val green = isGreenAt(pixels, s.stopX, s.stopY)

        when (phase) {
            Phase.WAITING -> {
                if (green) {
                    resetRound()
                    phase = Phase.ARMED
                    activeSince = nowMs
                    statusText = "دور فعال است — ردیابی عقربه"
                    postStatus(true)
                } else if (s.autoStart && s.startX > 0 && s.startY > 0 &&
                    nowMs - lastStopTap > AFTER_STOP_WAIT_MS && nowMs - lastStartTap > START_RETRY_MS
                ) {
                    lastStartTap = nowMs
                    accessibility?.tap(s.startX.toFloat(), s.startY.toFloat())
                    statusText = "زدن دکمه Start…"
                    postStatus(true)
                } else if (!s.autoStart) {
                    setStatusIfChanged("منتظر دکمه سبز Stop…")
                }
            }

            Phase.ARMED -> {
                if (!green) {
                    phase = Phase.WAITING
                    resetRound()
                    statusText = "منتظر دور جدید…"
                    postStatus(true)
                    return
                }
                val clip = RectI(s.regionX, s.regionY, s.regionW, s.regionH)
                val det = ClockHandDetector.detect(
                    source = pixels,
                    centerX = s.centerX.toFloat(),
                    centerY = s.centerY.toFloat(),
                    radius = s.radius.toFloat(),
                    params = ClockHandDetector.Params(whiteHand = !s.darkHand),
                    clip = if (clip.w > 0 && clip.h > 0) clip else null
                )
                if (det == null) {
                    if (nowMs - activeSince > 300) tracker.reset()
                    setStatusIfChanged("عقربه پیدا نشد — رنگ عقربه یا مرکز/شعاع را بررسی کنید")
                    return
                }

                prevAngle?.let { travelDeg += abs(minDelta(it, det.angleDeg)) }
                prevAngle = det.angleDeg
                tracker.add(nowMs, det.angleDeg)
                lastAngle = det.angleDeg
                lastSpeed = tracker.fit()?.omegaDegPerSec?.toFloat() ?: 0f

                if (travelDeg >= MIN_TRAVEL_DEG && nowMs - activeSince >= MIN_ACTIVE_MS) {
                    val plan: ClickPlan? = tracker.planClick(nowMs, s.leadMs.toFloat(), TRIGGER_DEG)
                    if (plan != null && plan.shouldClick) {
                        accessibility?.tap(s.stopX.toFloat(), s.stopY.toFloat())
                        lastStopTap = nowMs
                        lastStopAngle = plan.angleAtEffect
                        phase = Phase.COOLDOWN
                        tracker.reset()
                        statusText = "کلیک Stop — زاویه ${"%.1f".format(plan.angleAtEffect)}°"
                        postStatus(true)
                        return
                    }
                }
                updateTrackingStatus(nowMs, det.angleDeg)
            }

            Phase.COOLDOWN -> {
                if (!green) {
                    phase = Phase.WAITING
                    resetRound()
                    statusText = "منتظر دور جدید…"
                    postStatus(true)
                }
            }
        }
    }

    private fun updateTrackingStatus(nowMs: Long, angle: Float) {
        if (nowMs - lastUiPost < 100L) return
        val dist = ClockHandDetector.distanceToTwelve(angle)
        val next = "زاویه ${angle.toInt()}° | فاصله تا ۱۲ ${"%.0f".format(dist)}° | سرعت ${lastSpeed.toInt()}°/s"
        if (next != statusText) {
            statusText = next
            postStatus(false)
        }
    }

    private fun setStatusIfChanged(text: String) {
        if (statusText != text) {
            statusText = text
            postStatus(false)
        }
    }

    private fun postStatus(force: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastUiPost < 100L && statusText == lastUiText) return
        lastUiPost = now
        lastUiText = statusText
        accessibility?.postOverlayRefresh()
    }

    private fun minDelta(a: Float, b: Float): Float = ((b - a + 540f) % 360f) - 180f

    /** True when the pixel at the Stop button point is green (the green Stop button). */
    fun isGreenAt(pixels: PixelSource, x: Int, y: Int): Boolean {
        if (x <= 0 || y <= 0) return false
        var r = 0
        var g = 0
        var b = 0
        var n = 0
        for (dy in -2..2) {
            for (dx in -2..2) {
                val argb = pixels.argb(x + dx, y + dy)
                if ((argb ushr 24) < 128) continue
                r += (argb ushr 16) and 0xFF
                g += (argb ushr 8) and 0xFF
                b += argb and 0xFF
                n++
            }
        }
        if (n == 0) return false
        r /= n
        g /= n
        b /= n
        return g >= 100 && g - r >= 35 && g - b >= 25
    }
}
