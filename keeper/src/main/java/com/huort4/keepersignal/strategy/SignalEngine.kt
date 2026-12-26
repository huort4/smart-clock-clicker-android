package com.huort4.keepersignal.strategy

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One closed candle with prices (real prices, or normalized 0..1 units when price is unknown). */
data class CandlePoint(
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val timeMs: Long
)

enum class Direction { LONG, SHORT }

data class Signal(
    val direction: Direction,
    val entry: Double,
    val stop: Double,
    val target: Double,
    val trailingStop: Double,
    val halfTargetHit: Boolean,
    val candleIndex: Int,
    val timeMs: Long,
    val priceKnown: Boolean
)

object Indicators {
    /** Exponential moving average. The first value seeds the series. */
    fun ema(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1.0)
        val out = ArrayList<Double>(values.size)
        var prev = values[0]
        out.add(prev)
        for (i in 1 until values.size) {
            prev = values[i] * k + prev * (1.0 - k)
            out.add(prev)
        }
        return out
    }
}

/**
 * Phase 1 strategy on closed 1-minute candles:
 * - EMA9 above EMA21: only LONG. EMA9 below EMA21: only SHORT.
 * - Entry when the latest close breaks the high/low of the previous 5 closed candles.
 * - Stop loss: the nearer of the 5-candle low/high and a 0.3% distance.
 * - Exit: half at +0.5%, the rest with a trailing stop (3-candle extreme, breakeven after
 *   the first target is touched).
 * - At least 3 candles between signals, at most 10 signals per UTC day.
 */
class SignalEngine(
    val fastPeriod: Int = 9,
    val slowPeriod: Int = 21,
    val breakoutLookback: Int = 5,
    val stopPercent: Double = 0.003,
    val halfTargetPercent: Double = 0.005,
    val minCandlesBetweenSignals: Int = 3,
    val maxSignalsPerDay: Int = 10,
    val trailLookback: Int = 3
) {
    data class Result(
        val newSignal: Signal?,
        val active: Signal?,
        val note: String?,
        val blockReason: String?
    )

    var active: Signal? = null
        private set

    private var lastSignalIndex = -1_000_000
    private var lastSignalDay = Long.MIN_VALUE
    private var signalsToday = 0

    fun reset() {
        active = null
        lastSignalIndex = -1_000_000
        lastSignalDay = Long.MIN_VALUE
        signalsToday = 0
    }

    fun evaluate(candles: List<CandlePoint>, priceKnown: Boolean, nowMs: Long): Result {
        if (candles.isEmpty()) return Result(null, active, null, null)
        val lastIndex = candles.size - 1
        val last = candles[lastIndex]
        var note: String? = null

        // 1) Manage the open signal: first target and trailing stop.
        val current = active
        var stoppedNow = false
        if (current != null) {
            var half = current.halfTargetHit
            var trail = current.trailingStop
            if (!half) {
                val targetTouched = if (current.direction == Direction.LONG) {
                    last.high >= current.target
                } else {
                    last.low <= current.target
                }
                if (targetTouched) {
                    half = true
                    trail = if (current.direction == Direction.LONG) max(trail, current.entry)
                    else min(trail, current.entry)
                    note = "نصف سود لمس شد"
                }
            }
            val look = candles.takeLast(trailLookback.coerceAtLeast(1))
            trail = if (current.direction == Direction.LONG) {
                max(trail, look.minOf { it.low })
            } else {
                min(trail, look.maxOf { it.high })
            }
            val stopped = if (current.direction == Direction.LONG) last.low <= trail else last.high >= trail
            stoppedNow = stopped
            active = if (stopped) {
                if (note == null) note = "حد ضرر لمس شد"
                null
            } else {
                current.copy(trailingStop = trail, halfTargetHit = half)
            }
        }
        if (active != null) {
            return Result(null, active, note, null)
        }
        // After a stop-out, wait for the next candle before any new entry.
        if (stoppedNow) return Result(null, null, note, null)

        // 2) Warm-up.
        val minCandles = slowPeriod + breakoutLookback + 1
        if (candles.size < minCandles) {
            return Result(null, null, note, "کندل کافی نیست")
        }

        // 3) Trend filter.
        val closes = candles.map { it.close }
        val fast = Indicators.ema(closes, fastPeriod).last()
        val slow = Indicators.ema(closes, slowPeriod).last()
        if (abs(fast - slow) < 1e-12) return Result(null, null, note, "روند مشخص نیست")
        val direction = if (fast > slow) Direction.LONG else Direction.SHORT

        // 4) Breakout of the previous 5 closed candles.
        val window = candles.subList(lastIndex - breakoutLookback, lastIndex)
        val highest = window.maxOf { it.high }
        val lowest = window.minOf { it.low }
        if (direction == Direction.LONG && last.close <= highest) {
            return Result(null, null, note, "بدون شکست سقف")
        }
        if (direction == Direction.SHORT && last.close >= lowest) {
            return Result(null, null, note, "بدون شکست کف")
        }

        // 5) Distance between signals.
        if (lastIndex - lastSignalIndex < minCandlesBetweenSignals) {
            return Result(null, null, note, "فاصله ۳ کندل")
        }

        // 6) Daily limit (UTC day).
        val day = Math.floorDiv(nowMs, 86_400_000L)
        if (day != lastSignalDay) {
            lastSignalDay = day
            signalsToday = 0
        }
        if (signalsToday >= maxSignalsPerDay) {
            return Result(null, null, note, "سقف ۱۰ سیگنال امروز")
        }

        // 7) Entry, stop, target.
        val entry = last.close
        val stop = if (direction == Direction.LONG) {
            max(lowest, entry * (1.0 - stopPercent))
        } else {
            min(highest, entry * (1.0 + stopPercent))
        }
        if (direction == Direction.LONG && stop >= entry) return Result(null, null, note, "حد ضرر نامعتبر")
        if (direction == Direction.SHORT && stop <= entry) return Result(null, null, note, "حد ضرر نامعتبر")
        val target = if (direction == Direction.LONG) {
            entry * (1.0 + halfTargetPercent)
        } else {
            entry * (1.0 - halfTargetPercent)
        }

        val signal = Signal(
            direction = direction,
            entry = entry,
            stop = stop,
            target = target,
            trailingStop = stop,
            halfTargetHit = false,
            candleIndex = lastIndex,
            timeMs = nowMs,
            priceKnown = priceKnown
        )
        active = signal
        lastSignalIndex = lastIndex
        signalsToday++
        return Result(signal, signal, note, null)
    }

    /** Called by live price updates between candles (not used for entry decisions). */
    fun onPrice(price: Double): Signal? {
        val s = active ?: return null
        val touched = if (s.direction == Direction.LONG) price >= s.target else price <= s.target
        if (touched && !s.halfTargetHit) {
            val trail = if (s.direction == Direction.LONG) max(s.trailingStop, s.entry)
            else min(s.trailingStop, s.entry)
            active = s.copy(halfTargetHit = true, trailingStop = trail)
        }
        return active
    }
}
