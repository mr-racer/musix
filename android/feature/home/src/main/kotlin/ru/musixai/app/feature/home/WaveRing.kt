package ru.musixai.app.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAU = (2 * PI).toFloat()
private const val QUARTER = (PI / 2).toFloat()

/** The ring's band and the orb inside it, in units of the approved mock (`design/reference/home-wave`): the orb is 132 across. */
internal const val RING_IN = 95f
internal const val RING_OUT = 127f
internal const val RING_ORB = 132f
/** What the open ring takes from top to bottom: the band, the line and the words under it. */
internal const val RING_NEED = 2 * RING_OUT + 70f
/** From the ring's centre: the line of the moods and the middle of their words. */
internal const val MOOD_LINE = RING_OUT + 27f
internal const val MOOD_WORDS = RING_OUT + 53f

internal fun wrap(x: Float, n: Int): Float = ((x % n) + n) % n
/** How far place [i] of four stands from the mark: −2…2. */
internal fun away(x: Float, i: Int): Float = wrap(x - i + 2f, 4) - 2f

/**
 * One number on a spring that a finger can also throw. [go] leads it to a place; [spin] lets it run on: it slows
 * by itself, the places it passes pull at it a little, and once it is slow it falls into the nearest one.
 */
internal class Spun(start: Float) {
    var x = start; private set
    var v = 0f; private set
    var to = start; private set
    private var free = false
    private var k = 0f
    private var c = 0f
    private var land: (Int) -> Unit = {}

    init { feel(.38f, .8f) }

    /** [response] seconds to arrive, [damping] 1 = no overshoot. */
    fun feel(response: Float, damping: Float) = apply { k = (TAU / response) * (TAU / response); c = 2 * damping * sqrt(k) }
    fun go(to: Float, v: Float = this.v) { free = false; this.to = to; this.v = v }
    fun put(x: Float) { free = false; this.x = x; to = x; v = 0f }
    fun spin(v: Float, land: (Int) -> Unit) { free = true; this.v = v; this.land = land }

    /** Whether it still moves. */
    fun step(dt: Float): Boolean {
        val h = min(dt, .05f) / 4
        repeat(4) {
            if (free) {
                v += (-1.55f * v - 9f * sin(TAU * x)) * h
                x += v * h
                if (abs(v) < 3.2f) { free = false; feel(.4f, .62f); to = (x + v * .12f).roundToInt().toFloat(); land(to.toInt()) }
            } else {
                v += (k * (to - x) - c * v) * h
                x += v * h
            }
        }
        if (!free && abs(v) < .004f && abs(to - x) < .001f) { x = to; v = 0f; return false }
        return true
    }
}

/** Where the open ring stands, in px of its layer: the centre, [s] px in one unit of the mock, the four words of the moods. */
internal class RingPlace(val cx: Float, val cy: Float, val s: Float, val words: List<Word>) {
    class Word(val x: Float, val width: Float)

    /** A place among the words (0…3, a little past the ends) as an x, and back. */
    fun xOf(p: Float): Float { val q = p.coerceIn(0f, 3f); val i = min(2, q.toInt()); return mix(words[i].x, words[i + 1].x, q - i) + (p - q) * 60f * s }
    fun widthOf(p: Float): Float { val q = p.coerceIn(0f, 3f); val i = min(2, q.toInt()); return mix(words[i].width, words[i + 1].width, q - i) }
    fun placeOf(x: Float): Float { var i = 0; while (i < 2 && x > words[i + 1].x) i++; return i + (x - words[i].x) / (words[i + 1].x - words[i].x) }
}

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** What the hand feels: a fine notch, a place, a mood set. */
internal enum class RingFeel { Notch, Detent, Mood }

/**
 * «Моя волна» set by hand (the owner chose it over the panel, 2026-12-31): a ring around the orb. Its four names turn with
 * it under a window at the top; it follows the finger, runs on with its speed and falls into a place. Under it the moods:
 * the finger leads the wave along the four words. Plain physics, no Compose drawing: the layer draws what stands here.
 */
internal class WaveRing(private val reduced: Boolean, what: Int, mood: Int) {
    val what = Spun(what.toFloat())
    val mood = Spun(mood.toFloat())
    /** 0 the ring is inside the orb, 1 it is open. */
    val grow = Spun(0f)
    /** 1 while a finger holds the band. */
    val press = Spun(0f)
    var chosenWhat = what; private set
    var chosenMood = mood; private set
    var open by mutableStateOf(false); private set
    var place: RingPlace? = null

    var onChoose: (what: Int, mood: Int) -> Unit = { _, _ -> }
    var onFeel: (RingFeel) -> Unit = {}
    var onAway: () -> Unit = {}

    private enum class On { Band, Mood, Empty }
    private class Touch(val on: On, val x0: Float, val y0: Float, var angle: Float) {
        var raw = 0f; var off = 0f; var near = true; var spinning = false; var moved = false
        val path = ArrayDeque<Pair<Long, Float>>()
        fun mark(t: Long, p: Float) { path.addLast(t to p); while (path.size > 2 && t - path.first().first > 90) path.removeFirst() }
        /** Places a second over the last tenth of it: a finger that stopped before it let go throws nothing. */
        fun speed(now: Long): Float { val p = path.filter { now - it.first < 110 }; val dt = if (p.size < 2) 0L else p.last().first - p.first().first; return if (dt <= 0) 0f else (p.last().second - p.first().second) * 1000f / dt }
    }
    private var touch: Touch? = null
    private var byHand = false
    private var seenPlace = what
    private var seenNotch = floor(what * 10f)
    private var seenMood = mood

    fun open(on: Boolean, atOnce: Boolean = false) {
        open = on
        if (!on) touch = null
        if (reduced || atOnce) grow.put(if (on) 1f else 0f) else grow.feel(if (on) .55f else .3f, if (on) .72f else 1f).go(if (on) 1f else 0f)
    }

    /** The choice changed elsewhere (another device, a save that failed): the ring goes there by itself, silently. */
    fun show(what: Int, mood: Int) {
        if (touch != null) return
        if (what != chosenWhat) { chosenWhat = what; byHand = false; turnTo(what) }
        if (mood != chosenMood) { chosenMood = mood; byHand = false; this.mood.feel(.44f, .74f); lead(this.mood, mood.toFloat()) }
    }

    private fun lead(s: Spun, to: Float, v: Float = s.v) { if (reduced) s.put(to) else s.go(to, v) }
    private fun turnTo(i: Int) { what.feel(.5f, .72f); lead(what, (what.x - away(what.x, i)).roundToInt().toFloat()) }
    private fun landed(at: Int) { val i = wrap(at.toFloat(), 4).toInt(); if (i != chosenWhat) { chosenWhat = i; onChoose(i, chosenMood) } }

    fun pickWhat(i: Int) { byHand = true; onFeel(RingFeel.Detent); turnTo(i); landed(i) }
    fun pickMood(i: Int, v: Float = mood.v) {
        byHand = true
        mood.feel(.44f, .74f); lead(mood, i.toFloat(), v)
        if (i != chosenMood) { chosenMood = i; onFeel(RingFeel.Mood); onChoose(chosenWhat, i) }
    }

    fun down(x: Float, y: Float) {
        val g = place ?: return
        val dx = x - g.cx; val dy = y - g.cy
        val r = hypot(dx, dy) / g.s
        val inWords = dy > (RING_OUT + 6) * g.s && dy < (RING_OUT + 80) * g.s && x > g.words[0].x - g.words[0].width && x < g.words[3].x + g.words[3].width
        val on = when { inWords -> On.Mood; r > RING_OUT + 16 || r < 62f -> On.Empty; else -> On.Band }
        touch = Touch(on, x, y, atan2(dy, dx)).also { q ->
            if (on == On.Mood) { q.off = g.placeOf(x) - mood.x; q.near = abs(q.off) < .6f }
            if (on == On.Band) {
                byHand = true
                q.raw = what.x; q.spinning = abs(what.v) > .6f; what.put(what.x)
                press.feel(.22f, .7f).go(1f)
                if (q.spinning) onFeel(RingFeel.Detent)
            }
        }
    }

    /** [slop] px before a touch is a drag. */
    fun move(x: Float, y: Float, t: Long, slop: Float) {
        val g = place ?: return
        val q = touch ?: return
        if (hypot(x - q.x0, y - q.y0) > slop) q.moved = true
        when (q.on) {
            On.Empty -> Unit
            On.Mood -> if (q.moved) {
                byHand = true
                // picked up beside the wave: it comes to the finger; picked up on it: it keeps its distance
                if (!q.near) { q.off = 0f; q.near = true }
                val p = give(g.placeOf(x) - q.off); q.off *= .9f
                if (reduced) mood.put(p) else mood.feel(.12f, 1f).go(p)
                q.mark(t, p)
            }
            On.Band -> {
                val a = atan2(y - g.cy, x - g.cx)
                val d = a - q.angle
                q.angle = a
                q.raw -= atan2(sin(d), cos(d)) / QUARTER
                // the ring clings to a place a little and hurries between two
                what.put(q.raw - .075f * sin(TAU * q.raw))
                q.mark(t, what.x)
            }
        }
    }

    fun up(t: Long, cancelled: Boolean = false) {
        val g = place ?: return
        val q = touch ?: return
        touch = null
        when (q.on) {
            On.Empty -> if (!q.moved && !cancelled) onAway()
            On.Mood -> if (!q.moved) { if (!cancelled) pickMood(g.placeOf(q.x0).roundToInt().coerceIn(0, 3)) } else {
                val v = q.speed(t).coerceIn(-14f, 14f)
                val to = (mood.x + v * .14f).roundToInt().coerceIn(0, 3)
                pickMood(to, if (to == 0 && v < 0 || to == 3 && v > 0) v * .3f else v)
            }
            On.Band -> {
                press.feel(.4f, .7f).go(0f)
                val v = q.speed(t).coerceIn(-26f, 26f)
                when {
                    // a tap on a name brings it to the window; on a ring that runs it only stops it
                    !q.moved && !q.spinning && !cancelled -> pickWhat(wrap((what.x + (q.angle + QUARTER) / QUARTER).roundToInt().toFloat(), 4).toInt())
                    q.moved && abs(v) > 3.4f && !reduced -> what.spin(v, ::landed)
                    else -> { val to = (what.x + if (q.moved) v * .14f else 0f).roundToInt(); what.feel(.4f, .62f); lead(what, to.toFloat(), if (q.moved) v else 0f); landed(to) }
                }
            }
        }
    }

    /** Past the last word it gives way less and less. */
    private fun give(p: Float): Float {
        fun past(d: Float) = .3f * (1f - 1f / (1f + d * 1.4f))
        return when { p < 0f -> -past(-p); p > 3f -> 3f + past(p - 3f); else -> p }
    }

    /** One frame; whether anything still moves or is held. */
    fun step(dt: Float): Boolean {
        val held = touch?.on
        val turning = what.step(dt)
        val busy = turning or mood.step(dt) or grow.step(dt) or press.step(dt)
        // long spins do not add up: at rest the ring is back within its four places
        if (!turning && held != On.Band && (what.x < 0f || what.x >= 4f)) { what.put(wrap(what.x, 4)); seenPlace = what.x.roundToInt(); seenNotch = floor(what.x * 10f) }
        val at = what.x.roundToInt(); val notch = floor(what.x * 10f); val word = mood.x.roundToInt()
        if (byHand && open) {
            if (held == On.Band || abs(what.v) > .5f) { if (at != seenPlace) onFeel(RingFeel.Detent) else if (notch != seenNotch) onFeel(RingFeel.Notch) }
            if (held == On.Mood && word != seenMood) onFeel(RingFeel.Detent)
        }
        seenPlace = at; seenNotch = notch; seenMood = word
        return busy
    }
}
