package com.huort4.keepersignal

import com.huort4.keepersignal.detector.CandleDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CandleDetectorTest {

    @Test
    fun detectsAllCandlesFromSyntheticChart() {
        val sample = KeeperSample.render(candleCount = 36)
        val snapshot = CandleDetector.detect(sample.image.source(), sample.image.width, sample.image.height)
        assertNotNull("chart must be found", snapshot)
        assertEquals("one candle per drawn column group", 36, snapshot!!.candles.size)
    }

    @Test
    fun readsBodyWickAndDirectionOfEachCandle() {
        val sample = KeeperSample.render(candleCount = 24)
        val snapshot = CandleDetector.detect(sample.image.source(), sample.image.width, sample.image.height)!!
        val tolerance = 3
        for (i in sample.expected.indices) {
            val exp = sample.expected[i]
            val act = snapshot.candles[i]
            assertEquals("direction $i", exp.bullish, act.bullish)
            assertTrue("high $i: ${act.high} vs ${exp.highY}", abs(act.high - exp.highY) <= tolerance)
            assertTrue("low $i: ${act.low} vs ${exp.lowY}", abs(act.low - exp.lowY) <= tolerance)
            assertTrue("body top $i: ${act.bodyTop} vs ${exp.bodyTopY}", abs(act.bodyTop - exp.bodyTopY) <= tolerance)
            assertTrue("body bottom $i: ${act.bodyBottom} vs ${exp.bodyBottomY}", abs(act.bodyBottom - exp.bodyBottomY) <= tolerance)
            if (exp.bullish) {
                assertTrue("green closes at body top", act.closeY <= act.openY)
            } else {
                assertTrue("red closes at body bottom", act.closeY >= act.openY)
            }
        }
    }

    @Test
    fun worksOnSmallScreensAndLargeScreens() {
        for (width in listOf(720, 1080, 1440)) {
            val sample = KeeperSample.render(width = width, height = width * 20 / 9, candleCount = 30)
            val snapshot = CandleDetector.detect(sample.image.source(), sample.image.width, sample.image.height)
            assertNotNull("chart at width $width", snapshot)
            assertEquals("candles at width $width", 30, snapshot!!.candles.size)
        }
    }

    @Test
    fun priceMagnitudeDoesNotChangeDetection() {
        val tiny = KeeperSample.render(candleCount = 20, startPrice = 0.00002)
        val huge = KeeperSample.render(candleCount = 20, startPrice = 790.0)
        val a = CandleDetector.detect(tiny.image.source(), tiny.image.width, tiny.image.height)
        val b = CandleDetector.detect(huge.image.source(), huge.image.width, huge.image.height)
        assertNotNull(a)
        assertNotNull(b)
        assertEquals(20, a!!.candles.size)
        assertEquals(20, b!!.candles.size)
    }

    @Test
    fun ignoresVolumeAndTimeframeRow() {
        val sample = KeeperSample.render(candleCount = 28)
        val snapshot = CandleDetector.detect(sample.image.source(), sample.image.width, sample.image.height)!!
        assertTrue("chart must end above the volume histogram", snapshot.bounds.bottom < sample.volumeTop)
        assertTrue("chart must not include the timeframe row", snapshot.bounds.bottom < sample.chartBottom + 120)
        assertTrue("left/right bounds are the candle area", snapshot.bounds.width > sample.image.width / 3)
    }

    @Test
    fun emptyDarkScreenHasNoChart() {
        val image = TestImage(720, 1440)
        val snapshot = CandleDetector.detect(image.source(), image.width, image.height)
        assertEquals(null, snapshot)
    }
}
