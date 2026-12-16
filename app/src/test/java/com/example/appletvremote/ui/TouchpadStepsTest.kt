package com.example.appletvremote.ui

import com.example.appletvremote.protocol.companion.Button
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The touchpad turns swipes into discrete HID direction steps rather than
 * streaming touch samples; these tests pin down that a step can only follow
 * the finger's real travel and is never emitted in the opposite direction.
 */
class TouchpadStepsTest {

    private fun tracker(step: Float = 24f) = TouchpadSteps(stepPx = step)

    @Test
    fun aLeftSwipeOnlyEmitsLeftSteps() {
        val steps = tracker()
        steps.begin(200f, 200f)
        val out = mutableListOf<Button>()
        var x = 200f
        while (x > 50f) {
            x -= 5f
            out += steps.move(x, 200f)
        }
        assertEquals(6, out.size)
        assertTrue(out.all { it == Button.LEFT })
    }

    @Test
    fun theFirstStepNeedsAFullStepOfTravel() {
        val steps = tracker()
        steps.begin(200f, 200f)
        assertTrue("a step before 24 px", steps.move(180f, 200f).isEmpty())
        assertEquals(listOf(Button.LEFT), steps.move(176f, 200f))
    }

    @Test
    fun allFourDirectionsMapToTheirButtons() {
        val directions = listOf(
            Triple(-1f, 0f, Button.LEFT),
            Triple(1f, 0f, Button.RIGHT),
            Triple(0f, -1f, Button.UP),
            Triple(0f, 1f, Button.DOWN),
        )
        for ((dx, dy, expected) in directions) {
            val steps = tracker()
            steps.begin(200f, 200f)
            val out = mutableListOf<Button>()
            var x = 200f
            var y = 200f
            repeat(6) {
                x += dx * 5f
                y += dy * 5f
                out += steps.move(x, y)
            }
            assertEquals("direction $dx/$dy", listOf(expected), out)
        }
    }

    @Test
    fun aSmallWindUpBeforeTheSwipeDoesNotEmitTheOppositeStep() {
        val steps = tracker()
        steps.begin(200f, 200f)
        val out = mutableListOf<Button>()
        out += steps.move(210f, 200f) // wind-up right 10 px
        out += steps.move(190f, 200f) // back past the start
        out += steps.move(170f, 200f) // 30 px left in total
        assertEquals(listOf(Button.LEFT), out)
    }

    @Test
    fun reversingEmitsTheOtherDirectionOnlyAfterAStepOfTravel() {
        val steps = tracker()
        steps.begin(200f, 200f)
        val out = mutableListOf<Button>()
        out += steps.move(230f, 200f) // RIGHT, 6 px pending
        assertEquals(listOf(Button.RIGHT), out)

        out += steps.move(224f, 200f) // pending back to zero
        assertEquals(listOf(Button.RIGHT), out)

        out += steps.move(198f, 200f) // 26 px left: one LEFT
        assertEquals(listOf(Button.RIGHT, Button.LEFT), out)
    }

    @Test
    fun diagonalTravelPicksTheDominantAxisAndKeepsBoth() {
        val steps = tracker()
        steps.begin(200f, 200f)
        val out = mutableListOf<Button>()
        out += steps.move(230f, 210f) // mostly right
        out += steps.move(230f, 240f) // then mostly down
        assertEquals(listOf(Button.RIGHT, Button.DOWN), out)
    }

    @Test
    fun aOneEventFlickEmitsItsSteps() {
        val steps = tracker()
        steps.begin(200f, 200f)
        // The whole travel arrives in one sample: 70 px is two full steps.
        assertEquals(listOf(Button.LEFT, Button.LEFT), steps.move(130f, 200f))
    }

    @Test
    fun cancelForgetsTheGesture() {
        val steps = tracker()
        steps.begin(200f, 200f)
        steps.move(210f, 200f)
        steps.cancel()
        assertTrue(steps.move(100f, 200f).isEmpty())
        assertTrue(steps.move(100f, 100f).isEmpty())
    }
}
