package ru.musixai.app.core.designsystem.gesture

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text
import kotlin.math.roundToInt

/**
 * «Линейка»: a whole number from [range] chosen by dragging a scale under a mark — years, minutes. It
 * follows the finger 1:1, runs on with its speed and settles on a number; a tick on each one passed. When
 * [enabled] is off it only shows [value], going there by itself (the right answer).
 */
@Composable
fun Ruler(value: Int, onValue: (Int) -> Unit, range: IntRange, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = MusixTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalMusixHaptics.current
    val reduced = rememberReducedMotion()
    val at = remember { Animatable(value.toFloat()) }
    var shown by remember { mutableIntStateOf(value) }
    val say by rememberUpdatedState(onValue)
    val live by rememberUpdatedState(enabled)
    val spec = remember { MusixSprings.of<Float>(.34f, .9f) }
    LaunchedEffect(range) {
        snapshotFlow { at.value.roundToInt().coerceIn(range) }.drop(1).collect { n ->
            if (n != shown) { shown = n; if (live) { haptics.perform(HapticCue.Tick, fromUser = true); say(n) } }
        }
    }
    // told from outside (the answer): it goes there on the same spring
    LaunchedEffect(value, enabled) { if (!enabled) { if (reduced) at.snapTo(value.toFloat()) else at.animateTo(value.toFloat(), MusixSprings.of(.6f)) } }
    val measurer = rememberTextMeasurer()
    val num = MusixTheme.text.number.copy(fontSize = 11.5.sp, color = c.textSubtle)
    Canvas(
        modifier.fillMaxWidth().height(66.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), range.last - range.first - 1)
                setProgress { x -> if (!live) false else { scope.launch { at.animateTo(x.roundToInt().coerceIn(range).toFloat(), spec) }; true } }
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .pointerInput(range) {
                val decay = exponentialDecay<Float>(frictionMultiplier = 1.6f)
                val gap = GAP.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!live) return@awaitEachGesture
                    val speed = VelocityTracker().apply { addPointerInputChange(down) }
                    var x = at.value
                    scope.launch { at.stop() }
                    horizontalDrag(down.id) { change ->
                        x -= change.positionChange().x / gap
                        speed.addPointerInputChange(change)
                        change.consume()
                        val lo = range.first.toFloat()
                        val hi = range.last.toFloat()
                        val y = if (x < lo) lo + (x - lo) * .3f else if (x > hi) hi + (x - hi) * .3f else x
                        scope.launch { at.snapTo(y) }
                    }
                    val v = -speed.calculateVelocity().x / gap
                    val to = decay.calculateTargetValue(at.value, v).roundToInt().coerceIn(range)
                    scope.launch { at.animateTo(to.toFloat(), spec, v) }
                }
            },
    ) {
        val gap = GAP.toPx()
        val mid = size.width / 2
        val w = 2.dp.toPx()
        for (n in range) {
            val x = mid + (n - at.value) * gap
            if (x < -gap || x > size.width + gap) continue
            val long = n % 5 == 0
            drawRoundRect(c.text.copy(alpha = if (long) .7f else .32f), Offset(x - w / 2, 22.dp.toPx()), Size(w, (if (long) 28.dp else 18.dp).toPx()), CornerRadius(w / 2))
            if (n % 10 == 0) { val m = measurer.measure(n.toString(), num); drawText(m, topLeft = Offset(x - m.size.width / 2f, 0f)) }
        }
        // the ends of the scale thin out; the mark in the middle does not
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, .22f to Color.Black, .78f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        val m = 3.dp.toPx()
        drawRoundRect(c.text, Offset(mid - m / 2, 18.dp.toPx()), Size(m, 40.dp.toPx()), CornerRadius(m / 2))
    }
}

private val GAP = 15.dp
