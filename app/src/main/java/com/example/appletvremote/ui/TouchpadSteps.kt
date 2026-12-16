package com.example.appletvremote.ui

import com.example.appletvremote.protocol.companion.Button
import kotlin.math.abs

/**
 * Turns finger travel on the phone pad into discrete HID direction steps.
 *
 * Touch-sample streaming is deliberately not used for focus navigation. tvOS
 * applies its own inertia to `_hidT` touch streams, and in practice that can
 * turn a visually-left swipe into a right rebound (the same reason the
 * senshinya/apple-tv-remote-control Android remote navigates with deterministic
 * HID direction steps instead of touch samples). HID direction presses are
 * exactly what the on-screen D-pad sends, so a swipe moves the focus the same
 * way the buttons do — only in the direction the finger actually travelled,
 * with no velocity, no momentum and no rebound.
 *
 * The reducer works in real time: every movement since the previous step is
 * accumulated, and once the dominant axis has moved [stepPx] a step is emitted
 * and that much is subtracted from the accumulator. Reversing the finger
 * mid-drag therefore emits steps the other way after the same amount of travel.
 * It can never emit a step opposite to the finger's net movement over the last
 * [stepPx] pixels, which is what makes the reverse jump impossible.
 */
class TouchpadSteps(
    private val stepPx: Float,
    private val axisTieEpsilonPx: Float = 0f,
) {
    private var pendingX = 0f
    private var pendingY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var active = false

    /** Begin a gesture at the touch-down position. */
    fun begin(x: Float, y: Float) {
        active = true
        lastX = x
        lastY = y
        pendingX = 0f
        pendingY = 0f
    }

    /**
     * Feed the tracked pointer's new position. Returns the direction steps to
     * send, in order. The accumulator starts at the touch-down point, so the
     * travel that commits the gesture is part of the first step.
     */
    fun move(x: Float, y: Float): List<Button> {
        if (!active) return emptyList()
        pendingX += x - lastX
        pendingY += y - lastY
        lastX = x
        lastY = y
        return drain()
    }

    /** Forget the gesture (the finger lifted or the pointer was cancelled). */
    fun cancel() {
        active = false
        pendingX = 0f
        pendingY = 0f
    }

    private fun drain(): List<Button> {
        var steps: MutableList<Button>? = null
        while (true) {
            val horizontal = abs(pendingX) + axisTieEpsilonPx >= abs(pendingY)
            val progress = if (horizontal) abs(pendingX) else abs(pendingY)
            if (progress < stepPx) break

            val button = if (horizontal) {
                if (pendingX >= 0f) Button.RIGHT else Button.LEFT
            } else {
                if (pendingY >= 0f) Button.DOWN else Button.UP
            }
            if (steps == null) steps = ArrayList()
            steps += button

            if (horizontal) {
                pendingX -= if (pendingX >= 0f) stepPx else -stepPx
            } else {
                pendingY -= if (pendingY >= 0f) stepPx else -stepPx
            }
        }
        return steps ?: emptyList()
    }
}
