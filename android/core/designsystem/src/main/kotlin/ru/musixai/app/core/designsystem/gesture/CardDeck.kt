package ru.musixai.app.core.designsystem.gesture

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.MusixSprings
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Which card of a [CardDeck] stands on top; a fraction while a finger or the spring moves it. */
@Stable
class CardDeckState internal constructor(internal val pos: Animatable<Float, *>) {
    val top: Int by derivedStateOf { pos.value.roundToInt() }
}

@Composable
fun rememberCardDeckState(key: Any? = null): CardDeckState = remember(key) { CardDeckState(Animatable(0f)) }

/** Past the first and the last card the finger gets a little over a quarter of its way. */
internal fun deckGive(x: Float, last: Int): Float = when {
    x < 0f -> x * .28f
    x > last -> last + (x - last) * .28f
    else -> x
}

/** Where a released deck goes: by its place and its speed, one card from where it was taken at most. */
internal fun deckTarget(from: Float, projected: Float, last: Int): Int =
    projected.roundToInt().coerceIn(floor(from + .01f).toInt() - 1, ceil(from - .01f).toInt() + 1).coerceIn(0, last)

/**
 * «Колода»: cards one behind another, their edges showing on the right. The finger takes the top one away
 * to the left 1:1 and the next comes forward with it; let go, the place and the speed decide. A sideways
 * swipe is the deck's, a vertical one stays the page's. A tap on the top card is [onTap], a tap on an edge
 * behind it brings that card forward. All in the draw phase, one spring for the whole deck.
 */
@Composable
fun CardDeck(
    count: Int,
    state: CardDeckState,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    peek: Dp = 26.dp,
    card: @Composable (index: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalMusixHaptics.current
    val last = count - 1
    val tap by rememberUpdatedState(onTap)
    val veil = MusixTheme.colors.bg
    val spec = remember { MusixSprings.of<Float>(.38f, .88f) }
    fun go(to: Int, v: Float = 0f) { scope.launch { state.pos.animateTo(to.coerceIn(0, last).toFloat(), spec, v) } }
    Box(
        modifier
            .semantics {
                stateDescription = "${state.top + 1} из $count"
                customActions = listOf(
                    CustomAccessibilityAction("Следующая") { if (state.top < last) { go(state.top + 1); true } else false },
                    CustomAccessibilityAction("Предыдущая") { if (state.top > 0) { go(state.top - 1); true } else false },
                )
            }
            .pointerInput(count, state) {
                val decay = exponentialDecay<Float>(frictionMultiplier = 2.2f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val from = state.pos.value
                    val way = size.width * .82f
                    val speed = VelocityTracker().apply { addPointerInputChange(down) }
                    var x = from
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume(); x -= over / way
                        scope.launch { state.pos.snapTo(deckGive(x, last)) }
                    } ?: return@awaitEachGesture
                    speed.addPointerInputChange(start)
                    horizontalDrag(start.id) { change ->
                        x -= change.positionChange().x / way
                        speed.addPointerInputChange(change)
                        change.consume()
                        scope.launch { state.pos.snapTo(deckGive(x, last)) }
                    }
                    val v = -speed.calculateVelocity().x / way
                    val here = deckGive(x, last)
                    val to = deckTarget(from, decay.calculateTargetValue(here, v), last)
                    if (to != from.roundToInt()) haptics.perform(HapticPattern.Press, fromUser = true)
                    go(to, v)
                }
            },
    ) {
        for (i in 0 until count) key(i) {
            // far from the top there is nothing to see: the card is not composed
            val near by remember(i, state) { derivedStateOf { val d = i - state.pos.value; d > -1.2f && d < 3f } }
            if (!near) continue
            Box(
                Modifier.fillMaxSize().padding(end = peek).zIndex((count - i).toFloat())
                    .graphicsLayer {
                        val d = i - state.pos.value
                        transformOrigin = TransformOrigin(0f, .6f)
                        if (d < 0f) {
                            translationX = d * (size.width + 40.dp.toPx())
                            rotationZ = d * 4f
                        } else {
                            val s = 1f - d.coerceAtMost(3f) * .055f
                            scaleX = s; scaleY = s
                            translationX = d.coerceAtMost(2.4f) * 13.dp.toPx() + size.width * (1f - s)
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val dim = ((i - state.pos.value) * .34f).coerceIn(0f, .75f)
                        if (dim > .004f) drawRoundRect(veil.copy(alpha = dim), cornerRadius = CornerRadius(radius.toPx()))
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { if (i == state.top) tap(i) else go(i) },
            ) { card(i) }
        }
    }
}

/** The dots of a deck or a pager: the chosen one is full and a touch larger. */
@Composable
fun DeckPips(count: Int, state: CardDeckState, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(count) { i ->
            val on = state.top == i
            Box(Modifier.size(6.dp).graphicsLayer { val s = if (on) 1.15f else 1f; scaleX = s; scaleY = s }.background(if (on) c.text else c.text.copy(alpha = .2f), CircleShape))
        }
    }
}

