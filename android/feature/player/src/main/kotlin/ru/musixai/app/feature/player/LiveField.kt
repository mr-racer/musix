package ru.musixai.app.feature.player

import androidx.compose.runtime.mutableLongStateOf
import ru.musixai.app.core.model.FieldPart
import ru.musixai.app.core.model.SoundField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * The sound field in motion (design/code/screens/player.md, «Звук»), the phone's twin of the web's
 * `field.ts`: left to right is what each ear hears, up is pitch. Which parts, under what name and when
 * a lane stands is the server's; here they only move. Nothing in this file draws or knows Compose, but
 * for [LiveField.tick], which the draw phase reads.
 */

internal val DRUM_KINDS = setOf("kick", "snare", "toms", "hh", "cym", "drums")

// ms: a zone swells at once to the eye and lets go softly; an accent cools; the place follows fast
private const val RISE = 40f
private const val FALL = 240f
private const val FALL_DRUM = 120f
private const val COOL = 170f
private const val COOL_DRUM = 130f
private const val PLACE = 65f

private fun near(v: Float, to: Float, dt: Float, ms: Float) = v + (to - v) * (1 - exp(-dt / ms))

/** Critically damped (no overshoot), exact for any step: it keeps its speed when the target moves. */
internal class Glide(var x: Float, response: Float) {
    private val w = (2 * PI / response).toFloat()
    private var v = 0f
    fun set(to: Float) { x = to; v = 0f }
    fun go(to: Float, dtMs: Float): Float {
        val d = x - to
        val t = dtMs / 1000f
        val c = v + w * d
        val e = exp(-w * t)
        x = to + (d + c * t) * e
        v = (v - w * c * t) * e
        return x
    }
}

/** A part on its way: its presence ([vis]), its row counted from the middle ([row]), what it plays now. */
internal class FieldRow(val index: Int, val part: FieldPart) {
    val drum = part.kind in DRUM_KINDS
    val come = Glide(0f, 0.6f)
    val row = Glide(0f, 0.75f)
    val vis get() = come.x.coerceIn(0f, 1f)
    var lit = 0f
    var past = 0f
    /** An accent, 0…1: a drum's hit, or a clear jump of a voice over where it was. */
    var hot = 0f
    val place = FloatArray(5)
    /** How loud it is in each zone. */
    val zones = FloatArray(5)
}

/** The parts of [field] driven by the playhead; [maxStep] is the most room one row may take, dp. */
internal class LiveField(private val field: SoundField, private val maxStep: Float) {
    /** Low to high: the order never changes. */
    val rows = field.parts.mapIndexed(::FieldRow).sortedBy { it.part.y }
    val step = Glide(maxStep, 0.75f)
    val tick = mutableLongStateOf(0L)
    private var lastT = -9f
    private var castKey = -1L
    private var cast = FloatArray(rows.size) { Float.NaN }
    var onStage = 0
        private set

    /** Who is on at [t], and where: even steps, a little wider where the pitch gap is, from the middle. */
    private fun castAt(t: Float) {
        var key = 0L
        rows.forEachIndexed { i, r ->
            val l = r.part.lanes
            for (j in 0 until l.size - 1 step 2) if (t >= l[j] && t < l[j + 1]) { key = key or (1L shl i); break }
        }
        if (key == castKey) return
        castKey = key
        val on = rows.indices.filter { key shr it and 1L == 1L }
        onStage = on.size
        cast = FloatArray(rows.size) { Float.NaN }
        val span = max(0.01f, if (on.isEmpty()) 0f else rows[on.last()].part.y - rows[on.first()].part.y)
        var q = 0f
        on.forEachIndexed { k, i ->
            if (k > 0) q += 0.8f + 0.2f * (on.size - 1) * (rows[i].part.y - rows[on[k - 1]].part.y) / span
            cast[i] = q - (on.size - 1) / 2f
        }
    }

    /**
     * One step to second [t]; true while something is still on its way. [height] is what the rows may
     * take. [still] (reduced motion): no glides, no accents, the light of the whole second around [t].
     */
    fun step(t: Float, dtMs: Float, height: Float, still: Boolean = false): Boolean {
        val n = field.frames
        if (n < 2) return false
        val from = lastT
        val jump = still || abs(t - from) > 0.5f
        lastT = t
        castAt(t)
        val want = min(maxStep, height / max(1, onStage - 1))
        if (jump) step.set(want) else step.go(want, dtMs)
        var moving = abs(step.x - want) > 0.1f
        val f = (t * field.fps).coerceIn(0f, n - 1.001f)
        val i0 = f.toInt()
        val k = f - i0
        for ((i, r) in rows.withIndex()) {
            val here = !cast[i].isNaN()
            val goal = if (here) 1f else 0f
            if (jump) r.come.set(goal) else r.come.go(goal, dtMs)
            if (here) { if (jump || r.come.x < 0.03f) r.row.set(cast[i]) else r.row.go(cast[i], dtMs) }
            val lit = read(r.index, 0, i0, k, still).pow(0.85f)
            val was = r.lit
            r.lit = if (jump) lit else near(r.lit, lit, dtMs, if (lit > r.lit) RISE else if (r.drum) FALL_DRUM else FALL)
            var kick = 0f
            if (!jump) {
                if (r.drum) kick = hit(r.part.hits, from, t)
                else kick = ((lit - r.past - 0.16f) * 2.6f).coerceIn(0f, 1f) * min(1f, lit * 1.3f)
            }
            r.past = if (jump) lit else near(r.past, lit, dtMs, 150f)
            r.hot = if (jump) 0f else max(kick, r.hot * exp(-dtMs / if (r.drum) COOL_DRUM else COOL))
            // the place moves only while the part is heard: a fading tail stays where it was
            val hold = PLACE / (lit * 2.5f).coerceIn(0.04f, 1f)
            for (j in 0 until 5) {
                val z = read(r.index, j + 1, i0, k, still)
                r.place[j] = if (jump) z else near(r.place[j], z, dtMs, hold)
                r.zones[j] = r.lit * min(1f, r.place[j] * 1.45f).pow(0.8f)
            }
            if (abs(r.come.x - goal) > 0.003f || (here && abs(r.row.x - cast[i]) > 0.003f) || abs(r.lit - was) > 0.002f || r.hot > 0.01f) moving = true
        }
        tick.longValue++
        return moving
    }

    private fun read(part: Int, channel: Int, i0: Int, k: Float, still: Boolean): Float {
        if (!still) return field.at(part, channel, i0) * (1 - k) + field.at(part, channel, i0 + 1) * k
        val lo = max(0, i0 - field.fps / 2)
        val hi = min(field.frames, i0 + field.fps / 2)
        var sum = 0f
        for (q in lo until hi) sum += field.at(part, channel, q)
        return sum / max(1, hi - lo)
    }

    /** The strongest hit in ([from], [t]]. */
    private fun hit(hits: FloatArray, from: Float, t: Float): Float {
        var lo = 0
        var hi = hits.size / 2
        while (lo < hi) { val m = (lo + hi) / 2; if (hits[m * 2] > from) hi = m else lo = m + 1 }
        var best = 0f
        while (lo < hits.size / 2 && hits[lo * 2] <= t) { best = max(best, hits[lo * 2 + 1].pow(0.65f)); lo++ }
        return best
    }
}

/** How loud it is at each place between the ears: every zone a soft bell, level when all are equal. */
internal object Bells {
    const val N = 72
    private val AT = floatArrayOf(-0.84f, -0.43f, 0f, 0.43f, 0.84f)
    private val bell = Array(N + 1) { i ->
        val u = -1f + 2f * i / N
        val w = FloatArray(5) { exp(-((u - AT[it]) / 0.27f).pow(2)) }
        val sum = w.sum()
        val x = ((1 - abs(u)) / 0.12f).coerceIn(0f, 1f)
        val edge = 0.4f + 0.6f * (x * x * (3 - 2 * x))
        FloatArray(5) { w[it] / sum * edge }
    }

    /** Fills [out] (N + 1 places) and returns the loudest of them. */
    fun ring(zones: FloatArray, out: FloatArray): Float {
        var peak = 0.001f
        for (i in 0..N) {
            val b = bell[i]
            var s = 0f
            for (j in 0 until 5) s += b[j] * zones[j]
            out[i] = s
            if (s > peak) peak = s
        }
        return peak
    }
}
