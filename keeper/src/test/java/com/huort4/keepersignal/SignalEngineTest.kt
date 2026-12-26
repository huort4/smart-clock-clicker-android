package com.huort4.keepersignal

import com.huort4.keepersignal.strategy.CandlePoint
import com.huort4.keepersignal.strategy.Direction
import com.huort4.keepersignal.strategy.Indicators
import com.huort4.keepersignal.strategy.SignalEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class SignalEngineTest {

    private val day = 1_700_000_000_000L

    private fun candlesFromCloses(closes: List<Double>, lowOverride: Map<Int, Double> = emptyMap()): List<CandlePoint> {
        return closes.mapIndexed { i, close ->
            val open = if (i == 0) close - 0.1 else closes[i - 1]
            CandlePoint(
                open = open,
                high = max(open, close) + 0.10,
                low = lowOverride[i] ?: (min(open, close) - 0.10),
                close = close,
                timeMs = day + i * 60_000L
            )
        }
    }

    private fun risingCloses(count: Int, start: Double = 100.0): MutableList<Double> {
        val out = ArrayList<Double>(count)
        var p = start
        for (i in 0 until count) {
            p += 0.5
            out.add(p)
        }
        return out
    }

    @Test
    fun emaFollowsUpTrend() {
        val values = (1..30).map { it.toDouble() }
        val ema = Indicators.ema(values, 9)
        assertEquals(values.size, ema.size)
        assertTrue(ema.last() > ema[ema.size - 5])
    }

    @Test
    fun longSignalOnBreakoutInUpTrend() {
        val closes = risingCloses(35)
        // Make the previous 5 candles quiet, then break their high.
        for (i in 30..34) closes[i] = 118.0 + (i - 30) * 0.01
        closes.add(120.0)
        val engine = SignalEngine()
        val result = engine.evaluate(candlesFromCloses(closes), priceKnown = true, nowMs = day)

        val signal = result.newSignal
        assertNotNull("a long signal is expected", signal)
        assertEquals(Direction.LONG, signal!!.direction)
        assertEquals(120.0, signal.entry, 1e-9)
        assertEquals(120.0 * 1.005, signal.target, 1e-6)
        assertTrue("entry above the 5-candle high", signal.entry > 118.04)
        assertTrue("stop below entry", signal.stop < signal.entry)
        assertTrue("stop at 0.3% because the 5-candle low is farther", signal.stop >= 120.0 * 0.997 - 1e-9)
    }

    @Test
    fun stopUsesNearestFiveCandleLevel() {
        val closes = risingCloses(35)
        for (i in 30..34) closes[i] = 118.0 + (i - 30) * 0.01
        // Last five candles have a low just 0.1% under the entry: that level is nearer than 0.3%.
        val lows = (30..34).associateWith { 119.90 }
        closes.add(120.0)
        val engine = SignalEngine()
        val result = engine.evaluate(candlesFromCloses(closes, lows), priceKnown = true, nowMs = day)
        val signal = result.newSignal!!
        assertEquals(119.90, signal.stop, 1e-9)
    }

    @Test
    fun shortSignalInDownTrend() {
        val closes = ArrayList<Double>()
        var p = 150.0
        for (i in 0 until 35) {
            p -= 0.5
            closes.add(p)
        }
        for (i in 30..34) closes[i] = 132.0 - (i - 30) * 0.01
        closes.add(130.0)
        val engine = SignalEngine()
        val result = engine.evaluate(candlesFromCloses(closes), priceKnown = true, nowMs = day)
        val signal = result.newSignal
        assertNotNull(signal)
        assertEquals(Direction.SHORT, signal!!.direction)
        assertTrue(signal.stop > signal.entry)
        assertEquals(130.0 * 0.995, signal.target, 1e-6)
    }

    @Test
    fun noSignalWithoutBreakout() {
        val closes = risingCloses(40)
        closes[closes.size - 1] = closes[closes.size - 2] - 0.2
        val engine = SignalEngine()
        val result = engine.evaluate(candlesFromCloses(closes), priceKnown = true, nowMs = day)
        assertNull(result.newSignal)
        assertEquals("بدون شکست سقف", result.blockReason)
    }

    @Test
    fun blocksSignalsCloserThanThreeCandles() {
        val closes = risingCloses(35)
        for (i in 30..34) closes[i] = 118.0 + (i - 30) * 0.01
        closes.add(120.0)
        val engine = SignalEngine()
        val first = engine.evaluate(candlesFromCloses(closes), true, day)
        val firstSignal = first.newSignal!!
        // Stop the open trade on the next candle.
        closes.add(120.0)
        val stopIndex = closes.size - 1
        val stopped = engine.evaluate(candlesFromCloses(closes, mapOf(stopIndex to firstSignal.stop - 1.0)), true, day)
        assertNull(stopped.newSignal)
        // New breakout only 2 candles after the last signal: blocked.
        closes.add(121.0)
        val tooSoon = engine.evaluate(candlesFromCloses(closes), true, day)
        assertNull(tooSoon.newSignal)
        assertEquals("فاصله ۳ کندل", tooSoon.blockReason)
        // Third candle after the signal: allowed.
        closes.add(122.0)
        val allowed = engine.evaluate(candlesFromCloses(closes), true, day)
        assertNotNull(allowed.newSignal)
    }

    @Test
    fun dailyLimitStopsExtraSignals() {
        val engine = SignalEngine(maxSignalsPerDay = 1)
        val closes = risingCloses(35)
        for (i in 30..34) closes[i] = 118.0 + (i - 30) * 0.01
        closes.add(120.0)
        val first = engine.evaluate(candlesFromCloses(closes), true, day)
        val firstSignal = first.newSignal!!
        closes.add(120.0)
        val stopIndex = closes.size - 1
        engine.evaluate(candlesFromCloses(closes, mapOf(stopIndex to firstSignal.stop - 1.0)), true, day)
        closes.add(121.0)
        engine.evaluate(candlesFromCloses(closes), true, day)
        closes.add(122.0)
        engine.evaluate(candlesFromCloses(closes), true, day)
        closes.add(123.0)
        val third = engine.evaluate(candlesFromCloses(closes), true, day)
        assertNull(third.newSignal)
        assertEquals("سقف ۱۰ سیگنال امروز", third.blockReason)
    }

    @Test
    fun trailingStopMovesUpAfterHalfTarget() {
        val engine = SignalEngine()
        val closes = risingCloses(35)
        for (i in 30..34) closes[i] = 118.0 + (i - 30) * 0.01
        closes.add(120.0)
        val signal = engine.evaluate(candlesFromCloses(closes), true, day).newSignal!!
        val targetCandle = CandlePoint(
            open = 120.0,
            high = signal.target + 0.5,
            low = signal.target - 0.2,
            close = signal.target + 0.4,
            timeMs = day
        )
        val result = engine.evaluate(candlesFromCloses(closes) + targetCandle, true, day + 60_000)
        assertEquals("نصف سود لمس شد", result.note)
        assertTrue(result.active!!.halfTargetHit)
        assertTrue(result.active!!.trailingStop >= signal.entry)
    }

    @Test
    fun defaultLimitsMatchTheAgreedStrategy() {
        val engine = SignalEngine()
        assertEquals(10, engine.maxSignalsPerDay)
        assertEquals(3, engine.minCandlesBetweenSignals)
        assertEquals(9, engine.fastPeriod)
        assertEquals(21, engine.slowPeriod)
    }
}
