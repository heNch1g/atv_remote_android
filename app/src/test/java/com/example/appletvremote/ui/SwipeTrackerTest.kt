package com.example.appletvremote.ui

import com.example.appletvremote.protocol.companion.TouchPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behaviour of the swipe, checked without a phone or a TV.
 *
 * One unit of the virtual surface per pixel of finger travel, and the same
 * thresholds as [Touchpad]. The first tests are about the contact-patch roll at
 * the start of a touch, which used to move the focus the wrong way.
 */
class SwipeTrackerTest {

    private val centre = 500

    @Test
    fun aRollBeforeALeftSwipeIsNotForwarded() {
        val rig = Rig()
        rig.begin()
        // The contact patch slides right while the thumb flattens...
        rig.moveTo(210f, 200f)
        rig.moveTo(220f, 200f)
        rig.moveTo(230f, 200f)
        // ...and only then does the real swipe to the left begin.
        rig.moveTo(226f, 200f)
        rig.moveTo(216f, 200f)
        rig.moveTo(206f, 200f)
        rig.moveTo(196f, 200f)
        rig.moveTo(186f, 200f)
        rig.end()

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "the roll was forwarded: ${holds.map { it.x }}",
            holds.all { it.x <= centre },
        )
        // The 30 px roll is a dead zone; only the movement after the turn goes.
        assertEquals(centre - 10, holds.first().x)
    }

    @Test
    fun aRollBeforeADownwardSwipeIsNotForwarded() {
        val rig = Rig()
        rig.begin()
        rig.moveTo(200f, 210f)
        rig.moveTo(200f, 220f)
        rig.moveTo(200f, 230f)
        rig.moveTo(200f, 226f)
        rig.moveTo(200f, 216f)
        rig.moveTo(200f, 206f)
        rig.moveTo(200f, 196f)
        rig.moveTo(200f, 186f)
        rig.end()

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "the roll was forwarded: ${holds.map { it.y }}",
            holds.all { it.y <= centre },
        )
        assertEquals(centre - 10, holds.first().y)
    }

    @Test
    fun aLongRollThatConfirmsTheWrongWayStillCannotSendBackwards() {
        val rig = Rig()
        rig.begin()
        // A roll longer than the confirm distance arms the tracker to the
        // right. It must still not send anything: the first sample after the
        // real swipe starts is the one that flips the lock and goes left.
        rig.moveTo(240f, 200f)
        rig.moveTo(236f, 200f)
        rig.moveTo(230f, 200f)
        rig.moveTo(220f, 200f)
        rig.end()

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "a wrong arm sent a rightward sample: ${holds.map { it.x }}",
            holds.all { it.x <= centre },
        )
    }

    @Test
    fun theConfirmTravelIsADeadZone() {
        val rig = Rig()
        rig.begin()
        // 32 px confirms the direction, but none of it is forwarded.
        repeat(8) { step -> rig.moveTo(200f - 4f * (step + 1), 200f) }
        assertTrue(
            "the dead zone was forwarded: ${rig.samples.map { it.x }}",
            rig.samples.none { it.phase == TouchPhase.HOLD },
        )

        // The first relative sample after it is small, not a 32 px jump.
        rig.moveTo(164f, 200f)
        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertEquals(1, holds.size)
        assertEquals(centre - 4, holds.first().x)
    }

    @Test
    fun theFirstForwardedMovementIsTheSameInAllFourDirections() {
        val directions = listOf(
            -1f to 0f, // left
            1f to 0f, // right
            0f to -1f, // up
            0f to 1f, // down
        )
        for ((dirX, dirY) in directions) {
            val rig = Rig()
            rig.begin()
            // Eight samples of four pixels reach the dead-zone edge; the
            // ninth is the first relative movement.
            repeat(9) { step ->
                val travel = 4f * (step + 1)
                rig.moveTo(200f + dirX * travel, 200f + dirY * travel)
            }
            val first = rig.samples.first { it.phase == TouchPhase.HOLD }
            assertEquals("x for $dirX/$dirY", (centre + dirX * 4f).toInt(), first.x)
            assertEquals("y for $dirX/$dirY", (centre + dirY * 4f).toInt(), first.y)
        }
    }

    @Test
    fun aFlickThatLiftsWhileArmingStillMovesTheFocus() {
        val rig = Rig()
        rig.begin()
        // Seven pixels: too short to confirm, but the lift must not swallow it.
        rig.moveTo(193f, 200f, afterNs = 20_000_000L)
        rig.end(afterNs = 10_000_000L)

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertEquals(1, holds.size)
        assertEquals(centre - 7, holds.single().x)
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        assertEquals(holds.single().x, rig.samples.last().x)
    }

    @Test
    fun aOneSampleFlickIsForwardedWithACap() {
        val rig = Rig()
        rig.begin()
        // The whole flick arrives in one sample: it confirms but sends no
        // relative movement, so the lift owes a capped step.
        rig.moveTo(160f, 200f)
        rig.end()

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertEquals(1, holds.size)
        assertEquals(centre - 16, holds.single().x)
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
    }

    @Test
    fun aTinyDriftOnlyEverBecomesAReleaseInTheCentre() {
        val rig = Rig()
        rig.begin()
        rig.moveTo(201f, 200f)
        rig.moveTo(199f, 201f)
        rig.moveTo(202f, 198f)
        rig.moveTo(200f, 200f)
        rig.end()

        assertEquals(2, rig.samples.size)
        assertEquals(TouchPhase.PRESS, rig.samples[0].phase)
        assertEquals(centre, rig.samples[0].x)
        assertEquals(TouchPhase.RELEASE, rig.samples[1].phase)
        assertEquals(centre, rig.samples[1].x)
        assertEquals(centre, rig.samples[1].y)
    }

    @Test
    fun aWobbleMidSwipeIsHeldBackUntilTheFingerReturns() {
        val rig = Rig()
        rig.begin()
        repeat(8) { step -> rig.moveTo(200f - 4f * (step + 1), 200f) }
        rig.moveTo(164f, 200f) // first relative sample after the dead zone
        rig.samples.clear()

        // Three pixels back the way the finger came: below the reversal
        // threshold, so nothing is sent at all.
        rig.moveTo(167f, 200f)
        assertTrue(rig.samples.isEmpty())

        // Carrying on left counts from where the finger had reached.
        rig.moveTo(161f, 200f)
        assertEquals(1, rig.samples.size)
        assertEquals(centre - 10, rig.samples[0].x)
    }

    @Test
    fun aDeliberateReversalTurnsTheFingerAround() {
        val rig = Rig()
        rig.begin()
        repeat(8) { step -> rig.moveTo(200f - 4f * (step + 1), 200f) }
        rig.moveTo(164f, 200f)
        val before = rig.samples.last().x

        // Eight pixels back: a real reversal, so the lock flips.
        rig.moveTo(172f, 200f)
        val after = rig.samples.last()
        assertEquals(TouchPhase.HOLD, after.phase)
        assertTrue("the finger did not turn around: $before -> ${after.x}", after.x > before)
    }

    @Test
    fun aSlowSwipeIsForwardedAfterTheConfirmDistance() {
        val rig = Rig()
        rig.begin()
        rig.samples.clear()
        // One pixel every 16 ms. Nothing goes out through the dead zone...
        repeat(32) { step -> rig.moveTo(200f - (step + 1), 200f) }
        assertTrue(rig.samples.isEmpty())

        // ...and the relative movement starts afterwards.
        repeat(4) { step -> rig.moveTo(167f - step, 200f) }
        assertEquals(1, rig.samples.size)
        assertEquals(centre - 4, rig.samples[0].x)
    }

    @Test
    fun aSlowSwipeKeepsItsPostConfirmTravel() {
        val rig = Rig()
        rig.begin()
        // One pixel per sample, sixty samples: the 32 px dead zone is not
        // forwarded, but everything after it is, without loss.
        var x = 200f
        repeat(60) {
            x -= 1f
            rig.moveTo(x, 200f)
        }
        rig.end()
        assertEquals(centre - 28, rig.samples.last().x)
    }

    @Test
    fun theEdgeStopsTheFingerWithoutEndingTheTouch() {
        val rig = Rig()
        rig.begin()
        var x = 200f
        // Confirm the swipe, then run far past the virtual edge.
        while (x > -400f) {
            x -= 20f
            rig.moveTo(x, 200f)
        }

        val last = rig.samples.last()
        assertEquals(TouchPhase.HOLD, last.phase)
        assertEquals(0, last.x)
        assertTrue("the edge ended the touch", rig.tracker.isTouching)

        // Coming back is immediate: the overshoot past the edge is not stored.
        rig.moveTo(x + 10f, 200f)
        assertEquals(10, rig.samples.last().x)
    }

    @Test
    fun theSurvivingSamplesKeepTheirOrderAndPhase() {
        val rig = Rig()
        rig.begin()
        repeat(30) { step -> rig.moveTo(200f - 5f * (step + 1), 200f) }
        rig.end()

        assertTrue(rig.samples.any { it.phase == TouchPhase.PRESS })
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue(holds.zipWithNext().all { (a, b) -> b.x < a.x })
    }

    @Test
    fun liftingAfterARollDoesNotMoveTheFocusBackwards() {
        val rig = Rig()
        rig.begin()
        // A backwards slide shorter than a turn: jitter, not a new direction.
        rig.moveTo(206f, 200f, afterNs = 20_000_000L)
        rig.moveTo(203f, 200f, afterNs = 70_000_000L)
        rig.end(afterNs = 10_000_000L)

        assertTrue(rig.samples.none { it.phase == TouchPhase.HOLD })
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        assertEquals(centre, rig.samples.last().x)
    }

    /** A tracker wired like the pad, with the finger positions in "pixels". */
    private class Rig(
        private val holdIntervalNs: Long = 16_000_000L,
    ) {
        val tracker = SwipeTracker(
            unitsPerPx = 1f,
            armConfirmPx = 32f,
            flushCapPx = 16f,
            flushMinPx = 4f,
            reverseConfirmPx = 7f,
            holdIntervalNs = holdIntervalNs,
            minStepUnits = 4f,
        )
        val samples = mutableListOf<SwipeSample>()
        private var clock = 1_000_000_000L
        private var x = 200f
        private var y = 200f

        fun begin() {
            samples += tracker.begin(x, y, clock)
        }

        fun moveTo(nx: Float, ny: Float, afterNs: Long = 16_000_000L) {
            clock += afterNs
            x = nx
            y = ny
            tracker.move(x, y, clock)?.let { samples += it }
        }

        fun end(afterNs: Long = 16_000_000L) {
            clock += afterNs
            samples += tracker.end(clock)
        }
    }
}
