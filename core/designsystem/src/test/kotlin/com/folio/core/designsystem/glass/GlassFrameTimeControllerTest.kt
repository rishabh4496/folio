package com.folio.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassFrameTimeControllerTest {
    @Test
    fun computesRollingMeanAndSwitchesToFallbackAboveBudget() {
        val controller = GlassFrameTimeController(sampleWindow = 3)

        assertEquals(10f, controller.recordFrameTime(10f), 0f)
        assertEquals(12f, controller.recordFrameTime(14f), 0f)
        assertEquals(14f, controller.recordFrameTime(18f), 0f)
        assertEquals(52f / 3f, controller.recordFrameTime(20f), 0.001f)

        assertTrue(controller.shouldUseDensityFallback(isEInk = false))
        assertEquals(52f / 3f, controller.meanFrameTimeMillis, 0.001f)
    }

    @Test
    fun einkUsesFallbackAndInvalidFrameTimesAreIgnored() {
        val controller = GlassFrameTimeController()

        assertFalse(controller.shouldUseDensityFallback(isEInk = false))
        assertTrue(controller.shouldUseDensityFallback(isEInk = true))
        assertEquals(0f, controller.recordFrameTime(Float.NaN), 0f)
        assertEquals(0f, controller.recordFrameTime(0f), 0f)
        assertEquals(0f, controller.meanFrameTimeMillis, 0f)
    }

    @Test
    fun exactlySixteenMillisecondsDoesNotTriggerSlowFrameFallback() {
        val controller = GlassFrameTimeController(sampleWindow = 4)
        repeat(4) { controller.recordFrameTime(16f) }

        assertFalse(controller.shouldUseDensityFallback(isEInk = false))
    }
}
