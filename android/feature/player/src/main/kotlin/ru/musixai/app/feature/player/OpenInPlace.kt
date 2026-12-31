package ru.musixai.app.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import kotlin.math.max
import kotlin.math.roundToInt

private class HeadRoom { var width = -1; var tall = IntArray(0) }

/**
 * A few short groups, one of which opens in the room of all: its head goes to the top, its [body]
 * comes under it, the others slide out of the way (those above it up, those below it down) and come
 * back when it is shut. So what holds the groups keeps its size and nothing has to be scrolled; it
 * grows only when the open group is taller than all the heads together. The [body] is told the room
 * that is free under its head, to show as much as fits there.
 */
@Composable
internal fun OpenInPlace(
    count: Int,
    open: Int?,
    modifier: Modifier = Modifier,
    head: @Composable (index: Int, open: Boolean) -> Unit,
    body: @Composable (index: Int, room: Dp) -> Unit,
) {
    val reduced = rememberReducedMotion()
    val p by animateFloatAsState(if (open != null) 1f else 0f, if (reduced) tween(120) else MusixSprings.of(.42f), label = "open_in_place")
    var last by remember { mutableStateOf(open) }
    if (open != null && open != last) last = open
    val rest = remember(count) { HeadRoom().apply { tall = IntArray(count) } }
    SubcomposeLayout(modifier.fillMaxWidth().clipToBounds()) { constraints ->
        val shown = last?.takeIf { it < count && (open != null || p > 0f) }
        val wide = Constraints.fixedWidth(constraints.maxWidth)
        val heads = List(count) { i -> subcompose("head$i") { Box { head(i, open == i) } }.first().measure(wide) }
        // the places are those of the shut heads: an open one may be lower (its names on one line)
        for (i in 0 until count) if (open != i || rest.width != constraints.maxWidth) rest.tall[i] = heads[i].height
        rest.width = constraints.maxWidth
        val all = rest.tall.sum()
        val under = shown?.let { i -> subcompose("body") { Box { body(i, (all - heads[i].height).coerceAtLeast(0).toDp()) } }.first().measure(wide) }
        val full = if (shown == null) all else max(all, heads[shown].height + under!!.height)
        layout(constraints.maxWidth, all + ((full - all) * p).roundToInt()) {
            var y = 0
            for (i in 0 until count) {
                val at = y
                y += rest.tall[i]
                val away = shown != null && i != shown
                if (away && p >= .995f) continue  // out of sight, and out of a finger's and a reader's way
                heads[i].placeWithLayer(0, 0) {
                    val go = when {
                        shown == null -> 0f
                        i == shown -> -at.toFloat()
                        i < shown -> -rest.tall[i] * .6f
                        else -> all + 30.dp.toPx() - at
                    }
                    translationY = at + if (reduced && away) 0f else go * p
                    alpha = if (away) (1f - p * 1.8f).coerceIn(0f, 1f) else 1f
                }
                if (i == shown) under!!.placeWithLayer(0, 0) {
                    translationY = at * (1f - p) + heads[i].height
                    alpha = ((p - .25f) / .75f).coerceIn(0f, 1f)
                }
            }
        }
    }
}
