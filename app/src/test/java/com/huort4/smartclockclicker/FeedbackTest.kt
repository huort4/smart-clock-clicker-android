package com.huort4.smartclockclicker

import com.huort4.smartclockclicker.engine.ClickEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests for the visible feedback of the test, power and floating buttons. */
class FeedbackTest {

    @Before
    fun setUp() {
        ClickEngine.settings = ClickerSettings()
        ClickEngine.powerOn()
        ClickEngine.setRunning(false)
        Diagnostics.lastError = null
    }

    @After
    fun tearDown() {
        ClickEngine.captureActive = false
        ClickEngine.powerOn()
        ClickEngine.setRunning(false)
        Diagnostics.lastError = null
    }

    @Test
    fun overlayTest_withoutPermission_isErrorWithMessage() {
        val fb = overlayTestFeedback(permissionGranted = false, shown = false, error = null)
        assertTrue(fb.isError)
        assertTrue(fb.text.contains("اجازه"))
    }

    @Test
    fun overlayTest_shown_isSuccess() {
        val fb = overlayTestFeedback(permissionGranted = true, shown = true, error = null)
        assertFalse(fb.isError)
        assertTrue(fb.text.contains("✔"))
    }

    @Test
    fun overlayTest_notShown_containsOverlayError() {
        val fb = overlayTestFeedback(true, false, "BadTokenException: Unable to add window")
        assertTrue(fb.isError)
        assertTrue(fb.text.contains("BadTokenException"))
    }

    @Test
    fun overlayTest_notShownWithoutError_hasDefaultMessage() {
        val fb = overlayTestFeedback(true, false, null)
        assertTrue(fb.isError)
        assertTrue(fb.text.isNotBlank())
        assertFalse(fb.text.endsWith("null"))
        assertFalse(fb.text.trim().endsWith(":"))
    }

    @Test
    fun powerOff_feedbackIsSuccess() {
        val fb = powerOffFeedback()
        assertFalse(fb.isError)
        assertTrue(fb.text.contains("خاموش"))
    }

    @Test
    fun powerOn_feedbackMentionsAccessibilityWhenDisconnected() {
        val on = powerOnFeedback(accessibilityConnected = true)
        assertFalse(on.isError)
        assertTrue(on.text.contains("روشن"))

        val warn = powerOnFeedback(accessibilityConnected = false)
        assertTrue(warn.text.contains("دسترس‌پذیری"))
    }

    @Test
    fun floatingToggle_offEngine_isError() {
        ClickEngine.shutdown()
        val fb = floatingToggleFeedback(ClickEngine.powered, ClickEngine.running)
        assertTrue(fb.isError)
        assertTrue(fb.text.contains("خاموش"))
    }

    @Test
    fun floatingToggle_runningAndStopped_haveFeedback() {
        ClickEngine.setRunning(true)
        val started = floatingToggleFeedback(ClickEngine.powered, ClickEngine.running)
        assertFalse(started.isError)
        assertTrue(started.text.contains("شروع"))

        ClickEngine.setRunning(false)
        val stopped = floatingToggleFeedback(ClickEngine.powered, ClickEngine.running)
        assertFalse(stopped.isError)
        assertTrue(stopped.text.contains("متوقف"))
    }

    @Test
    fun failureFeedback_includesExceptionNameAndMessage() {
        val fb = failureFeedback("تست دکمه شناور", IllegalStateException("boom"))
        assertTrue(fb.isError)
        assertTrue(fb.text.contains("IllegalStateException"))
        assertTrue(fb.text.contains("boom"))
    }

    @Test
    fun recordFeedback_errorGoesToLastError() {
        val fb = overlayTestFeedback(true, false, "window rejected")
        recordFeedback("تست دکمه شناور", fb)
        val err = Diagnostics.lastError
        assertNotNull(err)
        assertTrue(err!!.contains("window rejected"))
    }

    @Test
    fun recordFeedback_successDoesNotSetLastError_andIsLogged() {
        assertNull(Diagnostics.lastError)
        recordFeedback("خاموش کردن", powerOffFeedback())
        assertNull(Diagnostics.lastError)
        assertTrue(Diagnostics.recentLog().contains("کلیکر خاموش شد"))
    }

    @Test
    fun toggleRunning_worksOnlyWhenPowered() {
        ClickEngine.shutdown()
        assertFalse(ClickEngine.toggleRunning())
        assertFalse(ClickEngine.running)

        ClickEngine.powerOn()
        assertTrue(ClickEngine.toggleRunning())
        assertTrue(ClickEngine.running)
        assertFalse(ClickEngine.toggleRunning())
        assertFalse(ClickEngine.running)
        assertEquals("متوقف شد", ClickEngine.statusText)
    }
}
