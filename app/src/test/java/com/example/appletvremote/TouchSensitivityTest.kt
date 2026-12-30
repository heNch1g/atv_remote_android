package com.example.appletvremote

import org.junit.Assert.assertEquals
import org.junit.Test

/** The touchpad sensitivity slider maps to a 4 dp grid inside 8..64 dp. */
class TouchSensitivityTest {

    @Test
    fun normalizesToTheSliderGrid() {
        assertEquals(8f, TouchSensitivity.normalize(1f))
        assertEquals(8f, TouchSensitivity.normalize(8f))
        assertEquals(12f, TouchSensitivity.normalize(10f))
        assertEquals(16f, TouchSensitivity.normalize(14f))
        assertEquals(24f, TouchSensitivity.normalize(24f))
        assertEquals(28f, TouchSensitivity.normalize(26f))
        assertEquals(64f, TouchSensitivity.normalize(100f))
        assertEquals(64f, TouchSensitivity.normalize(64f))
        assertEquals(24f, TouchSensitivity.normalize(Float.NaN))
        assertEquals(24f, TouchSensitivity.normalize(Float.POSITIVE_INFINITY))
    }

    @Test
    fun theRangeAndDefaultAreOnTheGrid() {
        assertEquals(24f, TouchSensitivity.DEFAULT_STEP_DP)
        assertEquals(0f, TouchSensitivity.MIN_STEP_DP % TouchSensitivity.STEP_INCREMENT_DP)
        assertEquals(0f, TouchSensitivity.MAX_STEP_DP % TouchSensitivity.STEP_INCREMENT_DP)
        assertEquals(13, TouchSensitivity.SLIDER_STEPS)
    }
}
