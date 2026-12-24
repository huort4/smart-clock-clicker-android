package com.huort4.smartclockclicker

import com.huort4.smartclockclicker.detector.ArrayPixelSource
import com.huort4.smartclockclicker.engine.ClickEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests for the power off / power on controls. */
class ClickEnginePowerTest {

    @Before
    fun setUp() {
        ClickEngine.settings = ClickerSettings()
        ClickEngine.captureActive = false
        ClickEngine.powerOn()
        ClickEngine.setRunning(false)
    }

    @After
    fun tearDown() {
        ClickEngine.captureActive = false
        ClickEngine.powerOn()
        ClickEngine.setRunning(false)
    }

    private fun greenFrame(): ArrayPixelSource {
        val pixels = IntArray(16 * 16) { 0xFF00C853.toInt() }
        return ArrayPixelSource(pixels, 16, 16)
    }

    @Test
    fun shutdown_stopsRunningRound_andSetsOffStatus() {
        ClickEngine.setRunning(true)
        assertTrue(ClickEngine.running)
        ClickEngine.shutdown()
        assertFalse(ClickEngine.powered)
        assertFalse(ClickEngine.running)
        assertEquals("کلیکر خاموش است", ClickEngine.statusText)
    }

    @Test
    fun setRunning_cannotStartWhenPoweredOff() {
        ClickEngine.shutdown()
        ClickEngine.setRunning(true)
        assertFalse(ClickEngine.running)
        assertEquals("کلیکر خاموش است", ClickEngine.statusText)
    }

    @Test
    fun powerOn_allowsStartAgain() {
        ClickEngine.shutdown()
        ClickEngine.powerOn()
        assertTrue(ClickEngine.powered)
        assertFalse(ClickEngine.running)
        assertEquals("کلیکر روشن شد — دکمه شناور ▶ را بزنید", ClickEngine.statusText)
        ClickEngine.setRunning(true)
        assertTrue(ClickEngine.running)
    }

    @Test
    fun offEngine_ignoresGreenFrames() {
        ClickEngine.settings = ClickerSettings(stopX = 8, stopY = 8, autoStart = false)
        ClickEngine.captureActive = true
        ClickEngine.setRunning(true)
        ClickEngine.shutdown()
        ClickEngine.onFrame(1000L, greenFrame())
        assertEquals("کلیکر خاموش است", ClickEngine.statusText)
        assertFalse(ClickEngine.running)
    }

    @Test
    fun onEngine_stillReactsToGreenFrames() {
        ClickEngine.settings = ClickerSettings(stopX = 8, stopY = 8, autoStart = false)
        ClickEngine.captureActive = true
        ClickEngine.setRunning(true)
        ClickEngine.onFrame(1000L, greenFrame())
        assertEquals("دور فعال است — ردیابی عقربه", ClickEngine.statusText)
    }
}
