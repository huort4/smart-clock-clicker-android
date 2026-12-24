package com.huort4.smartclockclicker.detector

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A source of ARGB pixels. Coordinates are screen pixels.
 * Used by the detector so the same logic runs on Android screen buffers and on test images.
 */
interface PixelSource {
    fun argb(x: Int, y: Int): Int
}

/** Pixel source backed by an ARGB IntArray (used by unit tests). */
class ArrayPixelSource(
    private val pixels: IntArray,
    private val width: Int,
    private val height: Int
) : PixelSource {
    override fun argb(x: Int, y: Int): Int =
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] else 0
}

data class RectI(val x: Int, val y: Int, val w: Int, val h: Int) {
    fun contains(px: Int, py: Int): Boolean =
        px >= x && py >= y && px < x + w && py < y + h
}

data class HandDetection(
    /** Angle in degrees, clockwise from 12 o'clock. 0 = 12, 90 = 3, 180 = 6, 270 = 9. */
    val angleDeg: Float,
    /** Normalized ring match score of the best angle, 0..1. */
    val score: Float,
    /** How much the best angle stands out from the ring average. */
    val prominence: Float
)

/**
 * Finds the clock hand by scanning a ring around the clock center.
 * The hand is a line through the center, so at every radius between 0.32R and 0.74R
 * the pixels on the hand angle match the hand color.
 *
 * Two themes:
 *  - white hand on a dark face (whiteHand = true)
 *  - black hand on a light face (whiteHand = false)
 */
object ClockHandDetector {
    const val ANGLE_BINS = 720
    private const val RADIUS_STEPS = 24
    private const val R_MIN = 0.32f
    private const val R_MAX = 0.74f

    data class Params(
        val whiteHand: Boolean = true,
        val whiteMinLuma: Int = 185,
        val blackMaxLuma: Int = 75,
        val minScore: Float = 0.35f,
        val minProminence: Float = 1.6f
    )

    fun normalize(angleDeg: Float): Float {
        var a = angleDeg % 360f
        if (a < 0f) a += 360f
        return a
    }

    /** Shortest angular distance to 12 o'clock, in degrees (0..180). */
    fun distanceToTwelve(angleDeg: Float): Float {
        val a = normalize(angleDeg)
        return if (a > 180f) 360f - a else a
    }

    fun luma(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (77 * r + 150 * g + 29 * b) shr 8
    }

    fun detect(
        source: PixelSource,
        centerX: Float,
        centerY: Float,
        radius: Float,
        params: Params = Params(),
        clip: RectI? = null
    ): HandDetection? {
        if (radius < 8f) return null

        val scores = FloatArray(ANGLE_BINS)
        val step = 360f / ANGLE_BINS
        val lumaThreshold = if (params.whiteHand) params.whiteMinLuma else params.blackMaxLuma

        for (i in 0 until ANGLE_BINS) {
            val theta = Math.toRadians((i * step).toDouble())
            val dx = sin(theta).toFloat()
            val dy = -cos(theta).toFloat()
            var hits = 0
            var valid = 0
            for (j in 0 until RADIUS_STEPS) {
                val rr = radius * (R_MIN + (R_MAX - R_MIN) * j / (RADIUS_STEPS - 1))
                val px = (centerX + dx * rr).roundToInt()
                val py = (centerY + dy * rr).roundToInt()
                if (clip != null && !clip.contains(px, py)) continue
                val argb = source.argb(px, py)
                if ((argb ushr 24) < 128) continue
                valid++
                val l = luma(argb)
                val match = if (params.whiteHand) l >= lumaThreshold else l <= lumaThreshold
                if (match) hits++
            }
            scores[i] = if (valid > 0) hits.toFloat() / valid else 0f
        }

        // Smooth with a small circular window (+/- 2 bins = +/- 1 degree).
        val smooth = FloatArray(ANGLE_BINS)
        for (i in 0 until ANGLE_BINS) {
            var sum = 0f
            for (k in -2..2) {
                sum += scores[((i + k) % ANGLE_BINS + ANGLE_BINS) % ANGLE_BINS]
            }
            smooth[i] = sum / 5f
        }

        var bestIdx = 0
        var best = -1f
        for (i in 0 until ANGLE_BINS) {
            if (smooth[i] > best) {
                best = smooth[i]
                bestIdx = i
            }
        }
        if (best <= 0f) return null

        val sorted = smooth.sortedArray()
        val median = sorted[ANGLE_BINS / 2]
        val prominence = best / max(median, 0.02f)
        if (best < params.minScore || prominence < params.minProminence) return null

        // Circular weighted mean over the local peak (+/- 12 degrees).
        val gather = 24
        var sumX = 0.0
        var sumY = 0.0
        for (k in -gather..gather) {
            val idx = ((bestIdx + k) % ANGLE_BINS + ANGLE_BINS) % ANGLE_BINS
            val w = smooth[idx] - 0.5f * best
            if (w <= 0f) continue
            val a = Math.toRadians(idx * step.toDouble())
            sumX += w * sin(a)
            sumY += w * cos(a)
        }
        if (abs(sumX) < 1e-9 && abs(sumY) < 1e-9) {
            return HandDetection(bestIdx * step, best, prominence)
        }
        val meanDeg = normalize(Math.toDegrees(atan2(sumX, sumY)).toFloat())
        return HandDetection(meanDeg, best, prominence)
    }
}
