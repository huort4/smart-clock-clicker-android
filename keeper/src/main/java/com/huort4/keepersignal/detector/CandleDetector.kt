package com.huort4.keepersignal.detector

import kotlin.math.max
import kotlin.math.roundToInt

/** One detected candle in screen pixel coordinates. Smaller y = higher price. */
data class DetectedCandle(
    val xStart: Int,
    val xEnd: Int,
    val high: Int,
    val low: Int,
    val bodyTop: Int,
    val bodyBottom: Int,
    val bullish: Boolean,
    val greenPixels: Int,
    val redPixels: Int
) {
    val width: Int get() = xEnd - xStart + 1
    val bodyHeight: Int get() = bodyBottom - bodyTop + 1
    val rangeHeight: Int get() = low - high + 1
    val openY: Int get() = if (bullish) bodyBottom else bodyTop
    val closeY: Int get() = if (bullish) bodyTop else bodyBottom
}

data class ChartSnapshot(
    val bounds: RectI,
    val candles: List<DetectedCandle>,
    val greenPixels: Int,
    val redPixels: Int
)

/**
 * Splits the chart into candles column by column:
 * - a candle is a group of columns that contain candle color,
 * - body rows are the rows where most columns of the group are colored,
 * - high/low come from the wick rows (any colored pixel),
 * - green/red pixel votes give the direction.
 */
object CandleDetector {
    private const val MIN_COLUMN_PIXELS = 2
    private const val MAX_CANDLE_WIDTH_DIVISOR = 10

    fun detect(source: PixelSource, width: Int, height: Int): ChartSnapshot? {
        val bounds = ChartLocator.locate(source, width, height) ?: return null
        return detectInBounds(source, bounds)
    }

    fun detectInBounds(source: PixelSource, bounds: RectI): ChartSnapshot? {
        val chartWidth = bounds.width
        if (chartWidth < 20 || bounds.height < 20) return null

        val colCounts = IntArray(chartWidth)
        for (i in 0 until chartWidth) {
            val x = bounds.left + i
            var count = 0
            for (y in bounds.top..bounds.bottom) {
                if (CandleColor.isColored(source.argb(x, y))) count++
            }
            colCounts[i] = count
        }

        val groups = ArrayList<IntRange>()
        var start = -1
        var last = -1
        for (i in 0 until chartWidth) {
            if (colCounts[i] >= MIN_COLUMN_PIXELS) {
                if (start < 0) start = i
                last = i
            } else if (start >= 0 && i - last > 1) {
                if (last - start + 1 >= 2) groups.add(start until (last + 1))
                start = -1
            }
        }
        if (start >= 0 && last - start + 1 >= 2) groups.add(start until (last + 1))
        if (groups.size < 3) return null

        val maxWidth = max(6, (chartWidth / MAX_CANDLE_WIDTH_DIVISOR).coerceAtLeast(6))
        val expanded = ArrayList<IntRange>()
        for (g in groups) {
            if (g.last - g.first + 1 > maxWidth) {
                expanded.addAll(splitWideGroup(g, colCounts, maxWidth))
            } else {
                expanded.add(g)
            }
        }

        val candles = ArrayList<DetectedCandle>(expanded.size)
        var totalGreen = 0
        var totalRed = 0
        for (g in expanded) {
            val c = candleFromGroup(source, bounds, g.first + bounds.left, g.last + bounds.left) ?: continue
            candles.add(c)
            totalGreen += c.greenPixels
            totalRed += c.redPixels
        }
        if (candles.size < 3) return null

        var top = Int.MAX_VALUE
        var bottom = -1
        var left = Int.MAX_VALUE
        var right = -1
        for (c in candles) {
            if (c.high < top) top = c.high
            if (c.low > bottom) bottom = c.low
            if (c.xStart < left) left = c.xStart
            if (c.xEnd > right) right = c.xEnd
        }
        val tight = RectI(left, top, right, bottom)
        return ChartSnapshot(tight, candles, totalGreen, totalRed)
    }

    private fun splitWideGroup(group: IntRange, counts: IntArray, maxWidth: Int): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = group.first
        var i = group.first
        while (i <= group.last) {
            if (i - start + 1 >= maxWidth) {
                // Find the weakest column in the last third of the pending group.
                var splitAt = i
                var weakest = Int.MAX_VALUE
                val from = start + (maxWidth / 2)
                for (k in from..i) {
                    if (counts[k] < weakest) {
                        weakest = counts[k]
                        splitAt = k
                    }
                }
                if (splitAt > start) {
                    out.add(start until splitAt)
                    start = splitAt
                }
            }
            i++
        }
        if (start <= group.last) out.add(start..group.last)
        return out
    }

    private fun candleFromGroup(
        source: PixelSource,
        bounds: RectI,
        xStart: Int,
        xEnd: Int
    ): DetectedCandle? {
        val groupWidth = xEnd - xStart + 1
        val height = bounds.height
        val rowWidth = IntArray(height)
        var green = 0
        var red = 0
        for (x in xStart..xEnd) {
            for (y in bounds.top..bounds.bottom) {
                val argb = source.argb(x, y)
                if (CandleColor.isBullish(argb)) {
                    green++
                    rowWidth[y - bounds.top]++
                } else if (CandleColor.isBearish(argb)) {
                    red++
                    rowWidth[y - bounds.top]++
                }
            }
        }
        if (green + red < 3) return null

        var firstAny = -1
        var lastAny = -1
        for (r in 0 until height) {
            if (rowWidth[r] > 0) {
                if (firstAny < 0) firstAny = r
                lastAny = r
            }
        }
        if (firstAny < 0 || lastAny <= firstAny) return null

        val bodyThreshold = max(2, (groupWidth * 0.6f).roundToInt())
        var firstBody = -1
        var lastBody = -1
        for (r in firstAny..lastAny) {
            if (rowWidth[r] >= bodyThreshold) {
                if (firstBody < 0) firstBody = r
                lastBody = r
            }
        }
        if (firstBody < 0) {
            // Very thin candle (doji-like): use the widest rows as the body.
            var widest = 0
            for (r in firstAny..lastAny) if (rowWidth[r] > widest) widest = rowWidth[r]
            for (r in firstAny..lastAny) {
                if (rowWidth[r] >= widest) {
                    if (firstBody < 0) firstBody = r
                    lastBody = r
                }
            }
        }
        if (firstBody < 0) return null

        return DetectedCandle(
            xStart = xStart,
            xEnd = xEnd,
            high = bounds.top + firstAny,
            low = bounds.top + lastAny,
            bodyTop = bounds.top + firstBody,
            bodyBottom = bounds.top + lastBody,
            bullish = green >= red,
            greenPixels = green,
            redPixels = red
        )
    }
}
