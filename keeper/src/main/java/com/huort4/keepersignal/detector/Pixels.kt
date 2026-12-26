package com.huort4.keepersignal.detector

import kotlin.math.abs

/** A source of ARGB pixels. Coordinates are screen pixels. */
interface PixelSource {
    fun argb(x: Int, y: Int): Int
}

class ArrayPixelSource(
    private val pixels: IntArray,
    private val width: Int,
    private val height: Int
) : PixelSource {
    override fun argb(x: Int, y: Int): Int =
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] else 0
}

/** Color rules for Keeper / Lighter candles: green = up, red = down, dark chart background. */
object CandleColor {
    fun alpha(c: Int): Int = (c ushr 24) and 0xFF
    fun red(c: Int): Int = (c ushr 16) and 0xFF
    fun green(c: Int): Int = (c ushr 8) and 0xFF
    fun blue(c: Int): Int = c and 0xFF

    fun isBullish(c: Int): Boolean {
        if (alpha(c) < 100) return false
        val r = red(c)
        val g = green(c)
        val b = blue(c)
        return g >= 80 && g - r >= 35 && g - b >= 5
    }

    fun isBearish(c: Int): Boolean {
        if (alpha(c) < 100) return false
        val r = red(c)
        val g = green(c)
        val b = blue(c)
        return r >= 90 && r - g >= 35 && r - b >= 5
    }

    fun isColored(c: Int): Boolean = isBullish(c) || isBearish(c)

    fun luma(c: Int): Int {
        return (77 * red(c) + 150 * green(c) + 29 * blue(c)) shr 8
    }

    fun close(a: Int, b: Int, tolerance: Int): Boolean = abs(a - b) <= tolerance
}

data class RectI(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left + 1
    val height: Int get() = bottom - top + 1
    fun contains(x: Int, y: Int): Boolean = x in left..right && y in top..bottom
}
