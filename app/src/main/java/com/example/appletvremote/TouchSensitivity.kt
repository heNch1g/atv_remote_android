package com.example.appletvremote

import kotlin.math.roundToInt

/**
 * How far the finger must travel across the touchpad before one HID direction
 * step is sent. Smaller means a more sensitive pad: more focus steps per swipe.
 *
 * The value is stored in dp and kept on a 4 dp grid so the settings slider has
 * a small, predictable set of positions. [DEFAULT_STEP_DP] matches the 24 dp
 * step the touchpad shipped with.
 */
object TouchSensitivity {

    const val MIN_STEP_DP = 16f
    const val MAX_STEP_DP = 40f
    const val STEP_INCREMENT_DP = 4f
    const val DEFAULT_STEP_DP = 24f

    /** Slider positions between the endpoints; 16..40 in 4 dp steps is 7 values. */
    const val SLIDER_STEPS =
        ((MAX_STEP_DP - MIN_STEP_DP) / STEP_INCREMENT_DP).toInt() - 1

    fun normalize(dp: Float): Float {
        val safe = if (dp.isFinite()) dp else DEFAULT_STEP_DP
        val snapped = (safe / STEP_INCREMENT_DP).roundToInt() * STEP_INCREMENT_DP
        return snapped.coerceIn(MIN_STEP_DP, MAX_STEP_DP)
    }
}
