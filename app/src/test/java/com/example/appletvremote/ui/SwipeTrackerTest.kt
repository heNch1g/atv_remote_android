package com.example.appletvremote.ui

import com.example.appletvremote.protocol.companion.TouchPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behaviour of the swipe, checked without a phone or a TV.
 *
 * Most tests use one unit of the virtual surface per pixel and lower thresholds
 * so the numbers stay readable as finger travel. The roll tests use the same
 * thresholds as [Touchpad], because those thresholds are the point of the fix.
 */
class SwipeTrackerTest {

    private val centre = 500

    @Test
    fun aThumbThatRollsBackwardsNeverMovesTheFocusBackwards() {
        val rig = Rig()
        rig.begin()
        // The thumb flattens first and pushes the contact patch to the right,
        // then the real swipe to the left begins.
        rig.moveTo(202f, 200f)
        rig.moveTo(204f, 200f)
        rig.moveTo(200f, 200f)
        rig.moveTo(194f, 200f)
        rig.moveTo(188f, 200f)
        rig.moveTo(182f, 200f)
        rig.moveTo(180f, 200f)
        rig.end()

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "a sample went backwards: ${holds.map { it.x }}",
            holds.all { it.x <= centre },
        )
        assertEquals(centre, rig.samples.first().x)
        assertEquals(TouchPhase.PRESS, rig.samples.first().phase)
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        assertTrue(rig.samples.last().x < centre)
    }

    @Test
    fun theFirstMovementIsTheSameInAllFourDirections() {
        val directions = listOf(
            -1f to 0f, // left
            1f to 0f, // right
            0f to -1f, // up
            0f to 1f, // down
        )
        for ((dirX, dirY) in directions) {
            val rig = Rig()
            rig.begin()
            repeat(6) { step ->
                val travel = 4f * (step + 1)
                rig.moveTo(200f + dirX * travel, 200f + dirY * travel)
            }
            val first = rig.samples.first { it.phase == TouchPhase.HOLD }
            assertEquals("x for $dirX/$dirY", (centre + dirX * 12f).toInt(), first.x)
            assertEquals("y for $dirX/$dirY", (centre + dirY * 12f).toInt(), first.y)
        }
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
        assertEquals(centre, rig.samples[0].y)
        assertEquals(TouchPhase.RELEASE, rig.samples[1].phase)
        assertEquals(centre, rig.samples[1].x)
        assertEquals(centre, rig.samples[1].y)
    }

    @Test
    fun aWobbleMidSwipeIsHeldBackUntilTheFingerReturns() {
        val rig = Rig()
        rig.begin()
        repeat(4) { step -> rig.moveTo(200f - 4f * (step + 1), 200f) }
        rig.samples.clear()

        // Three pixels back the way the finger came: below the reversal
        // threshold, so nothing is sent at all.
        rig.moveTo(187f, 200f)
        assertTrue(rig.samples.isEmpty())

        // Carrying on left counts from where the finger had reached, not from
        // where it wobbled to.
        rig.moveTo(181f, 200f)
        assertEquals(1, rig.samples.size)
        assertEquals(centre - 22, rig.samples[0].x)
    }

    @Test
    fun aDeliberateReversalTurnsTheFingerAround() {
        val rig = Rig()
        rig.begin()
        repeat(4) { step -> rig.moveTo(200f - 4f * (step + 1), 200f) }
        val before = rig.samples.last().x

        // Eight pixels back: a real reversal, so the lock flips and the
        // withheld travel is given back.
        rig.moveTo(200f - 16f + 8f, 200f)
        val after = rig.samples.last()
        assertEquals(TouchPhase.HOLD, after.phase)
        assertTrue("the finger did not turn around: $before -> ${after.x}", after.x > before)
    }

    @Test
    fun aSlowSwipeIsForwardedWhenItReachesTheConfirmDistance() {
        val rig = Rig()
        rig.begin()
        rig.samples.clear()
        // One pixel every 16 ms: slow, but a deliberate swipe still gets there.
        // There is no timeout path any more, so nothing may be sent early.
        repeat(8) { step ->
            rig.moveTo(200f - (step + 1), 200f)
            assertTrue("sent before the confirm distance", rig.samples.isEmpty())
        }
        rig.moveTo(191f, 200f)
        assertEquals(1, rig.samples.size)
        assertEquals(centre - 9, rig.samples[0].x)
        assertEquals(TouchPhase.HOLD, rig.samples[0].phase)
    }

    @Test
    fun aSlowSwipeKeepsItsWholeTravel() {
        val rig = Rig()
        rig.begin()
        // One pixel per sample, twenty samples: the jitter filter must delay
        // the samples but not lose the distance.
        var x = 200f
        repeat(20) {
            x -= 1f
            rig.moveTo(x, 200f)
        }
        rig.end()
        assertEquals(centre - 20, rig.samples.last().x)
    }

    @Test
    fun theEdgeStopsTheFingerWithoutEndingTheTouch() {
        val rig = Rig()
        rig.begin()
        var x = 200f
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
        repeat(10) { step -> rig.moveTo(200f - 5f * (step + 1), 200f) }
        rig.end()

        assertNotNull(rig.samples.first { it.phase == TouchPhase.PRESS })
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue(holds.zipWithNext().all { (a, b) -> b.x < a.x })
    }

    @Test
    fun aFlickThatLiftsWhileArmingStillMovesTheFocus() {
        val rig = Rig()
        rig.begin()
        // Seven pixels of travel after the commit point: too short to confirm
        // the direction on distance, and too quick for the window to run out.
        // The lift must not swallow the whole swipe.
        rig.moveTo(193f, 200f, afterNs = 20_000_000L)
        rig.end(afterNs = 10_000_000L)

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertEquals(1, holds.size)
        assertEquals(centre - 7, holds.single().x)
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        assertEquals(holds.single().x, rig.samples.last().x)
    }

    @Test
    fun liftingAfterARollDoesNotMoveTheFocusBackwards() {
        val rig = Rig(
            armConfirmPx = 36f,
            firstStepCapPx = 24f,
            flushMinPx = 4f,
        )
        rig.begin()
        // A backwards slide shorter than a turn: jitter, not a new direction.
        // The finger then stops and lifts without ever confirming a swipe.
        rig.moveTo(206f, 200f, afterNs = 20_000_000L)
        rig.moveTo(203f, 200f, afterNs = 70_000_000L)
        rig.end(afterNs = 10_000_000L)

        assertTrue(rig.samples.none { it.phase == TouchPhase.HOLD })
        assertEquals(TouchPhase.RELEASE, rig.samples.last().phase)
        assertEquals(centre, rig.samples.last().x)
    }

    @Test
    fun aRollBeforeALeftSwipeDoesNotMoveTheFocusRight() {
        val rig = Rig(
            armConfirmPx = 36f,
            firstStepCapPx = 24f,
            flushMinPx = 4f,
        )
        rig.begin()
        // The contact patch slides right while the thumb flattens. It must not
        // confirm a direction by itself...
        rig.moveTo(206f, 200f, afterNs = 20_000_000L)
        rig.moveTo(212f, 200f, afterNs = 20_000_000L)
        rig.moveTo(218f, 200f, afterNs = 20_000_000L)
        // ...and only then does the real swipe to the left begin.
        rig.moveTo(214f, 200f, afterNs = 20_000_000L)
        rig.moveTo(208f, 200f, afterNs = 20_000_000L)
        rig.moveTo(200f, 200f, afterNs = 20_000_000L)
        rig.end(afterNs = 16_000_000L)

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "the focus moved right before the real swipe: ${holds.map { it.x }}",
            holds.all { it.x <= centre },
        )
        assertTrue(rig.samples.last().x < centre)
    }

    @Test
    fun aRollBeforeADownwardSwipeDoesNotMoveTheFocusUp() {
        val rig = Rig(
            armConfirmPx = 36f,
            firstStepCapPx = 24f,
            flushMinPx = 4f,
        )
        rig.begin()
        // Same contact-patch roll, this time upwards.
        rig.moveTo(200f, 206f, afterNs = 20_000_000L)
        rig.moveTo(200f, 212f, afterNs = 20_000_000L)
        rig.moveTo(200f, 218f, afterNs = 20_000_000L)
        rig.moveTo(200f, 214f, afterNs = 20_000_000L)
        rig.moveTo(200f, 208f, afterNs = 20_000_000L)
        rig.moveTo(200f, 200f, afterNs = 20_000_000L)
        rig.end(afterNs = 16_000_000L)

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "the focus moved up before the real swipe: ${holds.map { it.y }}",
            holds.all { it.y <= centre },
        )
        assertTrue(rig.samples.last().y < centre)
    }

    @Test
    fun thePadThresholdsConfirmANormalSwipeAndCapTheFirstStep() {
        val rig = Rig(
            armConfirmPx = 36f,
            firstStepCapPx = 24f,
            flushMinPx = 4f,
        )
        rig.begin()
        // 36 px is the pad's confirm distance; the first forwarded step is
        // capped at 24 px so waiting out the roll is not one big jump.
        repeat(9) { step -> rig.moveTo(200f - 4f * (step + 1), 200f) }

        val first = rig.samples.first { it.phase == TouchPhase.HOLD }
        assertEquals(centre - 24, first.x)
    }

    @Test
    fun aLargeRollBeforeALeftSwipeIsStillNotForwarded() {
        val rig = Rig(
            armConfirmPx = 36f,
            firstStepCapPx = 24f,
            flushMinPx = 4f,
        )
        rig.begin()
        // 30 px of contact-patch slide, close to the confirm distance, still
        // must not arm the swipe before the finger turns around.
        rig.moveTo(210f, 200f, afterNs = 20_000_000L)
        rig.moveTo(220f, 200f, afterNs = 20_000_000L)
        rig.moveTo(230f, 200f, afterNs = 20_000_000L)
        rig.moveTo(226f, 200f, afterNs = 20_000_000L)
        rig.moveTo(216f, 200f, afterNs = 20_000_000L)
        rig.moveTo(206f, 200f, afterNs = 20_000_000L)
        rig.end(afterNs = 16_000_000L)

        val holds = rig.samples.filter { it.phase == TouchPhase.HOLD }
        assertTrue("the swipe never reached the TV", holds.isNotEmpty())
        assertTrue(
            "the roll was forwarded: ${holds.map { it.x }}",
            holds.all { it.x <= centre },
        )
    }

    /** A tracker wired like the pad, with the finger positions in "pixels". */
    private class Rig(
        private val holdIntervalNs: Long = 16_000_000L,
        armConfirmPx: Float = 9f,
        firstStepCapPx: Float = Float.MAX_VALUE,
        flushMinPx: Float = 2.5f,
    ) {
        val tracker = SwipeTracker(
            unitsPerPx = 1f,
            armConfirmPx = armConfirmPx,
            firstStepCapPx = firstStepCapPx,
            flushMinPx = flushMinPx,
            reverseConfirmPx = 7f,
            holdIntervalNs = holdIntervalNs,
            minStepUnits = 4f,
        )
        val samples = mutableListOf<SwipeSample>()
        private var clock = 1_000_000_000L
        private var x = 200f
        private var y = 200f

        fun now(): Long = clock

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
