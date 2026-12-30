package ru.musixai.app.core.designsystem.gesture

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import ru.musixai.app.core.designsystem.motion.WeatherState
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The finger in the weather, on the same box the weather layer fills: a tap on the pile kicks it up, a
 * sideways swipe at the bar brushes the snow off it, anywhere above the bar it stirs what falls. A vertical
 * move stays a scroll, a tap beside the snow stays the page's. [onBrush] hears that a swipe began.
 */
fun Modifier.weatherFinger(state: WeatherState, enabled: Boolean = true, onBrush: () -> Unit = {}): Modifier = composed {
    val haptics = LocalMusixHaptics.current
    val reduced = rememberReducedMotion()
    val began by rememberUpdatedState(onBrush)
    if (!enabled || reduced) this
    else pointerInput(state) {
        awaitEachGesture {
            // seen before the page's own children: a swipe that became ours is not also theirs
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val w = state.engine
            val bar = w.bar ?: return@awaitEachGesture
            val x0 = down.position.x / density
            val y0 = down.position.y / density
            if (y0 > bar.y + bar.h) return@awaitEachGesture
            val pile = abs(y0 - bar.y) < 17 && w.snowAt(x0) > .3f
            var side = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (side) change.consume()
                    else if (pile) {
                        w.poke(x0)
                        state.wake()
                        haptics.perform(HapticPattern.Press, fromUser = true)
                        change.consume()
                    }
                    break
                }
                val x = change.position.x / density
                val y = change.position.y / density
                if (!side) {
                    if (hypot(change.position.x - down.position.x, change.position.y - down.position.y) < viewConfiguration.touchSlop) continue
                    if (abs(y - y0) > abs(x - x0) * 1.1f) break
                    side = true
                    w.touch(x0, y0, down.uptimeMillis)
                    began()
                }
                w.touch(x, y, change.uptimeMillis)
                change.consume()
                state.wake()
            }
            w.lift()
        }
    }
}
