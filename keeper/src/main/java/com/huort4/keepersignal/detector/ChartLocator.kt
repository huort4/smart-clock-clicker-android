package com.huort4.keepersignal.detector

/**
 * Finds the price chart on a Keeper screenshot without fixed coordinates.
 *
 * 1. Count green/red candle pixels in every row of the whole screen.
 * 2. Group rows into bands. The price chart is the tallest wide band. This drops the
 *    volume histogram (short), the timeframe row and colored text elsewhere (thin).
 * 3. Inside the band, group colored columns and use their horizontal extent as chart bounds.
 */
object ChartLocator {

    data class Band(val top: Int, val bottom: Int, val colored: Long, val columns: Int)

    fun locate(source: PixelSource, width: Int, height: Int): RectI? {
        if (width < 80 || height < 80) return null
        val xStep = if (width > 720) 2 else 1
        val rowCounts = IntArray(height)
        var y = 0
        while (y < height) {
            var x = 0
            var count = 0
            while (x < width) {
                if (CandleColor.isColored(source.argb(x, y))) count++
                x += xStep
            }
            // Approximate the full-row count for threshold decisions.
            rowCounts[y] = count * xStep
            y++
        }

        // A single wick is only a few pixels wide, so keep the threshold low.
        val rowThreshold = maxOf(2, width / 400)
        val bands = ArrayList<Band>()
        var start = -1
        var lastHit = -1
        var sum = 0L
        for (row in 0 until height) {
            val hit = rowCounts[row] >= rowThreshold
            if (hit) {
                if (start < 0) {
                    start = row
                    sum = 0L
                }
                lastHit = row
                sum += rowCounts[row].toLong()
            } else if (start >= 0 && row - lastHit > 3) {
                if (lastHit - start >= 20) bands.add(Band(start, lastHit, sum, 0))
                start = -1
            }
        }
        if (start >= 0 && height - 1 - start >= 20) {
            bands.add(Band(start, height - 1, sum, 0))
        }
        if (bands.isEmpty()) return null

        // The price chart is tall and wide. Volume bars are short, the timeframe row is a
        // small pill and colored text is thin.
        var best: RectI? = null
        var bestHeight = -1
        for (band in bands) {
            if (band.colored < 300) continue
            var left = Int.MAX_VALUE
            var right = -1
            var columns = 0
            var x = 0
            while (x < width) {
                var count = 0
                var row = band.top
                while (row <= band.bottom) {
                    if (CandleColor.isColored(source.argb(x, row))) count++
                    row++
                }
                if (count >= 2) {
                    if (x < left) left = x
                    if (x > right) right = x
                    columns++
                }
                x++
            }
            if (right <= left || columns < 4) continue
            if (right - left < width / 8) continue
            val bandHeight = band.bottom - band.top
            if (bandHeight > bestHeight) {
                bestHeight = bandHeight
                best = RectI(left, band.top, right, band.bottom)
            }
        }
        val chosen = best ?: return null

        // Trim empty margin rows so the bounds hug the candles.
        var top = chosen.top
        var bottom = chosen.bottom
        while (top < bottom && rowCounts[top] < rowThreshold) top++
        while (bottom > top && rowCounts[bottom] < rowThreshold) bottom--

        return RectI(chosen.left, top, chosen.right, bottom)
    }
}
