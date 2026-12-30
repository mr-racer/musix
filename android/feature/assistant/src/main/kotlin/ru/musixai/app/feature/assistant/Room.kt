package ru.musixai.app.feature.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.util.lerp
import ru.musixai.app.core.designsystem.gesture.PagePull
import ru.musixai.app.core.designsystem.gesture.rememberPagePull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Where the orb is: its centre and its width, px. */
internal class Spot(val x: Float, val y: Float, val z: Float)

internal fun mix(a: Spot, b: Spot, k: Float) = Spot(lerp(a.x, b.x, k), lerp(a.y, b.y, k), lerp(a.z, b.z, k))
internal fun unit(x: Float) = x.coerceIn(0f, 1f)
internal fun smooth(x: Float): Float { val k = unit(x); return k * k * (3f - 2f * k) }

/** The words that fly: the name on the tile that was touched, and the size it is set in. */
internal class Word(val key: String, val at: LayoutCoordinates, val sp: Float)

/**
 * One room for the page and its answer: one light, one orb, one title (the approved mock, 2026-12-30).
 * All that happens between them is two numbers, both springs without an overshoot:
 *
 * [t] — 0 the page, 1 the answer. 0–.42 the page fades where it stands; 0–1 the name of the request goes to
 * the header and the orb leaves its place; .45–1 the answer comes in. Back is the same number going down, so
 * a back gesture may hold it anywhere, and a change of mind turns round where it is.
 * [d] — 0 the orb works in the middle, 1 it sits by the title.
 *
 * Everything here is read while drawing or placing, never while composing.
 */
@Stable
internal class Room(val pull: PagePull, val answerPull: PagePull, val scroll: ScrollState, val answerScroll: ScrollState, open: Boolean, working: Boolean) {
    val t = Animatable(if (open) 1f else 0f)
    val d = Animatable(if (open && working) 0f else 1f)

    // the measures of the screen, px
    var density by mutableFloatStateOf(1f)
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)
    /** Under the status bar. */
    var top by mutableFloatStateOf(0f)
    var pad by mutableFloatStateOf(0f)
    /** The orb on the page. */
    var hero by mutableFloatStateOf(0f)
    /** Where the field stands in the unscrolled page. */
    var fieldAt by mutableFloatStateOf(0f)

    /** The seat by the title, in the answer's own coordinates. */
    var seat by mutableStateOf(Offset.Zero)
    /** The header's axis: its middle, in the answer's own coordinates. */
    var rowAt by mutableFloatStateOf(0f)
    var titleAt: LayoutCoordinates? by mutableStateOf(null)
    var word: Word? by mutableStateOf(null)
    /** The way back starts where the orb was when it began. */
    var keep: Spot? by mutableStateOf(null)

    private fun dp(v: Float) = v * density
    /** Where the field stops under the status bar. */
    val stick: Float get() = top + dp(4f)
    /** How far the page goes until the field is there. */
    val way: Float get() = max(1f, fieldAt - stick)
    val out: Float get() = unit(t.value / .42f)
    val come: Float get() = unit((t.value - .45f) / .55f)
    val away: Boolean get() = t.value > .43f

    fun fieldTop(): Float = max(stick, fieldAt - scroll.value) + max(0f, pull.over)

    /** How much of the way into the field the orb has gone sideways: the text makes room by it. */
    fun dock(): Float = smooth(unit((scroll.value - way * .44f) / (way * .56f)) / .42f)

    /** The orb on the page at this scroll: it grows small on its way up and slips into the field's end. */
    fun home(): Spot {
        val s = scroll.value
        val e = way
        val a = unit(s / (e * .5f))
        val b = unit((s - e * .44f) / (e * .56f))
        val be = smooth(b / .42f)
        val by = smooth((b - .14f) / .5f)
        val ae = 1f - (1f - a).pow(1.35f)
        val z = lerp(lerp(hero, dp(46f), ae), dp(38f), be)
        val y = lerp(top + dp(lerp(12f, 6f, ae)) + z / 2f, max(stick, fieldAt - s) + dp(28f), by)
        return Spot(lerp(width / 2f, pad + dp(27f), be), y + max(0f, pull.over), z)
    }

    /** Where it works: the middle of the free part of the screen. */
    fun work(): Spot = Spot(width / 2f, min(height * .4f, top + dp(316f)), hero)

    fun seatSpot(): Spot = Spot(seat.x, seat.y - answerScroll.value + answerPull.over, dp(SEAT))

    fun answerSpot(): Spot = keep ?: mix(work(), seatSpot(), d.value)
    fun spot(): Spot = mix(home(), answerSpot(), t.value)

    /** The title's place between the tile and the header: its shift and scale from where it is laid out. */
    fun flight(titleSp: Float): Triple<Float, Float, Float>? {
        val w = word ?: return null
        val here = titleAt ?: return null
        if (!w.at.isAttached || !here.isAttached || t.value >= 1f) return null
        val k = 1f - (1f - unit(t.value)).pow(1.5f)
        val a = w.at.positionInRoot()
        val b = here.positionInRoot()
        return Triple(lerp(a.x - b.x, 0f, k), lerp(a.y - b.y, 0f, k), lerp(w.sp / titleSp, 1f, k))
    }

    /** Holds the orb where it is for the way back. A seat scrolled off the screen is left from its edge. */
    fun hold() { val s = answerSpot(); keep = Spot(s.x, max(-dp(SEAT / 2f), s.y), s.z) }

    companion object { const val SEAT = 88f }
}

/** Come back to from another screen, the room is as it was left: the same answer, the same place in it. */
@Composable
internal fun rememberRoom(open: Boolean, working: Boolean): Room {
    val pull = rememberPagePull()
    val answer = rememberPagePull()
    val page = rememberScrollState()
    val text = rememberScrollState()
    return remember { Room(pull, answer, page, text, open, working) }
}

/** A tap that nothing on the way has taken: no press feel, no ripple. */
internal fun Modifier.pointerTap(onTap: () -> Unit): Modifier = composed {
    val tap by rememberUpdatedState(onTap)
    pointerInput(Unit) { detectTapGestures { tap() } }
}
