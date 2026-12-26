package com.huort4.keepersignal

import com.huort4.keepersignal.detector.CandleTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleTrackerTest {

    @Test
    fun seedsClosedCandlesFromFirstSnapshot() {
        val tracker = CandleTracker()
        val first = listOf(
            makeCandle(x = 10, bodyTop = 100, bodyBottom = 160),
            makeCandle(x = 30, bodyTop = 120, bodyBottom = 200, bullish = false),
            makeCandle(x = 50, bodyTop = 90, bodyBottom = 150)
        )
        val update = tracker.update(first)
        assertTrue(update.newClosed.isEmpty())
        assertEquals(2, tracker.closed.size)
        assertEquals(first[2], update.live)
    }

    @Test
    fun closingLiveCandleAddsItToHistory() {
        val tracker = CandleTracker()
        val c1 = makeCandle(x = 10, bodyTop = 100, bodyBottom = 160)
        val c2 = makeCandle(x = 30, bodyTop = 120, bodyBottom = 200, bullish = false)
        val c3 = makeCandle(x = 50, bodyTop = 90, bodyBottom = 150)
        tracker.update(listOf(c1, c2, c3))

        // Chart scrolls left: c3 is now second-to-last, a new live candle c4 appears at the right.
        val shiftedC1 = c1.copy(xStart = 2, xEnd = 10)
        val shiftedC2 = c2.copy(xStart = 18, xEnd = 26)
        val shiftedC3 = c3.copy(xStart = 34, xEnd = 42)
        val c4 = makeCandle(x = 50, bodyTop = 140, bodyBottom = 170, bullish = false)
        val update = tracker.update(listOf(shiftedC1, shiftedC2, shiftedC3, c4))

        assertEquals(1, update.newClosed.size)
        assertEquals(c3, update.newClosed[0])
        assertEquals(3, tracker.closed.size)
        assertEquals(c4, update.live)
    }

    @Test
    fun updatingLiveCandleDoesNotCloseIt() {
        val tracker = CandleTracker()
        val c1 = makeCandle(x = 10, bodyTop = 100, bodyBottom = 160)
        val c2 = makeCandle(x = 30, bodyTop = 120, bodyBottom = 200, bullish = false)
        tracker.update(listOf(c1, c2))
        val grown = c2.copy(bodyTop = 110, bodyBottom = 210)
        val update = tracker.update(listOf(c1, grown))
        assertTrue(update.newClosed.isEmpty())
        assertEquals(1, tracker.closed.size)
        assertEquals(grown, update.live)
    }
}
