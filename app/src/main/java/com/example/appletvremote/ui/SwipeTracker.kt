package com.example.appletvremote.ui

import com.example.appletvremote.protocol.companion.TouchPhase
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One sample of the virtual finger, in the Companion protocol's 0..1000 space. */
data class SwipeSample(val x: Int, val y: Int, val phase: TouchPhase)

/**
 * Turns finger travel on the phone's pad, in pixels, into the touch samples the
 * Apple TV expects.
 *
 * The beginning of a swipe is the hard part. A thumb does not start moving the
 * way it ends: while it flattens against the glass its contact patch first
 * slides a few millimetres **against** the intended direction, and only then
 * does the real swipe begin. Forwarded straight through, tvOS moves the focus
 * the wrong way for a row or two and then back — the jerk that shows up on
 * short swipes up and left, where there is usually room to move backwards.
 *
 * So the swipe is not forwarded the moment the finger leaves the tap dead
 * zone. The press lands in the middle of the TV's surface (harmless on its
 * own) and the travel is held back:
 *
 *  - **Arming.** Nothing is sent until the net travel from the commit point is
 *    [armConfirmPx] and the latest sample still moves the way the net points.
 *    Waiting for a timeout instead let a slow roll of the contact patch arm the
 *    swipe; requiring the full distance makes the direction trustworthy. Only
 *    a [firstStepCapPx] part of that displacement is then forwarded, so a long
 *    confirmation does not turn into one oversized jump of the focus.
 *  - **Roll.** If the finger turns around before the direction is confirmed,
 *    the travel before the turn was the contact patch sliding under a
 *    flattening thumb, not the swipe. The arming origin moves to the turn, so
 *    that stretch is neither sent nor subtracted from the real swipe. A
 *    reversed finger then needs only [flushMinPx] to confirm, because the turn
 *    itself already proved the direction.
 *  - **Lifting early.** A flick can end before its direction settles. The lift
 *    proves the touch was a swipe rather than a tap, so the withheld travel is
 *    forwarded as a final HOLD instead of ending as a press that goes nowhere.
 *  - **Direction lock.** Afterwards, movement against the chosen direction is
 *    withheld and counted, so a wobble mid-swipe cannot drag the focus back. A
 *    deliberate reversal — more than [reverseConfirmPx] against the direction —
 *    flips the lock and gives the withheld travel back.
 *  - **Sampling.** At most one sample per [holdIntervalNs], and only once the
 *    accepted point has moved [minStepUnits] from the last one, so a slow swipe
 *    is neither swallowed nor turned into a burst of tiny jumps. The skipped
 *    distance is accumulated, not discarded.
 *
 * Reaching an edge stops the virtual finger there instead of ending the
 * touch: the coordinate space ends at 0..1000, but the physical finger has not
 * lifted, so a drag can turn around and come back. Ending the stream at the
 * edge made a right-then-left swipe inside one touch impossible — the left
 * half was ignored because the TV had already been told the finger was up.
 */
class SwipeTracker(
    private val unitsPerPx: Float,
    private val armConfirmPx: Float,
    private val firstStepCapPx: Float,
    private val flushMinPx: Float,
    private val reverseConfirmPx: Float,
    private val holdIntervalNs: Long,
    private val minStepUnits: Float,
) {
    private var touching = false
    private var released = false

    // The virtual finger, in protocol units.
    private var sendX = CENTRE.toFloat()
    private var sendY = CENTRE.toFloat()
    private var emittedX = CENTRE.toFloat()
    private var emittedY = CENTRE.toFloat()
    private var lastEmitNs = 0L

    // The last finger sample, in pixels.
    private var fingerX = 0f
    private var fingerY = 0f

    // The last sample that actually moved, used to judge the direction at
    // lift: an UP event repeats the last position, so its zero delta must not
    // be mistaken for a finger that agrees with whatever net travel it left.
    private var moveX = 0f
    private var moveY = 0f

    // Arming: where the measurement starts, and the extreme reached since.
    private var arming = false
    private var armX = 0f
    private var armY = 0f
    private var armReversed = false
    private var armExtremeX = 0f
    private var armExtremeY = 0f
    private var turnPx = 0f

    // Locked direction as a unit vector, and travel withheld against it.
    private var dirX = 0f
    private var dirY = 0f
    private var withheldPx = 0f

    /** Whether the TV still holds a finger down, so a RELEASE is owed. */
    val isTouching: Boolean get() = touching && !released

    /**
     * The finger has committed to a swipe at [x],[y] px, after the tap dead
     * zone. Returns the PRESS that puts the virtual finger in the middle of
     * the surface.
     */
    fun begin(x: Float, y: Float, nowNs: Long): SwipeSample {
        touching = true
        released = false
        fingerX = x
        fingerY = y
        armX = x
        armY = y
        arming = true
        dirX = 0f
        dirY = 0f
        withheldPx = 0f
        moveX = 0f
        moveY = 0f
        armReversed = false
        armExtremeX = x
        armExtremeY = y
        turnPx = 0f
        lastEmitNs = nowNs
        return SwipeSample(CENTRE, CENTRE, TouchPhase.PRESS)
    }

    /** Feed one finger position. Returns a sample to send, if any. */
    fun move(x: Float, y: Float, nowNs: Long): SwipeSample? {
        if (!isTouching) return null
        val dx = x - fingerX
        val dy = y - fingerY
        fingerX = x
        fingerY = y
        if (arming && (dx != 0f || dy != 0f)) {
            val netX = x - armX
            val netY = y - armY
            val net = hypot(netX, netY)
            if (net > 0f) {
                // Movement back toward the arming origin means the contact
                // patch is no longer sliding under a flattening thumb. A few
                // pixels can be jitter, so wait for a real turn before
                // restarting the measurement at the extreme.
                val along = (dx * netX + dy * netY) / net
                if (along < 0f) {
                    turnPx += -along
                    if (turnPx >= flushMinPx) {
                        armX = armExtremeX
                        armY = armExtremeY
                        armReversed = true
                        turnPx = 0f
                        armExtremeX = x
                        armExtremeY = y
                    }
                } else {
                    turnPx = 0f
                    armExtremeX = x
                    armExtremeY = y
                }
            }
        }
        if (dx != 0f || dy != 0f) {
            moveX = dx
            moveY = dy
        }
        return if (arming) arm(x, y, nowNs) else follow(dx, dy, nowNs)
    }

    /**
     * The finger lifted. Returns the samples still owed to the TV.
     *
     * A swipe that lifts while its direction was still being confirmed used to
     * end as a bare PRESS and RELEASE in the centre: the whole gesture was
     * swallowed and a quick flick did nothing. Since the lift proves the touch
     * was not a tap, the travel held back for confirmation is forwarded now,
     * followed by the RELEASE.
     */
    fun end(nowNs: Long): List<SwipeSample> {
        if (!isTouching) return emptyList()
        val out = ArrayList<SwipeSample>(2)
        if (arming) {
            // Never leave a short swipe as a press that goes nowhere.
            flushPending(nowNs)?.let(out::add)
        }
        if (!released) {
            released = true
            out += SwipeSample(
                sendX.coerceIn(0f, RANGE_UNITS).roundToInt(),
                sendY.coerceIn(0f, RANGE_UNITS).roundToInt(),
                TouchPhase.RELEASE,
            )
        }
        touching = false
        return out
    }

    /**
     * Hold the travel back until the direction is trustworthy.
     *
     * The first direction of a touch is deliberately hard to confirm: a thumb
     * flattens into the glass and drags the contact patch a few millimetres
     * before the real swipe starts. Waiting only for time let that roll arm
     * the swipe, so this waits for the full distance instead. A turn resets the
     * origin and confirms much sooner, because there the roll is already over.
     */
    private fun arm(x: Float, y: Float, nowNs: Long): SwipeSample? {
        val netX = x - armX
        val netY = y - armY
        val net = hypot(netX, netY)
        val confirmPx = if (armReversed) flushMinPx else armConfirmPx
        // The latest real movement has to point the same way as the net: while
        // the thumb is still rolling backwards the two disagree, and that is
        // exactly the moment not to trust the net.
        if (net < confirmPx || !settled(netX, netY)) return null
        return confirm(netX, netY, net, nowNs)
    }

    /**
     * Confirmation at lift: the touch is over, so the withheld travel is
     * forwarded if it is worth moving for and the last real movement agrees.
     */
    private fun flushPending(nowNs: Long): SwipeSample? {
        val netX = fingerX - armX
        val netY = fingerY - armY
        val net = hypot(netX, netY)
        if (net < flushMinPx) return null
        // Never trust a net that the last real movement contradicts: this is
        // the roll of a thumb that is being lifted, not a swipe.
        if (!settled(netX, netY)) return null
        return confirm(netX, netY, net, nowNs)
    }

    /**
     * Lock the direction and forward the withheld travel.
     *
     * Only a capped part of the first step is forwarded. Confirming the
     * direction now takes enough travel to outlast the roll; sending all of it
     * as one jump would make a short swipe overshoot the focus.
     */
    private fun confirm(
        netX: Float,
        netY: Float,
        net: Float,
        nowNs: Long,
    ): SwipeSample? {
        arming = false
        dirX = netX / net
        dirY = netY / net
        val step = net.coerceAtMost(firstStepCapPx)
        sendX = (sendX + dirX * step * unitsPerPx).coerceIn(0f, RANGE_UNITS)
        sendY = (sendY + dirY * step * unitsPerPx).coerceIn(0f, RANGE_UNITS)
        return publish(nowNs, force = true)
    }

    /** Whether the last movement the finger made agrees with the net travel. */
    private fun settled(netX: Float, netY: Float): Boolean {
        // No movement at all since the commit point says nothing: hold back.
        if (moveX == 0f && moveY == 0f) return false
        return moveX * netX + moveY * netY > 0f
    }

    /** Follow the finger along the locked direction. */
    private fun follow(dx: Float, dy: Float, nowNs: Long): SwipeSample? {
        val along = dx * dirX + dy * dirY
        var accepted = 0f
        if (along >= 0f) {
            withheldPx = 0f
            accepted = along
        } else {
            withheldPx += -along
            if (withheldPx >= reverseConfirmPx) {
                // A real reversal, not a wobble: turn the lock and give back
                // the travel that was withheld while it looked like one.
                dirX = -dirX
                dirY = -dirY
                accepted = withheldPx
                withheldPx = 0f
            }
        }
        // Perpendicular travel always passes, so curves and diagonals keep
        // working instead of being flattened onto one axis.
        val perp = -dx * dirY + dy * dirX
        val moveX = (accepted * dirX - perp * dirY) * unitsPerPx
        val moveY = (accepted * dirY + perp * dirX) * unitsPerPx
        if (moveX == 0f && moveY == 0f) return null
        // Clamp here, not only when publishing: the physical finger may keep
        // sliding past the virtual edge, and that overshoot must not have to
        // be undone before a reversal moves the focus back.
        sendX = (sendX + moveX).coerceIn(0f, RANGE_UNITS)
        sendY = (sendY + moveY).coerceIn(0f, RANGE_UNITS)
        return publish(nowNs, force = false)
    }

    /** Emit the pending position, throttled and filtered. */
    private fun publish(nowNs: Long, force: Boolean): SwipeSample? {
        if (!force && nowNs - lastEmitNs < holdIntervalNs) return null
        val moved = hypot(sendX - emittedX, sendY - emittedY)
        if (moved == 0f || moved < minStepUnits) return null
        emittedX = sendX
        emittedY = sendY
        lastEmitNs = nowNs
        return SwipeSample(sendX.roundToInt(), sendY.roundToInt(), TouchPhase.HOLD)
    }

    private companion object {
        /** Side of the virtual surface, in protocol units. */
        const val RANGE_UNITS = 1000f

        /** Where every gesture starts: the middle of the virtual surface. */
        const val CENTRE = 500
    }
}
