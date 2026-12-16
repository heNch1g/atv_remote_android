package com.example.appletvremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.appletvremote.R
import com.example.appletvremote.TouchSensitivity
import com.example.appletvremote.protocol.companion.Button as RemoteButton
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Apple-style touch surface.
 *
 * A tap is a real SELECT press, a long hold opens the contextual menu, and a
 * drag navigates the TV's focus. Navigation deliberately does **not** stream
 * `_hidT` touch samples: tvOS applies its own inertia to touch streams, which
 * turned some swipes into a rebound the opposite way. Instead the drag is
 * reduced to discrete HID direction presses by [TouchpadSteps] — the same
 * commands the on-screen D-pad sends — so a swipe can only move the focus in
 * the direction the finger actually travelled, without rebound.
 *
 * Taps are separated from swipes by Android's own touch slop. A step is emitted
 * every [stepDp] of finger travel across the pad (adjustable in settings,
 * default 24 dp); reversing the finger emits steps the other way after the
 * same travel.
 */
@Composable
fun Touchpad(
    modifier: Modifier = Modifier,
    stepDp: Float = TouchSensitivity.DEFAULT_STEP_DP,
    onSwipeStep: (RemoteButton) -> Unit,
    onSelect: () -> Unit,
    onHoldSelect: () -> Unit,
) {
    val haptics = rememberHaptics()
    var pressed by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    // Material 3 surface: a tonal pane that sits one step above the
    // background. While the finger is down the outline switches to the accent
    // colour, the only state cue the pad needs.
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(
                width = 1.dp,
                color = if (pressed) scheme.primary else scheme.outlineVariant,
                shape = shape,
            )
            // The sensitivity setting is part of the key so a gesture loop
            // starts with the new step length after the slider moves.
            .pointerInput(stepDp) {
                // A tap may drift a little. Android's own touch slop is the
                // right threshold, with a floor for devices that report a very
                // small one.
                val commitPx = viewConfiguration.touchSlop.coerceAtLeast(6.dp.toPx())
                val stepPx = TouchSensitivity.normalize(stepDp).dp.toPx()
                // Stabilises an exact 45-degree drag the way the reference
                // implementation does; relative to the pad, not the screen.
                val axisTiePx = minOf(size.width, size.height) * 0.01f

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    haptics.touchDown()

                    try {
                        var committed: PointerInputChange? = null
                        var tapped = false

                        // Wait for one of the three endings: lift (tap), a real
                        // movement (swipe), or the long-press timeout (menu).
                        val waitFinished = withTimeoutOrNull(
                            viewConfiguration.longPressTimeoutMillis,
                        ) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                // Distance is checked before the lift: a quick
                                // short flick delivers its whole travel in the
                                // same event that ends the touch, and checking
                                // `changedToUp` first used to turn it into a tap.
                                if ((change.position - down.position).getDistance() > commitPx) {
                                    committed = change
                                    break
                                }
                                if (change.changedToUp()) {
                                    tapped = true
                                    break
                                }
                                change.consume()
                            }
                            true
                        }

                        if (waitFinished == null) {
                            // Long press: confirm it physically the moment it is
                            // recognised, then send the held select.
                            haptics.longPress()
                            onHoldSelect()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                if (change.changedToUp()) break
                                change.consume()
                            }
                            return@awaitEachGesture
                        }

                        // A short touch is a click, even if the finger drifted
                        // a little below the commit distance. This has to come
                        // before the null check: a tap has no committed sample.
                        if (tapped) {
                            haptics.tap()
                            onSelect()
                            return@awaitEachGesture
                        }
                        // The pointer stream ended without a lift (the gesture
                        // was cancelled): there is nothing to click or swipe.
                        val start = committed ?: return@awaitEachGesture

                        // A drag. Feed the whole travel since touch-down to the
                        // step reducer: it starts at the down point, so the
                        // movement that committed the gesture is already part
                        // of the first direction step.
                        val tracker = TouchpadSteps(
                            stepPx = stepPx,
                            axisTieEpsilonPx = axisTiePx,
                        )
                        tracker.begin(down.position.x, down.position.y)
                        fun emit(buttons: List<RemoteButton>) {
                            for (button in buttons) {
                                haptics.tap()
                                onSwipeStep(button)
                            }
                        }
                        emit(tracker.move(start.position.x, start.position.y))
                        if (start.changedToUp()) {
                            // A very quick flick delivered in the event that
                            // lifts the finger; its steps have just been sent.
                            tracker.cancel()
                            return@awaitEachGesture
                        }
                        // The event that crossed the dead zone belongs to the
                        // drag now; consuming it keeps a scrolling parent from
                        // stealing a vertical swipe.
                        start.consume()

                        while (true) {
                            val current = awaitPointerEvent()
                                .changes
                                .firstOrNull { it.id == down.id }
                                ?: break
                            emit(tracker.move(current.position.x, current.position.y))
                            if (current.changedToUp()) break
                            current.consume()
                        }
                        tracker.cancel()
                    } finally {
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.touchpad_hint),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
        )
    }
}
