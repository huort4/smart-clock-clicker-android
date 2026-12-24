package com.huort4.smartclockclicker

import com.huort4.smartclockclicker.detector.ArrayPixelSource
import com.huort4.smartclockclicker.detector.ClockHandDetector
import com.huort4.smartclockclicker.detector.HandDetection
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Tests the hand detector with sample clock images:
 *  - dark theme (white hand): near 12 and far from 12
 *  - light theme (black hand): near 12 and far from 12
 */
class ClockHandDetectorTest {

    private fun detect(pixels: IntArray, whiteHand: Boolean): HandDetection? {
        return ClockHandDetector.detect(
            source = ArrayPixelSource(pixels, TestClockImages.SIZE, TestClockImages.SIZE),
            centerX = TestClockImages.CENTER,
            centerY = TestClockImages.CENTER,
            radius = TestClockImages.RADIUS,
            params = ClockHandDetector.Params(whiteHand = whiteHand)
        )
    }

    @Test
    fun darkTheme_whiteHand_nearTwelve() {
        val d = detect(TestClockImages.near12Dark(), whiteHand = true)
        assertNotNull("hand must be found", d)
        assertTrue("expected ~4 deg, got ${d!!.angleDeg}", abs(d.angleDeg - 4f) <= 2f)
        assertTrue(
            "must be within 5 deg of 12, got ${ClockHandDetector.distanceToTwelve(d.angleDeg)}",
            ClockHandDetector.distanceToTwelve(d.angleDeg) <= 5f
        )
    }

    @Test
    fun darkTheme_whiteHand_farFromTwelve() {
        val d = detect(TestClockImages.farDark(), whiteHand = true)
        assertNotNull("hand must be found", d)
        assertTrue("expected ~95 deg, got ${d!!.angleDeg}", abs(d.angleDeg - 95f) <= 2f)
        assertTrue("must be far from 12", ClockHandDetector.distanceToTwelve(d.angleDeg) > 5f)
    }

    @Test
    fun lightTheme_blackHand_nearTwelve() {
        val d = detect(TestClockImages.near12Light(), whiteHand = false)
        assertNotNull("hand must be found", d)
        val err = abs(d!!.angleDeg - 357f).let { minOf(it, 360f - it) }
        assertTrue("expected ~357 deg, got ${d.angleDeg}", err <= 2f)
        assertTrue(
            "must be within 5 deg of 12, got ${ClockHandDetector.distanceToTwelve(d.angleDeg)}",
            ClockHandDetector.distanceToTwelve(d.angleDeg) <= 5f
        )
    }

    @Test
    fun lightTheme_blackHand_farFromTwelve() {
        val d = detect(TestClockImages.farLight(), whiteHand = false)
        assertNotNull("hand must be found", d)
        assertTrue("expected ~210 deg, got ${d!!.angleDeg}", abs(d.angleDeg - 210f) <= 2f)
        assertTrue("must be far from 12", ClockHandDetector.distanceToTwelve(d.angleDeg) > 5f)
    }

    @Test
    fun wrongColorSetting_findsNothing() {
        // White-hand setting on a light clock face: the whole face matches, so there is no hand peak.
        val d = detect(TestClockImages.near12Light(), whiteHand = true)
        assertNull("no hand should be reported with the wrong theme", d)
    }

    @Test
    fun distanceToTwelve_isSymmetric() {
        assertTrue(ClockHandDetector.distanceToTwelve(0f) == 0f)
        assertTrue(ClockHandDetector.distanceToTwelve(355f) == 5f)
        assertTrue(ClockHandDetector.distanceToTwelve(5f) == 5f)
        assertTrue(ClockHandDetector.distanceToTwelve(180f) == 180f)
    }
}
