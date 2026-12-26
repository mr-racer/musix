package ru.musixai.app.feature.player

import androidx.compose.runtime.mutableLongStateOf
import ru.musixai.app.core.model.StageFrames
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * The «Звук» side alive, as on the computer (web `StageScene.tsx`, the owner's rules of 2026-10-25):
 * a part stands on the stage only around the time it plays, lights with its own level, moves to where
 * it sits right now, and sends a ring across the floor when it comes in after a pause. All of it is a
 * function of the playhead: paused, the stage holds the moment and stops.
 */

private const val GATE = -38f        // dB under the loudest stem frame: below it, silence or another part's bleed
/** The level is plain energy, and the ear is keener up high: K-weighted, the cymbals of nine songs sit
 *  3–6 dB closer to the loudest part (2026-12-26), so their gate is that much lower. */
private const val GATE_HATS = -43f
/** A part's place follows its sound: at 420 ms a sound that alternates between the ears showed half of
 *  its real swing (the median of 600 songs, 2026-12-26). */
private const val PAN_MS = 70f
private const val MIN_ON = 6f        // s a part plays in the whole song to stand on the stage
private const val HOLD = 2.5f        // s it stays after it stops
private const val MERGE = 4f         // s: a shorter pause keeps it standing instead of blinking
private const val FADE_IN = 0.35f
private const val FADE_OUT = 0.9f

/** A stem's life over the song: its light per frame, the windows it stands in, its entries, its gate. */
internal class StemLife(val lit: FloatArray, val wins: List<FloatArray>, val entries: FloatArray, val gate: Float)

/**
 * Where a stem (or power-summed stem group) plays and how bright, from the live 10 fps dB frames:
 * - global position inside `p10…p98` preserves section contrast (quiet verse vs full chorus);
 * - short-term local flux against a ~0.7 s moving baseline carves note/syllable/hit articulation out of
 *   heavily compressed studio stems without holding peaks across 8th-note gaps.
 */
internal fun lifeFromDb(db: FloatArray, fps: Int, extraEntries: List<Double> = emptyList(), floor: Float = GATE): StemLife? {
    val f = db.size
    if (f <= 1) return null
    val over = db.filter { it > floor }.sorted()
    if (over.size < fps * MIN_ON) return null
    val loud = over[(over.size * 0.9f).toInt().coerceAtMost(over.lastIndex)]
    val gate = max(floor, loud - 24f)
    // runs over the gate; gaps under a second closed (beats, breaths), blips under 0.3 s dropped
    val segs = ArrayList<IntArray>()
    for (x in 0 until f) {
        if (db[x] <= gate) continue
        val s = segs.lastOrNull()
        if (s != null && x - s[1] < fps) s[1] = x + 1 else segs += intArrayOf(x, x + 1)
    }
    val kept = segs.filter { it[1] - it[0] >= fps * 0.3f }
    if (kept.sumOf { it[1] - it[0] } < fps * MIN_ON) return null
    val levels = ArrayList<Float>()
    for (s in kept) for (x in s[0] until s[1]) if (db[x] > gate) levels += db[x]
    levels.sort()
    val lo = levels[(levels.size * 0.10f).toInt().coerceAtMost(levels.lastIndex)]
    val hi = max(lo + 3.5f, levels[(levels.size * 0.98f).toInt().coerceAtMost(levels.lastIndex)])
    val span = hi - lo
    val lit = FloatArray(f)
    val wins = ArrayList<FloatArray>()
    val entries = ArrayList<Float>()
    var end = Int.MIN_VALUE / 2
    for (s in kept) {
        val a = s[0]; val b = s[1]
        var ema = db[a]
        for (x in a until b) {
            val d = db[x]
            ema += (d - ema) * 0.14f
            if (d <= gate - 3f) {
                lit[x] = 0.02f
                continue
            }
            val gNorm = ((d - lo) / span).coerceIn(0f, 1f)
            val lNorm = ((d - ema + 1.5f) / 5.5f).coerceIn(0f, 1f)
            val raw = (0.52f * gNorm.pow(1.6f) + 0.48f * gNorm * (0.25f + 0.95f * lNorm.pow(1.4f))).coerceIn(0f, 1f)
            lit[x] = 0.03f + 0.97f * raw
        }
        if (a - end >= 2 * fps) entries += a.toFloat() / fps
        end = b
        if (b - a < fps) continue      // a blip lights a part already there, it does not call one up
        val w = wins.lastOrNull(); val w0 = a.toFloat() / fps; val w1 = b.toFloat() / fps + HOLD
        if (w != null && w0 - w[1] < MERGE) w[1] = w1 else wins += floatArrayOf(w0, w1)
    }
    if (wins.isEmpty()) return null
    for (e in extraEntries) entries += e.toFloat()
    entries.sort()
    return StemLife(lit, wins, entries.toFloatArray(), gate)
}

internal fun life(st: StageFrames, i: Int, extraEntries: List<Double> = emptyList()): StemLife? {
    if (st.frames <= 1) return null
    val db = FloatArray(st.frames) { st.level(it, i) }
    return lifeFromDb(db, st.fps, extraEntries, if (st.stems[i] == "hats") GATE_HATS else GATE)
}

/**
 * Combines multiple sub-stems (e.g. DrumSep `kick`, `snare`, `hats`, `toms`) by summing linear acoustic
 * power before computing [lifeFromDb], so a quiet continuous hi-hat (−25 dB) simmers gently between hits
 * instead of pinning the whole drum spot at 100 % as `max(kick.lit, hats.lit)` did.
 */
private fun lifeComposite(st: StageFrames, indices: IntArray, extraEntries: List<Double>): StemLife? {
    if (indices.isEmpty() || st.frames <= 1) return null
    if (indices.size == 1) return life(st, indices[0], extraEntries)
    val db = FloatArray(st.frames) { frame ->
        var power = 0.0
        for (idx in indices) power += 10.0.pow(st.level(frame, idx).toDouble() / 10.0)
        if (power <= 1e-12) -60f else max(-60f, (10.0 * log10(power)).toFloat())
    }
    return lifeFromDb(db, st.fps, extraEntries)
}

private fun ease(v: Float): Float { val x = v.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }

/** 0…1: on the stage at second [t] (a soft rise from its window's start, a soft fall after it). */
internal fun shownAt(wins: List<FloatArray>, t: Float): Float {
    for (w in wins) if (t >= w[0] && t < w[1] + FADE_OUT) return ease((t - w[0]) / FADE_IN) * (1 - ease((t - w[1]) / FADE_OUT))
    return 0f
}

/** The stems a part of the stage plot listens to: the drums as one, or as their pieces in newer frames
 *  (without the cymbals when they stand as a part of their own). */
private fun stemsOf(stem: String, all: List<String>, ownHats: Boolean): IntArray = when (stem) {
    "drums" -> all.indexOf("drums").takeIf { it >= 0 }?.let { intArrayOf(it) }
        ?: listOf("kick", "snare", "hats", "hh", "toms", "cym").filter { !(ownHats && it == "hats") }.map(all::indexOf).filter { it >= 0 }.toIntArray()
    else -> all.indexOf(stem).takeIf { it >= 0 }?.let { intArrayOf(it) } ?: IntArray(0)
}

/** A ring running out from a part that came in. */
internal class Ripple(val part: Int, val t0: Long)

/**
 * The parts of [parts] driven by [st]: per part its presence ([vis]), its light ([glow]) and its place
 * ([pan], −1…1). [tick] changes every step, for the draw phase to read; nothing recomposes.
 */
internal class LiveStage(private val st: StageFrames, parts: List<Part>) {
    private val idx = parts.map { p -> stemsOf(p.stem, st.stems, parts.any { it.stem == "hats" }) }
    private val lives = parts.indices.map { p -> lifeComposite(st, idx[p], parts[p].entries) }
    /** A part moves only when its stems are its own: two parts of one stem would meet in one place. */
    private val moves = idx.map { ix -> ix.isNotEmpty() && idx.count { o -> o.any { it in ix } } == 1 }
    val alive = lives.any { it != null }

    val vis = FloatArray(parts.size)
    val glow = FloatArray(parts.size) { 0.2f }
    val pan = FloatArray(parts.size) { parts[it].pan }
    private val target = FloatArray(parts.size) { parts[it].pan }
    val ripples = ArrayList<Ripple>()
    val tick = mutableLongStateOf(0L)
    /** The last step's time, ms (the rings' age is counted from it). */
    var now = 0L
        private set
    private var lastT = -1f

    /** One step towards the playhead [t] (s); true while anything still moves. */
    fun step(t: Float, dtMs: Float, playing: Boolean, nowMs: Long): Boolean {
        now = nowMs
        var moving = false
        val f = (t * st.fps).coerceIn(0f, st.frames - 1.001f)
        val i0 = floor(f).toInt(); val k = f - i0
        for (p in vis.indices) {
            val l = lives[p]
            val want = if (l != null) shownAt(l.wins, t) else 0f
            val light = if (l != null) l.lit[i0] * (1 - k) + l.lit[i0 + 1] * k else 0f
            vis[p] += (want - vis[p]) * (1 - exp(-dtMs / 140f))
            // crisp attack (32 ms) and responsive release (135 ms) so beats and syllables visibly breathe
            glow[p] += (light - glow[p]) * (1 - exp(-dtMs / (if (light > glow[p]) 32f else 135f)))
            if (moves[p] && playing) {
                // a part of several stems stands where their sound is: the louder one pulls it
                var power = 0f; var at = 0f
                for (s in idx[p]) {
                    val w = 10f.pow((st.level(i0, s) * (1 - k) + st.level(i0 + 1, s) * k) / 10f)
                    power += w; at += w * (st.pan(i0, s) * (1 - k) + st.pan(i0 + 1, s) * k)
                }
                if (l != null && power > 0f && 10f * log10(power) > l.gate) target[p] = at / power
            }
            pan[p] += (target[p] - pan[p]) * (1 - exp(-dtMs / PAN_MS))
            // an entry after a pause passed under the playhead (not a seek over it): a ring
            if (playing && t > lastT && t - lastT < 0.5f && l != null && l.entries.any { it > lastT && it <= t }) ripples += Ripple(p, nowMs)
            if (abs(want - vis[p]) > 0.002f || abs(light - glow[p]) > 0.004f || abs(target[p] - pan[p]) > 0.004f) moving = true
        }
        ripples.removeAll { nowMs - it.t0 > RIPPLE_MS }
        lastT = t
        tick.longValue++
        return moving || playing || ripples.isNotEmpty()
    }

    companion object { const val RIPPLE_MS = 1100L }
}

/** The step's time since the last one, ms, held under 64 (a frame after a pause does not jump). */
internal fun stepMs(last: Long, now: Long): Float = if (last == 0L) 16f else min(64f, (now - last) / 1e6f)
