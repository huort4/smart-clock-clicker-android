package com.huort4.keepersignal.detector

import kotlin.math.abs
import kotlin.math.max

/**
 * Turns a stream of chart snapshots into a stream of closed candles.
 *
 * The chart scrolls left when a new candle starts, so the rightmost candle changes from the
 * watched live candle to a shifted copy. A new candle is confirmed when the second-to-last
 * candle of the new snapshot looks like the last candle of the previous snapshot and the
 * rightmost candle looks different.
 */
class CandleTracker {
    data class Update(
        val newClosed: List<DetectedCandle>,
        val live: DetectedCandle?,
        val reset: Boolean = false
    )

    private val closedList = ArrayList<DetectedCandle>()
    private var live: DetectedCandle? = null

    val closed: List<DetectedCandle> get() = closedList

    fun reset() {
        closedList.clear()
        live = null
    }

    fun update(candles: List<DetectedCandle>): Update {
        if (candles.size < 2) {
            live = candles.lastOrNull()
            return Update(emptyList(), live)
        }
        val prev = live
        val last = candles[candles.size - 1]
        if (prev == null) {
            closedList.clear()
            closedList.addAll(candles.dropLast(1))
            live = last
            return Update(emptyList(), last)
        }

        val beforeLast = candles[candles.size - 2]
        val newCandle = looksLike(beforeLast, prev) && !looksLike(last, prev)
        if (!newCandle) {
            live = last
            return Update(emptyList(), last)
        }

        closedList.add(prev)
        while (closedList.size > 600) closedList.removeAt(0)
        live = last
        return Update(listOf(prev), last)
    }

    /** Shape comparison that tolerates vertical autoscale moves. */
    private fun looksLike(a: DetectedCandle, b: DetectedCandle): Boolean {
        if (a.bullish != b.bullish) return false
        val tolerance = max(3, max(a.rangeHeight, b.rangeHeight) / 5)
        return abs(a.bodyHeight - b.bodyHeight) <= tolerance &&
            abs(a.rangeHeight - b.rangeHeight) <= tolerance
    }
}
