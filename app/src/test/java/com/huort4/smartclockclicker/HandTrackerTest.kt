package com.huort4.smartclockclicker

import com.huort4.smartclockclicker.detector.HandTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the frame fitting and click planning with a simulated hand.
 * Real game speed: about 138 deg/s.
 */
class HandTrackerTest {

    private val speed = 138.0         // deg/s, from the desktop tests
    private val leadMs = 80f          // gesture delay
    private val triggerDeg = 5f       // allowed error

    private fun run(clockwise: Boolean, startAngle: Float, frameMs: Long): Triple<Long, Float, Float>? {
        val tracker = HandTracker()
        var clickedAt = -1L
        var angleAtEffect = 0f
        var omega = 0f
        var t = 1000L
        while (t < 1000L + 2500L) {
            val elapsed = (t - 1000L) / 1000.0
            val angle = if (clockwise) {
                ((startAngle + speed * elapsed) % 360.0 + 360.0) % 360.0
            } else {
                ((startAngle - speed * elapsed) % 360.0 + 360.0) % 360.0
            }
            tracker.add(t, angle.toFloat())
            val plan = tracker.planClick(t, leadMs, triggerDeg)
            if (clickedAt < 0 && plan != null && plan.shouldClick) {
                clickedAt = t
                angleAtEffect = plan.angleAtEffect
                omega = tracker.fit()!!.omegaDegPerSec.toFloat()
            }
            t += frameMs
        }
        if (clickedAt < 0) return null
        return Triple(clickedAt, angleAtEffect, omega)
    }

    @Test
    fun clockwise138_clickLandsWithinToleranceOfTwelve() {
        // Start the hand at 300 deg (60 deg before 12), moving clockwise.
        val res = run(clockwise = true, startAngle = 300f, frameMs = 16L)
        assertNotNull("planner must fire a click", res)
        val (clickAt, angleAtEffect, omega) = res!!
        val remaining = (360f - angleAtEffect) % 360f
        assertTrue("effect angle should be just before 12, got $angleAtEffect", remaining in 0f..triggerDeg)
        assertTrue("click must fire within 1 second, fired at ${clickAt - 1000} ms", clickAt - 1000L < 1000L)
        assertEquals(138f, omega, 3f)
    }

    @Test
    fun counterClockwise138_clickLandsWithinToleranceOfTwelve() {
        // Start at 60 deg (60 deg before 12 when moving counter-clockwise).
        val res = run(clockwise = false, startAngle = 60f, frameMs = 16L)
        assertNotNull("planner must fire a click", res)
        val (_, angleAtEffect, omega) = res!!
        assertTrue("effect angle should be just after 12 (small angle), got $angleAtEffect", angleAtEffect in 0f..triggerDeg)
        assertEquals(-138f, omega, 3f)
    }

    @Test
    fun thirtyFps_clickLandsWithinToleranceOfTwelve() {
        val res = run(clockwise = true, startAngle = 300f, frameMs = 33L)
        assertNotNull("planner must fire a click at 30 fps", res)
        val remaining = (360f - res!!.second) % 360f
        assertTrue("remaining $remaining must be within $triggerDeg", remaining in 0f..triggerDeg)
    }

    @Test
    fun noClickWhenHandIsFarFromTwelve() {
        val tracker = HandTracker()
        var t = 0L
        while (t <= 200L) {
            val angle = 100f + (138f * t / 1000f) // 100 -> 127.6 deg, far from 12
            tracker.add(t, angle)
            val plan = tracker.planClick(t, leadMs, triggerDeg)
            assertTrue("must not click far from 12", plan == null || !plan.shouldClick)
            t += 16L
        }
    }

    @Test
    fun fitNeedsEnoughSamples() {
        val tracker = HandTracker()
        tracker.add(0L, 10f)
        tracker.add(16L, 12f)
        assertNull("two samples are not enough", tracker.fit())
        tracker.add(32L, 14f)
        assertNull("time span under 48 ms is not enough", tracker.fit())
        tracker.add(64L, 19f)
        assertNotNull("four samples over 64 ms are enough", tracker.fit())
    }

    @Test
    fun stationaryHandIsRejected() {
        val tracker = HandTracker()
        for (i in 0..5) tracker.add(i * 16L, 45f)
        assertNull("a still hand has no speed", tracker.fit())
    }
}
