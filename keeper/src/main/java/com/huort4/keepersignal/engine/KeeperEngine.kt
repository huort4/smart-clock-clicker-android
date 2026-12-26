package com.huort4.keepersignal.engine

import com.huort4.keepersignal.Diagnostics
import com.huort4.keepersignal.detector.CandleDetector
import com.huort4.keepersignal.detector.CandleTracker
import com.huort4.keepersignal.detector.ChartSnapshot
import com.huort4.keepersignal.detector.DetectedCandle
import com.huort4.keepersignal.detector.KeeperText
import com.huort4.keepersignal.detector.PixelSource
import com.huort4.keepersignal.detector.PriceAxis
import com.huort4.keepersignal.detector.PriceFormat
import com.huort4.keepersignal.detector.ScreenTextItem
import com.huort4.keepersignal.service.KeeperAccessibilityService
import com.huort4.keepersignal.strategy.CandlePoint
import com.huort4.keepersignal.strategy.Direction
import com.huort4.keepersignal.strategy.Signal
import com.huort4.keepersignal.strategy.SignalEngine

/**
 * Reads every screen frame, detects the candle chart and runs the phase-1 signal strategy.
 * It never taps or trades. All output is shown on screen and in the notification/overlay.
 */
object KeeperEngine {
    private const val MIN_FRAME_GAP_MS = 600L

    @Volatile
    var running: Boolean = false

    @Volatile
    var keeperVisible: Boolean = false

    @Volatile
    var chartFound: Boolean = false

    @Volatile
    var currentPrice: Double? = null

    @Volatile
    var candleCount: Int = 0

    @Volatile
    var closedCandleCount: Int = 0

    @Volatile
    var statusText: String = "آماده"

    @Volatile
    var signalText: String = "سیگنالی نیست"

    @Volatile
    var detailText: String = ""

    @Volatile
    var lastSignal: Signal? = null

    @Volatile
    var signalVersion: Long = 0L

    @Volatile
    var priceKnown: Boolean = false

    private var engine = SignalEngine()
    private var tracker = CandleTracker()
    private var axis: PriceAxis? = null
    private var lastFrameAt = 0L
    private var lastChartLog = 0L
    private var lastKeeperTextUpdate = 0L

    fun setActive(value: Boolean) {
        running = value
        statusText = if (value) "در حال بررسی نمودار" else "متوقف شد"
        Diagnostics.log("Engine", if (value) "started" else "stopped")
        postOverlay()
    }

    fun reset() {
        engine.reset()
        tracker.reset()
        axis = null
        currentPrice = null
        lastSignal = null
        signalText = "سیگنالی نیست"
        detailText = ""
        candleCount = 0
        closedCandleCount = 0
        chartFound = false
        priceKnown = false
        lastFrameAt = 0L
        statusText = "آماده"
        signalVersion++
        postOverlay()
    }

    /** Called by the accessibility service with the text of the active window. */
    fun onScreenTexts(packageName: String?, texts: List<ScreenTextItem>, width: Int, height: Int) {
        val now = System.currentTimeMillis()
        if (now - lastKeeperTextUpdate < 400 && packageName == null) return
        lastKeeperTextUpdate = now
        keeperVisible = KeeperText.isKeeperScreen(packageName, texts, ownPackage = "com.huort4.keepersignal")
        if (!keeperVisible) return

        currentPrice = KeeperText.currentPrice(texts, width, height)
        val labels = KeeperText.axisLabels(texts, width, height)
        val fitted = PriceAxis.fit(labels)
        if (fitted != null) axis = fitted
        postOverlay()
    }

    /** Called from the capture thread. Detection is throttled. */
    fun onFrame(nowMs: Long, pixels: PixelSource, width: Int, height: Int) {
        if (!running) return
        if (nowMs - lastFrameAt < MIN_FRAME_GAP_MS) return
        lastFrameAt = nowMs
        Diagnostics.framesSeen++

        val snapshot = try {
            CandleDetector.detect(pixels, width, height)
        } catch (e: Exception) {
            Diagnostics.error("Detector", "frame failed", e)
            null
        }
        if (snapshot == null) {
            chartFound = false
            candleCount = 0
            statusText = "نمودار کندل پیدا نشد — Keeper را باز کنید"
            if (nowMs - lastChartLog > 15_000) {
                lastChartLog = nowMs
                Diagnostics.log("Detector", "chart not found (${width}x$height)")
            }
            postOverlay()
            return
        }

        chartFound = true
        candleCount = snapshot.candles.size
        val update = tracker.update(snapshot.candles)
        closedCandleCount = tracker.closed.size
        val points = buildPoints(tracker.closed, snapshot)
        priceKnown = axis != null
        statusText = buildStatus(snapshot)

        if (update.newClosed.isNotEmpty()) {
            val result = engine.evaluate(points, priceKnown, System.currentTimeMillis())
            result.newSignal?.let { signal ->
                lastSignal = signal
                signalText = describe(signal)
                detailText = "EMA9/21 + شکست ۵ کندل"
                signalVersion++
                Diagnostics.log("Signal", "new ${signal.direction} at ${formatPrice(signal.entry)}")
                postOverlay()
            }
            result.active?.let { lastSignal = it }
            result.note?.let { note ->
                detailText = note
                Diagnostics.log("Signal", note)
            }
            if (result.newSignal == null && result.active == null) {
                signalText = "سیگنالی نیست"
                if (result.blockReason != null) detailText = result.blockReason!!
            }
            signalVersion++
        }
        postOverlay()
    }

    private fun buildPoints(closed: List<DetectedCandle>, snapshot: ChartSnapshot): List<CandlePoint> {
        val bounds = snapshot.bounds
        val map = axis
        return closed.map { c ->
            if (map != null) {
                CandlePoint(
                    open = map.priceAt(c.openY.toDouble()),
                    high = map.priceAt(c.high.toDouble()),
                    low = map.priceAt(c.low.toDouble()),
                    close = map.priceAt(c.closeY.toDouble()),
                    timeMs = System.currentTimeMillis()
                )
            } else {
                val scale = bounds.height.toDouble().coerceAtLeast(1.0)
                CandlePoint(
                    open = (bounds.bottom - c.openY) / scale,
                    high = (bounds.bottom - c.high) / scale,
                    low = (bounds.bottom - c.low) / scale,
                    close = (bounds.bottom - c.closeY) / scale,
                    timeMs = System.currentTimeMillis()
                )
            }
        }
    }

    private fun buildStatus(snapshot: ChartSnapshot): String {
        val keep = if (keeperVisible) "Keeper: بله" else "Keeper: نه"
        val price = currentPrice?.let { "قیمت: $" + PriceFormat.format(it) } ?: "قیمت: خوانده نشد"
        val axisText = if (priceKnown) "محور قیمت: خوانده شد" else "محور قیمت: خوانده نشد"
        return "$keep | کندل: ${snapshot.candles.size} | $price | $axisText"
    }

    fun describe(signal: Signal): String {
        val dir = if (signal.direction == Direction.LONG) "لانگ (خرید)" else "شورت (فروش)"
        if (signal.priceKnown) {
            val stopPct = kotlin.math.abs(signal.stop - signal.entry) / signal.entry * 100.0
            val targetPct = kotlin.math.abs(signal.target - signal.entry) / signal.entry * 100.0
            return "$dir\nورود: $${PriceFormat.format(signal.entry)}" +
                "\nحد ضرر: $${PriceFormat.format(signal.stop)} (${PriceFormat.percent(stopPct / 100.0)}٪)" +
                "\nهدف نصف سود: $${PriceFormat.format(signal.target)} (${PriceFormat.percent(targetPct / 100.0)}٪)"
        }
        val entry = if (signal.direction == Direction.LONG) "شکست سقف ۵ کندل" else "شکست کف ۵ کندل"
        val stop = if (signal.direction == Direction.LONG) "کف ۵ کندل یا ۰.۳٪" else "سقف ۵ کندل یا ۰.۳٪"
        return "$dir\nورود: $entry\nحد ضرر: $stop\nنصف سود: ۰.۵٪"
    }

    fun formatPrice(value: Double): String = "$" + PriceFormat.format(value)

    private fun postOverlay() {
        try {
            KeeperAccessibilityService.instance?.postOverlayRefresh()
        } catch (e: Exception) {
            // Overlay is optional.
        }
    }
}
