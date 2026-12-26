package com.huort4.keepersignal

import com.huort4.keepersignal.detector.ArrayPixelSource
import com.huort4.keepersignal.detector.DetectedCandle
import com.huort4.keepersignal.detector.PixelSource
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class TestImage(val width: Int, val height: Int) {
    companion object {
        const val BACKGROUND = 0xFF0E1116.toInt()
        const val GREEN = 0xFF26A69A.toInt()
        const val RED = 0xFFEF5350.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val GREY = 0xFF8B98A8.toInt()
    }

    val pixels = IntArray(width * height) { BACKGROUND }

    fun set(x: Int, y: Int, color: Int) {
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] = color
    }

    fun rect(left: Int, top: Int, right: Int, bottom: Int, color: Int) {
        for (y in max(0, top)..min(height - 1, bottom)) {
            for (x in max(0, left)..min(width - 1, right)) {
                pixels[y * width + x] = color
            }
        }
    }

    fun block(centerX: Int, top: Int, bottom: Int, width: Int, color: Int) {
        rect(centerX - width / 2, top, centerX + width / 2, bottom, color)
    }

    fun source(): PixelSource = ArrayPixelSource(pixels, width, height)
}

data class ExpectedCandle(
    val x: Int,
    val highY: Int,
    val lowY: Int,
    val bodyTopY: Int,
    val bodyBottomY: Int,
    val bullish: Boolean
)

data class SampleChart(
    val image: TestImage,
    val expected: List<ExpectedCandle>,
    val chartTop: Int,
    val chartBottom: Int,
    val volumeTop: Int
)

/**
 * Draws a Keeper-like screen: dark theme, token title and big price on top, price candles in
 * the middle, axis area on the right, volume below, timeframe row and a position panel.
 * Only candle pixels are green/red, so the detector must isolate the chart by color.
 */
object KeeperSample {
    fun render(
        width: Int = 1080,
        height: Int = 2400,
        candleCount: Int = 40,
        startPrice: Double = 100.0,
        bullishTrend: Boolean = true
    ): SampleChart {
        val s = width / 1080.0
        val image = TestImage(width, height)

        // Header: token name and a big white price block.
        image.rect((55 * s).toInt(), (120 * s).toInt(), (300 * s).toInt(), (155 * s).toInt(), TestImage.WHITE)
        image.rect((700 * s).toInt(), (130 * s).toInt(), (1010 * s).toInt(), (185 * s).toInt(), TestImage.WHITE)
        image.rect((720 * s).toInt(), (195 * s).toInt(), (900 * s).toInt(), (210 * s).toInt(), TestImage.GREY)

        val chartTop = (470 * s).toInt()
        val chartBottom = (1430 * s).toInt()
        val chartLeft = (60 * s).toInt()
        val slot = 16 * s
        val bodyWidth = max(4, (9 * s).roundToInt())

        val closes = ArrayList<Double>(candleCount)
        var price = startPrice
        for (i in 0 until candleCount) {
            val drift = if (bullishTrend) 0.55 else -0.55
            val wave = Math.sin(i / 2.5) * 0.35
            price += drift + wave
            closes.add(price)
        }
        val opens = closes.mapIndexed { i, c -> if (i == 0) c - if (bullishTrend) 0.55 else -0.55 else closes[i - 1] }
        val highs = opens.indices.map { max(opens[it], closes[it]) + 0.30 }
        val lows = opens.indices.map { min(opens[it], closes[it]) - 0.30 }
        val minPrice = lows.min()
        val maxPrice = highs.max()
        val priceSpan = (maxPrice - minPrice).coerceAtLeast(1e-9)
        fun yOf(p: Double): Int = chartBottom - ((p - minPrice) / priceSpan * (chartBottom - chartTop)).roundToInt()

        val expected = ArrayList<ExpectedCandle>(candleCount)
        for (i in 0 until candleCount) {
            val x = (chartLeft + i * slot + 2 * s).roundToInt()
            val color = if (closes[i] >= opens[i]) TestImage.GREEN else TestImage.RED
            val highY = yOf(highs[i])
            val lowY = yOf(lows[i])
            val bodyTop = yOf(max(opens[i], closes[i]))
            val bodyBottom = yOf(min(opens[i], closes[i]))
            val center = x + bodyWidth / 2
            // Wick first, then body, like a real chart.
            image.block(center, highY, lowY, max(1, (2 * s).roundToInt()), color)
            image.rect(x, bodyTop, x + bodyWidth - 1, bodyBottom, color)
            expected.add(ExpectedCandle(x, highY, lowY, bodyTop, bodyBottom, closes[i] >= opens[i]))

            // Volume bar below the chart.
            val volumeTop = (chartBottom + (90 * s).toInt() - (20 + (i * 7) % 55) * s).toInt()
            image.rect(x, volumeTop, x + bodyWidth - 1, chartBottom + (90 * s).toInt(), color)
        }

        // Axis labels are white/grey, so they must not become candles.
        for (k in 0..5) {
            val y = chartTop + ((chartBottom - chartTop) * k / 5)
            image.rect((950 * s).toInt(), y, (1035 * s).toInt(), y + (8 * s).toInt(), TestImage.WHITE)
        }

        // Selected timeframe pill (green) and other buttons (grey).
        if (bullishTrend) {
            image.rect((90 * s).toInt(), (1600 * s).toInt(), (180 * s).toInt(), (1650 * s).toInt(), TestImage.GREEN)
        } else {
            image.rect((90 * s).toInt(), (1600 * s).toInt(), (180 * s).toInt(), (1650 * s).toInt(), TestImage.RED)
        }
        for (k in 1..6) {
            val x = (90 * s).toInt() + (k * 115 * s).toInt()
            image.rect(x, (1610 * s).toInt(), x + (55 * s).toInt(), (1640 * s).toInt(), TestImage.GREY)
        }

        // Position panel with colored PnL text.
        image.rect((70 * s).toInt(), (1900 * s).toInt(), (240 * s).toInt(), (1915 * s).toInt(), TestImage.GREEN)
        image.rect((260 * s).toInt(), (1900 * s).toInt(), (390 * s).toInt(), (1915 * s).toInt(), TestImage.GREY)

        return SampleChart(image, expected, chartTop, chartBottom, (chartBottom + 50 * s).toInt())
    }
}

fun makeCandle(
    x: Int = 100,
    top: Int = 100,
    high: Int = 100,
    low: Int = 200,
    bodyTop: Int = 130,
    bodyBottom: Int = 170,
    bullish: Boolean = true
): DetectedCandle = DetectedCandle(
    xStart = x,
    xEnd = x + 8,
    high = high,
    low = low,
    bodyTop = bodyTop,
    bodyBottom = bodyBottom,
    bullish = bullish,
    greenPixels = if (bullish) 100 else 0,
    redPixels = if (bullish) 0 else 100
)

fun assertClose(expected: Double, actual: Double, tolerance: Double, label: String) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$label: expected $expected but was $actual")
    }
}
