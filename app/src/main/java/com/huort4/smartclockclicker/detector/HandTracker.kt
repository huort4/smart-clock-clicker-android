package com.huort4.smartclockclicker.detector

import kotlin.math.abs

/** Result of the click planner for the current frame. */
data class ClickPlan(
    val shouldClick: Boolean,
    /** Time until the hand reaches 12, measured from the moment the click takes effect. */
    val etaMs: Float,
    /** Predicted hand angle when the click takes effect (after leadMs). */
    val angleAtEffect: Float,
    /** Predicted distance to 12 when the click takes effect, degrees. */
    val remainingDeg: Float
)

/**
 * Fits recent (time, angle) samples of the rotating hand with a straight line
 * (same idea as fitFrames in the desktop clicker) and predicts where the hand will be
 * after the gesture delay.
 */
class HandTracker(private val maxSamples: Int = 8) {
    private data class Sample(val tMs: Long, val angleDeg: Float)

    private val samples = ArrayDeque<Sample>()

    data class Fit(
        val t0Ms: Long,
        val angle0Deg: Double,
        val omegaDegPerSec: Double
    ) {
        fun angleAt(tMs: Long): Float =
            ClockHandDetector.normalize((angle0Deg + omegaDegPerSec * ((tMs - t0Ms) / 1000.0)).toFloat())
    }

    fun reset() {
        samples.clear()
    }

    val size: Int get() = samples.size

    fun add(tMs: Long, angleDeg: Float) {
        if (samples.isNotEmpty() && samples.last().tMs == tMs) return
        samples.addLast(Sample(tMs, ClockHandDetector.normalize(angleDeg)))
        while (samples.size > maxSamples) samples.removeFirst()
    }

    /** Linear fit of the unwrapped hand angle. Returns null when there is not enough motion data. */
    fun fit(): Fit? {
        val n = samples.size
        if (n < 3) return null
        val t0 = samples.first().tMs
        val span = samples.last().tMs - t0
        if (span < 48) return null

        val times = DoubleArray(n)
        val angles = DoubleArray(n)
        var prev = samples.first().angleDeg.toDouble()
        times[0] = 0.0
        angles[0] = prev
        for (i in 1 until n) {
            val s = samples[i]
            val raw = s.angleDeg.toDouble()
            val delta = ((raw - ClockHandDetector.normalize(prev.toFloat()) + 540.0) % 360.0) - 180.0
            prev += delta
            angles[i] = prev
            times[i] = (s.tMs - t0) / 1000.0
        }

        var meanT = 0.0
        var meanA = 0.0
        for (i in 0 until n) {
            meanT += times[i]
            meanA += angles[i]
        }
        meanT /= n
        meanA /= n

        var sTT = 0.0
        var sTA = 0.0
        for (i in 0 until n) {
            val dt = times[i] - meanT
            sTT += dt * dt
            sTA += dt * (angles[i] - meanA)
        }
        if (sTT < 1e-9) return null
        val omega = sTA / sTT
        // The hand speed in the real game is about 138 deg/s. Accept a wide range.
        if (abs(omega) < 25.0 || abs(omega) > 1080.0) return null
        val a0 = meanA - omega * meanT
        return Fit(t0, a0, omega)
    }

    /**
     * Plans the click. The accessibility gesture takes about [leadMs] to land, so we look at
     * the predicted angle at (now + leadMs). Fire when the hand will be within [triggerDeg]
     * before 12 (or just on it).
     */
    fun planClick(nowMs: Long, leadMs: Float, triggerDeg: Float): ClickPlan? {
        val f = fit() ?: return null
        val effectMs = nowMs + leadMs.toLong()
        val angleAtEffect = f.angleAt(effectMs)
        val omega = f.omegaDegPerSec.toFloat()

        val remaining: Float = if (omega > 0f) {
            val r = 360f - angleAtEffect
            if (r >= 360f) 0f else r
        } else {
            angleAtEffect
        }
        val speedAbs = abs(omega)
        val etaMs = if (speedAbs > 1f) remaining / speedAbs * 1000f else Float.MAX_VALUE
        return ClickPlan(
            shouldClick = remaining <= triggerDeg,
            etaMs = etaMs,
            angleAtEffect = angleAtEffect,
            remainingDeg = remaining
        )
    }
}
