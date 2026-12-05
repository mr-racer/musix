package ru.musixai.app.core.designsystem.motion

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.musixai.app.core.designsystem.MusixTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin port of `thinking-orbs` 0.3.2 (MIT © Jakub Antalik, https://libraries.dev/orbs).
 * Nine hand-tuned animated states rendered directly onto Compose [Canvas] in the draw phase
 * (zero recompositions per frame). Strictly coloured dots — no translucent halo or backing disc.
 */
enum class DotOrbState {
    /** Gently morphing face-on ring (idle / rest). */
    Breathing,
    /** Particles on tilted orbits (planner / thinking). */
    Working,
    /** Scan meridian sweeping a dotted globe (general / web search). */
    Searching,
    /** Bands scramble in quarter turns, then click back solved (ranking / picking). */
    Solving,
    /** Waveform rolling through latitude rings (audio / sound search). */
    Listening,
    /** Self-wiring constellation with travelling signals (producers / samples / guests). */
    Connecting,
    /** Three braided strands around the sphere (playlist weaving). */
    Weaving,
    /** Undulating multi-band sash (lyrics search). */
    Composing,
    /** Dotted outline morphing circle → triangle → square (clarify). */
    Shaping,
}

internal data class OrbDot(val x: Float, val y: Float, val z: Float, val r: Float, val white: Float, val a: Float = 1f)
internal data class OrbLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val white: Float, val a: Float, val w: Float)
internal data class OrbFrame(val dots: List<OrbDot>, val lines: List<OrbLine>)

internal data class OrbOpts(
    val latRings: Int = 17,
    val lonDensity: Int = 44,
    val rings: Int = 15,
    val lanes: Int = 5,
    val segs: Int = 88,
    val orbitN: Int = 12,
    val ghostN: Int = 40,
    val nodeN: Int = 30,
    val strandN: Int = 52,
    val signals: Int = 5,
    val particles: Int = 3,
    val moveCount: Int = 14,
    val turns: Int = 3,
    val rBase: Float = 0.6f,
    val rDepth: Float = 1.7f,
    val rBoost: Float = 1f,
    val rActive: Float = 0.3f,
    val rDot: Float = 0.021f,
    val ghostR: Float = 0.9f,
    val ghostA: Float = 0.5f,
    val partR: Float = 1.2f,
    val partRDepth: Float = 1.6f,
    val nodeR: Float = 1.4f,
    val nodeRDepth: Float = 1.8f,
    val thr: Float = 0.72f,
    val lineW: Float = 0.8f,
    val inkFar: Float = 0.62f,
    val inkSpan: Float = 0.54f,
    val rsPow: Float = 0.6f,
    val rMin: Float = 0.3f,
    val iconD: Float = 1f,
    val scanMul: Float = 1f,
    val dimBase: Float = 1f,
    val spin: Float = 1f,
    val faceOn: Boolean = false,
    val bandMul: Float = 1f,
    val wobMul: Float = 1f,
    val spread: Float = 1f,
)

internal data class ResolvedOrb(val state: DotOrbState, val speed: Float, val opts: OrbOpts)

/** Pure geometry engine shared across all Compose draw passes and unit tests. */
internal object DotOrbEngine {
    private val GOLDEN = PI * (3.0 - sqrt(5.0))
    private val TWO_PI = 2.0 * PI

    private fun lerp(a: Double, b: Double, f: Double) = a + (b - a) * f
    private fun frac(x: Double) = x - floor(x)

    private fun hashD(a: Double, b: Double): Double {
        val h = sin(a * 12.9898 + b * 78.233) * 43758.5453
        return h - floor(h)
    }

    private fun vnoise(x: Double, y: Double): Double {
        val xi = floor(x)
        val yi = floor(y)
        var fx = x - xi
        var fy = y - yi
        fx = fx * fx * (3.0 - 2.0 * fx)
        fy = fy * fy * (3.0 - 2.0 * fy)
        val a = hashD(xi, yi)
        val b = hashD(xi + 1.0, yi)
        val c = hashD(xi, yi + 1.0)
        val d = hashD(xi + 1.0, yi + 1.0)
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy
    }

    private fun fibDir(i: Int, n: Int): DoubleArray {
        val y = 1.0 - 2.0 * (i + 0.5) / n
        val rad = sqrt(max(0.0, 1.0 - y * y))
        val a = i * GOLDEN
        return doubleArrayOf(rad * cos(a), y, rad * sin(a))
    }

    private fun angleDelta(a: Double, b: Double) = atan2(sin(a - b), cos(a - b))
    private fun radiusScale(size: Double, pow: Float) = (size / 300.0).pow(pow.toDouble())

    private class Proj(yaw: Double, tilt: Double, val cx: Double, val cy: Double, val scale: Double) {
        private val st = sin(tilt)
        private val ct = cos(tilt)
        private val sy = sin(yaw)
        private val cyw = cos(yaw)
        fun project(x: Double, y: Double, z: Double, out: DoubleArray) {
            val x1 = x * cyw + z * sy
            val z1 = -x * sy + z * cyw
            val y1 = y * ct - z1 * st
            val z2 = y * st + z1 * ct
            out[0] = cx + x1 * scale
            out[1] = cy - y1 * scale
            out[2] = z2
        }
    }

    private fun baseProfile(state: DotOrbState): OrbOpts = when (state) {
        DotOrbState.Searching -> OrbOpts(latRings = 17, lonDensity = 44, rBase = 0.6f, rDepth = 1.7f, rBoost = 1f, inkFar = 0.62f, inkSpan = 0.54f)
        DotOrbState.Working -> OrbOpts(orbitN = 12, ghostN = 40, ghostR = 0.9f, ghostA = 0.5f, particles = 3, partR = 1.2f, partRDepth = 1.6f)
        DotOrbState.Solving -> OrbOpts(latRings = 15, lonDensity = 40, moveCount = 14, rBase = 0.6f, rDepth = 1.7f, rActive = 0.3f, inkFar = 0.62f, inkSpan = 0.54f)
        DotOrbState.Listening -> OrbOpts(rings = 15, lonDensity = 40, rBase = 0.6f, rDepth = 1.7f)
        DotOrbState.Connecting -> OrbOpts(nodeN = 30, thr = 0.72f, signals = 5, nodeR = 1.4f, nodeRDepth = 1.8f, lineW = 0.8f)
        DotOrbState.Weaving -> OrbOpts(strandN = 52, turns = 3, ghostN = 150, rBase = 1.2f, rDepth = 1.8f)
        DotOrbState.Composing -> OrbOpts(lanes = 5, segs = 88, ghostN = 150, rBase = 1.1f, rDepth = 1.7f)
        DotOrbState.Breathing -> OrbOpts(lanes = 5, segs = 88, ghostN = 0, faceOn = true, rBase = 1.1f, rDepth = 1.7f)
        DotOrbState.Shaping -> OrbOpts(rDot = 0.021f, iconD = 1f, rMin = 0.25f)
    }

    private fun scaleCounts(o: OrbOpts, scale: Float): OrbOpts {
        val rt = sqrt(scale.toDouble())
        fun p(v: Int) = max(2, (v * rt).roundToInt())
        fun k(v: Int) = if (v == 0) 0 else max(1, (v * scale).roundToInt())
        return o.copy(
            latRings = p(o.latRings), lonDensity = p(o.lonDensity), rings = p(o.rings),
            lanes = p(o.lanes), segs = p(o.segs),
            orbitN = k(o.orbitN), ghostN = k(o.ghostN), nodeN = k(o.nodeN),
            strandN = k(o.strandN), signals = k(o.signals),
            iconD = max(0.02f, o.iconD * scale),
        )
    }

    private fun scaleRadii(o: OrbOpts, scale: Float): OrbOpts = o.copy(
        rBase = o.rBase * scale, rDepth = o.rDepth * scale, rActive = o.rActive * scale,
        rDot = o.rDot * scale, ghostR = o.ghostR * scale, partR = o.partR * scale,
        partRDepth = o.partRDepth * scale, nodeR = o.nodeR * scale, nodeRDepth = o.nodeRDepth * scale,
    )

    private data class Preset(val speed: Float, val count: Float, val size: Float)

    private fun preset(state: DotOrbState, bucket: Int): Preset = when (state) {
        DotOrbState.Working -> when (bucket) { 20 -> Preset(3.9f, 0.238f, 2.4f); 32 -> Preset(2.907f, 0.425f, 1.685f); else -> Preset(1.885f, 1f, 1f) }
        DotOrbState.Searching -> when (bucket) { 20 -> Preset(2.665f, 0.105f, 1.75f); 32 -> Preset(2.38f, 0.184f, 1.477f); else -> Preset(2.015f, 0.42f, 1.15f) }
        DotOrbState.Solving -> when (bucket) { 20 -> Preset(1.95f, 0.088f, 1.9f); 32 -> Preset(1.896f, 0.154f, 1.495f); else -> Preset(1.82f, 0.35f, 1.05f) }
        DotOrbState.Listening -> when (bucket) { 20 -> Preset(3.998f, 0.105f, 1.6f); 32 -> Preset(4.151f, 0.169f, 1.323f); else -> Preset(4.388f, 0.341f, 1f) }
        DotOrbState.Connecting -> when (bucket) { 20 -> Preset(6.63f, 0.25f, 1.52f); 32 -> Preset(5.01f, 0.494f, 1.257f); else -> Preset(3.315f, 1.35f, 0.95f) }
        DotOrbState.Weaving -> when (bucket) { 20 -> Preset(2.75f, 0.1125f, 1.36f); 32 -> Preset(2.223f, 0.206f, 1.201f); else -> Preset(1.625f, 0.5f, 1f) }
        DotOrbState.Composing -> when (bucket) { 20 -> Preset(3.12f, 0.051f, 1.073f); 32 -> Preset(2.778f, 0.097f, 0.977f); else -> Preset(2.34f, 0.25f, 0.85f) }
        DotOrbState.Breathing -> when (bucket) { 20 -> Preset(3.78f, 0.028f, 1.622f); 32 -> Preset(3.552f, 0.068f, 1.31f); else -> Preset(3.24f, 0.25f, 0.956f) }
        DotOrbState.Shaping -> when (bucket) { 20 -> Preset(2.08f, 0.53f, 1.011f); 32 -> Preset(2.206f, 0.594f, 0.692f); else -> Preset(2.405f, 0.702f, 0.395f) }
    }

    fun resolve(state: DotOrbState, dpSize: Float, hero: Boolean): ResolvedOrb {
        if (hero && dpSize >= 96f) {
            var o = baseProfile(state)
            o = scaleCounts(o, if (state == DotOrbState.Connecting) 1f else 0.8f)
            o = scaleRadii(o, if (state == DotOrbState.Shaping) 0.88f else 1.25f)
            o = applyExtras(state, o, 64)
            return ResolvedOrb(state, preset(state, 64).speed * 0.52f, o)
        }
        val bucket = when { dpSize >= 44f -> 64; dpSize >= 26f -> 32; else -> 20 }
        val p = preset(state, bucket)
        var o = baseProfile(state)
        if (p.count != 1f) o = scaleCounts(o, p.count)
        if (p.size != 1f) o = scaleRadii(o, p.size)
        o = applyExtras(state, o, bucket)
        return ResolvedOrb(state, p.speed, o)
    }

    private fun applyExtras(state: DotOrbState, o: OrbOpts, bucket: Int): OrbOpts = when (state) {
        DotOrbState.Searching -> o.copy(scanMul = when (bucket) { 20 -> 4.335f; 32 -> 4.23f; else -> 4.08f }, dimBase = 0.45f)
        DotOrbState.Composing -> o.copy(spin = 0f, bandMul = when (bucket) { 20 -> 4.94f; 32 -> 4.49f; else -> 3.9f }, wobMul = 1f)
        DotOrbState.Breathing -> o.copy(spin = 0f, bandMul = when (bucket) { 20 -> 3.968f; 32 -> 3.826f; else -> 3.627f }, wobMul = when (bucket) { 20 -> 0.565f; 32 -> 0.475f; else -> 0.368f })
        DotOrbState.Shaping -> o.copy(spread = 1.45f)
        else -> o
    }

    fun frame(resolved: ResolvedOrb, sizePx: Float, tSec: Double): OrbFrame {
        val sz = sizePx.toDouble()
        val t = tSec * resolved.speed
        val o = resolved.opts
        return when (resolved.state) {
            DotOrbState.Working -> frameOrbits(sz, t, o)
            DotOrbState.Searching -> frameGlobe(sz, t, o)
            DotOrbState.Solving -> frameRubik(sz, t, o)
            DotOrbState.Listening -> frameWave(sz, t, o)
            DotOrbState.Connecting -> frameWeb(sz, t, o)
            DotOrbState.Weaving -> frameBraid(sz, t, o)
            DotOrbState.Composing, DotOrbState.Breathing -> frameRibbon(sz, t, o)
            DotOrbState.Shaping -> frameMorph(sz, t, o)
        }
    }

    private fun finalize(dots: MutableList<OrbDot>, lines: MutableList<OrbLine>, rMin: Float): OrbFrame {
        val visible = dots.filter { it.a >= 0.02f }.map { if (it.r < rMin) it.copy(r = rMin) else it }.sortedBy { it.z }
        val visLines = if (lines.isEmpty()) emptyList() else lines.filter { it.a >= 0.02f }
        return OrbFrame(visible, visLines)
    }

    private fun frameOrbits(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.82
        val pt = Proj(t * 0.12, 0.3, cx, cy, 1.0)
        val rs = radiusScale(size, o.rsPow)
        val dots = ArrayList<OrbDot>(o.orbitN * (o.ghostN + o.particles))
        val out = DoubleArray(3)
        for (orb in 0 until o.orbitN) {
            val h1 = hashD(orb.toDouble(), 1.7); val h2 = hashD(orb.toDouble(), 5.2); val h3 = hashD(orb.toDouble(), 8.9)
            val ro = rad * (0.45 + 0.52 * h1)
            val th = h1 * TWO_PI; val phi = acos((2.0 * h2 - 1.0).coerceIn(-1.0, 1.0))
            val nx = sin(phi) * cos(th); val ny = cos(phi); val nz = sin(phi) * sin(th)
            var ux = -ny; var uy = nx
            val ul = max(1e-6, sqrt(ux * ux + uy * uy))
            ux /= ul; uy /= ul
            val vx = -nz * uy; val vy = nz * ux; val vz = nx * uy - ny * ux
            val sp = (0.25 + 0.55 * h3) * if (h3 > 0.5) 1.0 else -1.0
            for (k in 0 until o.ghostN) {
                val a = k.toDouble() / o.ghostN * TWO_PI
                val ca = cos(a); val sa = sin(a)
                pt.project((ux * ca + vx * sa) * ro, (uy * ca + vy * sa) * ro, (vz * sa) * ro, out)
                val depth = (out[2] / ro + 1.0) / 2.0
                dots += OrbDot(out[0].toFloat(), out[1].toFloat(), out[2].toFloat(), (o.ghostR * rs).toFloat(), 0.72f, (o.ghostA * (0.4 + 0.6 * depth)).toFloat())
            }
            for (m in 0 until o.particles) {
                val a = t * sp + m.toDouble() / o.particles * TWO_PI + h2 * 6.0
                val ca = cos(a); val sa = sin(a)
                pt.project((ux * ca + vx * sa) * ro, (uy * ca + vy * sa) * ro, (vz * sa) * ro, out)
                val depth = (out[2] / ro + 1.0) / 2.0
                dots += OrbDot(out[0].toFloat(), out[1].toFloat(), out[2].toFloat(), ((o.partR + o.partRDepth * depth) * rs).toFloat(), (0.3 - 0.22 * depth).toFloat())
            }
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }

    private fun frameGlobe(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val spin = 0.5; val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.82
        val pt = Proj(t * spin, 0.4 + 0.06 * sin(t * 0.35), cx, cy, rad)
        val scan = t * (spin + (1.7 - spin) * o.scanMul)
        val rs = radiusScale(size, o.rsPow)
        val dots = ArrayList<OrbDot>(o.latRings * o.lonDensity)
        val out = DoubleArray(3)
        for (li in 0..o.latRings) {
            val lat = -PI / 2.0 + li.toDouble() / o.latRings * PI
            val cosLat = cos(lat); val sinLat = sin(lat)
            val lonCount = max(1, (abs(cosLat) * o.lonDensity).roundToInt())
            for (lj in 0 until lonCount) {
                val lon = lj.toDouble() / lonCount * TWO_PI
                pt.project(cosLat * cos(lon), sinLat, cosLat * sin(lon), out)
                val z = out[2]; val depth = (z + 1.0) / 2.0
                val d = angleDelta(lon + t * spin, scan)
                val boost = exp(-(d * d) / 0.18) * max(0.0, z)
                dots += OrbDot(
                    out[0].toFloat(), out[1].toFloat(), z.toFloat(),
                    ((o.rBase + o.rDepth * depth + o.rBoost * boost) * rs).toFloat(),
                    (o.inkFar - o.inkSpan * depth).toFloat(),
                    (o.dimBase + (1.0 - o.dimBase) * min(1.0, boost)).toFloat(),
                )
            }
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }

    private data class Move(val axis: Int, val lo: Double, val hi: Double, val ang: Double)

    private fun frameRubik(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.82
        val pt = Proj(t * 0.55, 0.35 + 0.1 * sin(t * 0.9), cx, cy, rad)
        val rs = radiusScale(size, o.rsPow)
        val count = o.moveCount
        val moves = Array(count) { i ->
            val axis = min(2, floor(hashD(i.toDouble(), 2.3) * 3.0).toInt())
            val lo = -1.0 + 0.5 * min(3, floor(hashD(i.toDouble(), 5.9) * 4.0).toInt())
            val dir = if (hashD(i.toDouble(), 7.7) < 0.5) 1.0 else -1.0
            Move(axis, lo, lo + 0.5, dir * PI / 2.0)
        }
        val slotDur = 0.42; val rest = 1.2
        val cyc = 2.0 * count * slotDur + rest
        val tc = ((t % cyc) + cyc) % cyc
        val amount = DoubleArray(count)
        var active = -1
        if (tc < 2.0 * count * slotDur) {
            val slot = floor(tc / slotDur).toInt()
            val p = (tc - slot * slotDur) / slotDur
            val cl = min(1.0, p / 0.7)
            val ep = 1.0 - (1.0 - cl).pow(3.0)
            if (slot < count) {
                for (i in 0 until slot) amount[i] = 1.0
                amount[slot] = ep; active = slot
            } else {
                val u = 2 * count - 1 - slot
                for (i in 0 until u) amount[i] = 1.0
                amount[u] = 1.0 - ep; active = u
            }
        }
        val dots = ArrayList<OrbDot>(o.latRings * o.lonDensity)
        val out = DoubleArray(3)
        for (li in 0..o.latRings) {
            val lat = -PI / 2.0 + li.toDouble() / o.latRings * PI
            val cosLat = cos(lat); val sinLat = sin(lat)
            val lonCount = max(1, (abs(cosLat) * o.lonDensity).roundToInt())
            for (lj in 0 until lonCount) {
                val lon = lj.toDouble() / lonCount * TWO_PI
                var x = cosLat * cos(lon); var y = sinLat; var z = cosLat * sin(lon)
                var inAct = false
                for (mi in 0 until count) {
                    val am = amount[mi]; if (am <= 0.0) continue
                    val mv = moves[mi]
                    val coord = when (mv.axis) { 0 -> x; 1 -> y; else -> z }
                    if (coord < mv.lo || coord >= mv.hi) continue
                    if (mi == active) inAct = true
                    val a = mv.ang * am; val ca = cos(a); val sa = sin(a)
                    when (mv.axis) {
                        0 -> { val y2 = y * ca - z * sa; z = y * sa + z * ca; y = y2 }
                        1 -> { val x2 = x * ca + z * sa; z = -x * sa + z * ca; x = x2 }
                        else -> { val x2 = x * ca - y * sa; y = x * sa + y * ca; x = x2 }
                    }
                }
                pt.project(x, y, z, out)
                val zr = out[2]; val depth = (zr + 1.0) / 2.0
                dots += OrbDot(
                    out[0].toFloat(), out[1].toFloat(), zr.toFloat(),
                    ((o.rBase + o.rDepth * depth + if (inAct) o.rActive else 0f) * rs).toFloat(),
                    (o.inkFar - o.inkSpan * depth - if (inAct) 0.14 else 0.0).toFloat(),
                )
            }
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }

    private fun frameWave(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.874
        val pt = Proj(t * 0.18, 0.38, cx, cy, 1.0)
        val rs = radiusScale(size, o.rsPow)
        val dots = ArrayList<OrbDot>(o.rings * o.lonDensity)
        val out = DoubleArray(3)
        for (ri in 0..o.rings) {
            val lat = -PI / 2.0 + ri.toDouble() / o.rings * PI
            val cosLat = cos(lat); val sinLat = sin(lat)
            val w = 0.62 * sin(t * 2.1 - ri * 0.52) + 0.38 * sin(t * 1.27 + ri * 0.83)
            val rr = rad * (0.88 + 0.105 * w)
            val lonCount = max(1, (abs(cosLat) * o.lonDensity).roundToInt())
            val crest = max(0.0, w)
            for (lj in 0 until lonCount) {
                val lon = lj.toDouble() / lonCount * TWO_PI
                pt.project(cosLat * cos(lon) * rr, sinLat * rr, cosLat * sin(lon) * rr, out)
                val depth = (out[2] / rad + 1.0) / 2.0
                dots += OrbDot(
                    out[0].toFloat(), out[1].toFloat(), out[2].toFloat(),
                    ((o.rBase + o.rDepth * depth) * (1.0 + 0.4 * crest) * rs).toFloat(),
                    (0.66 - 0.56 * depth - 0.1 * crest).toFloat(),
                )
            }
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }

    private fun frameWeb(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.8 * o.spread
        val pt = Proj(t * 0.12, 0.32, cx, cy, rad)
        val rs = radiusScale(size, o.rsPow)
        val n = o.nodeN
        val nodes = Array(n) { i ->
            val d = fibDir(i, n)
            val x = d[0] + 0.3 * (vnoise(i * 0.31 + 9.0, t * 0.24) - 0.5) * 2.0
            val y = d[1] + 0.3 * (vnoise(i * 0.53 + 27.0, t * 0.21) - 0.5) * 2.0
            val z = d[2] + 0.3 * (vnoise(i * 0.77 + 55.0, t * 0.27) - 0.5) * 2.0
            val l = max(1e-6, sqrt(x * x + y * y + z * z))
            doubleArrayOf(x / l, y / l, z / l)
        }
        val proj = Array(n) { i -> DoubleArray(3).also { pt.project(nodes[i][0], nodes[i][1], nodes[i][2], it) } }
        val lines = ArrayList<OrbLine>()
        val dots = ArrayList<OrbDot>(n + o.signals)
        val thr = o.thr.toDouble()
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val dx = nodes[i][0] - nodes[j][0]; val dy = nodes[i][1] - nodes[j][1]; val dz = nodes[i][2] - nodes[j][2]
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                if (dist >= thr) continue
                val depth = ((proj[i][2] + proj[j][2]) / 2.0 + 1.0) / 2.0
                lines += OrbLine(
                    proj[i][0].toFloat(), proj[i][1].toFloat(), proj[j][0].toFloat(), proj[j][1].toFloat(),
                    0.42f, ((1.0 - dist / thr) * (0.3 + 0.55 * depth)).toFloat(), max(0.6, o.lineW * rs).toFloat(),
                )
            }
        }
        for (i in 0 until n) {
            val z = proj[i][2]; val depth = (z + 1.0) / 2.0
            val pulse = 1.0 + 0.25 * sin(t * 1.4 + i * 2.7)
            dots += OrbDot(proj[i][0].toFloat(), proj[i][1].toFloat(), z.toFloat(), ((o.nodeR + o.nodeRDepth * depth) * pulse * rs).toFloat(), (0.55 - 0.45 * depth).toFloat())
        }
        val out = DoubleArray(3)
        for (s in 0 until o.signals) {
            val seg = floor(t * 0.55 + s * 7.31)
            val a = floor(hashD(seg, s * 3.1 + 1.7) * n).toInt().coerceIn(0, n - 1)
            val b = floor(hashD(seg, s * 5.7 + 4.2) * n).toInt().coerceIn(0, n - 1)
            if (a == b) continue
            val f = frac(t * 0.55 + s * 7.31)
            val x = lerp(nodes[a][0], nodes[b][0], f); val y = lerp(nodes[a][1], nodes[b][1], f); val z = lerp(nodes[a][2], nodes[b][2], f)
            val l = max(1e-6, sqrt(x * x + y * y + z * z))
            pt.project(x / l, y / l, z / l, out)
            val depth = (out[2] + 1.0) / 2.0
            dots += OrbDot(out[0].toFloat(), out[1].toFloat(), out[2].toFloat(), ((o.nodeR * 1.5 + o.nodeRDepth * depth) * rs).toFloat(), 0.05f, (0.5 + 0.5 * depth).toFloat())
        }
        return finalize(dots, lines, o.rMin)
    }

    private fun frameBraid(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.76
        val pt = Proj(t * 0.4, 0.3, cx, cy, 1.0)
        val rs = radiusScale(size, o.rsPow)
        val dots = ArrayList<OrbDot>(o.ghostN + 3 * o.strandN)
        val out = DoubleArray(3)
        for (i in 0 until o.ghostN) {
            val d = fibDir(i, o.ghostN)
            pt.project(d[0] * rad, d[1] * rad, d[2] * rad, out)
            val depth = (out[2] / rad + 1.0) / 2.0
            dots += OrbDot(out[0].toFloat(), out[1].toFloat(), out[2].toFloat(), (0.8 * rs).toFloat(), 0.78f, (0.1 + 0.22 * depth).toFloat())
        }
        for (s in 0..2) {
            val phase = s / 3.0 * TWO_PI
            for (i in 0 until o.strandN) {
                val u = (frac(i.toDouble() / o.strandN + t * 0.045) * 2.0 - 1.0) * 0.96
                val surf = sqrt(max(0.0, 1.0 - u * u))
                val endFade = min(1.0, (1.0 - abs(u)) / 0.1)
                val a = u * PI * o.turns + phase
                val weave = 1.0 + 0.075 * sin(u * PI * o.turns * 2.0 + phase * 2.0 + t * 0.8)
                val rr = surf * rad * weave
                pt.project(cos(a) * rr, u * rad * weave, sin(a) * rr, out)
                val depth = (out[2] / rad + 1.0) / 2.0
                dots += OrbDot(out[0].toFloat(), out[1].toFloat(), out[2].toFloat(), ((o.rBase + o.rDepth * depth) * rs).toFloat(), (0.55 - 0.45 * depth).toFloat(), (endFade * (0.45 + 0.55 * depth)).toFloat())
            }
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }

    private fun frameRibbon(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val cx = size / 2.0; val cy = size / 2.0; val rad = size / 2.0 * 0.78
        val camTilt = 0.3
        val pt = Proj(t * 0.1 * o.spin, camTilt, cx, cy, 1.0)
        val rs = radiusScale(size, o.rsPow)
        val lanes = max(1, (o.lanes * o.bandMul).roundToInt())
        val dots = ArrayList<OrbDot>(o.ghostN + lanes * o.segs)
        val out = DoubleArray(3)
        for (i in 0 until o.ghostN) {
            val d = fibDir(i, o.ghostN)
            pt.project(d[0] * rad, d[1] * rad, d[2] * rad, out)
            val depth = (out[2] / rad + 1.0) / 2.0
            dots += OrbDot(out[0].toFloat(), out[1].toFloat(), out[2].toFloat(), (0.8 * rs).toFloat(), 0.78f, (0.1 + 0.22 * depth).toFloat())
        }
        val ya = t * 0.24 * o.spin
        val ta = if (o.faceOn) -camTilt else 0.55 + 0.3 * sin(t * 0.18) * o.spin
        val ux = cos(ya); val uz = sin(ya)
        val vx = -uz * sin(ta); val vy = cos(ta); val vz = ux * sin(ta)
        val nx = -uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy
        val wobAmp = 0.23 * o.wobMul
        val baseR = if (o.faceOn) rad / (1.0 + 0.85 * wobAmp) else rad
        for (w in 0 until lanes) {
            val laneOff = (w - (lanes - 1) / 2.0) * 0.075
            val edge = abs(w - (lanes - 1) / 2.0) / max(1.0, (lanes - 1) / 2.0)
            for (k in 0 until o.segs) {
                val a = k.toDouble() / o.segs * TWO_PI
                val wob = (0.16 * sin(a * 3.0 - t * 1.7 + w * 0.22) + 0.07 * sin(a * 5.0 + t * 1.1)) * o.wobMul
                val radial = if (o.faceOn) 1.0 + wob else 1.0
                val off = if (o.faceOn) laneOff else laneOff + wob
                val ca = cos(a); val sa = sin(a)
                val x = ux * ca + vx * sa + nx * off
                val y = vy * sa + ny * off
                val z = uz * ca + vz * sa + nz * off
                val l = sqrt(x * x + y * y + z * z)
                val rr = baseR * radial
                pt.project(x / l * rr, y / l * rr, z / l * rr, out)
                val depth = (out[2] / rad + 1.0) / 2.0
                dots += OrbDot(
                    out[0].toFloat(), out[1].toFloat(), out[2].toFloat(),
                    ((o.rBase + o.rDepth * depth) * (1.0 - 0.25 * edge) * rs).toFloat(),
                    (0.52 - 0.44 * depth + 0.18 * edge).toFloat(),
                    (0.4 + 0.6 * depth).toFloat(),
                )
            }
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }

    private fun polyPath(verts: Array<DoubleArray>): (Double) -> DoubleArray {
        val v = verts.size
        val len = DoubleArray(v)
        var total = 0.0
        for (i in 0 until v) {
            val a = verts[i]; val b = verts[(i + 1) % v]
            len[i] = hypot(b[0] - a[0], b[1] - a[1]); total += len[i]
        }
        return { f ->
            var target = f * total
            var i = 0
            while (target > len[i] && i < v - 1) { target -= len[i]; i++ }
            val a = verts[i]; val b = verts[(i + 1) % v]
            val ff = if (len[i] > 0.0) min(1.0, target / len[i]) else 0.0
            doubleArrayOf(a[0] + (b[0] - a[0]) * ff, a[1] + (b[1] - a[1]) * ff)
        }
    }

    private val circlePath: (Double) -> DoubleArray = { f ->
        val a = -PI / 2.0 + f * TWO_PI
        doubleArrayOf(cos(a) * 0.24, sin(a) * 0.24)
    }
    private val triPath = polyPath(arrayOf(doubleArrayOf(0.0, -0.26), doubleArrayOf(0.24, 0.16), doubleArrayOf(-0.24, 0.16)))
    private val sqPath = polyPath(arrayOf(doubleArrayOf(0.0, -0.2), doubleArrayOf(0.2, -0.2), doubleArrayOf(0.2, 0.2), doubleArrayOf(-0.2, 0.2), doubleArrayOf(-0.2, -0.2)))
    private val shapes = arrayOf(circlePath, triPath, sqPath)

    private fun frameMorph(size: Double, t: Double, o: OrbOpts): OrbFrame {
        val hold = 1.4; val morph = 0.9; val segDur = hold + morph
        val kCount = shapes.size
        val cyc = segDur * kCount
        val tc = ((t % cyc) + cyc) % cyc
        val k = floor(tc / segDur).toInt().coerceIn(0, kCount - 1)
        val local = tc - k * segDur
        val m = if (local > hold) { val x = (local - hold) / morph; x * x * (3.0 - 2.0 * x) } else 0.0
        val pA = shapes[k]; val pB = shapes[(k + 1) % kCount]
        val samples = 160
        val pts = Array(samples) { i ->
            val f = i.toDouble() / samples
            val a = pA(f); val b = pB(f)
            doubleArrayOf((a[0] + (b[0] - a[0]) * m) * o.spread, (a[1] + (b[1] - a[1]) * m) * o.spread)
        }
        val len = DoubleArray(samples)
        var total = 0.0
        for (i in 0 until samples) {
            val a = pts[i]; val b = pts[(i + 1) % samples]
            len[i] = hypot(b[0] - a[0], b[1] - a[1]); total += len[i]
        }
        val n = max(6, (34.0 * o.iconD).roundToInt())
        val re = o.rDot * 1.35 * o.spread
        val pulse = 1.0 + 0.02 * sin(local * 3.1)
        val c2 = size / 2.0
        val dots = ArrayList<OrbDot>(n)
        var seg = 0; var acc = 0.0
        for (i in 0 until n) {
            val target = i.toDouble() / n * total
            while (acc + len[seg] < target && seg < samples - 1) { acc += len[seg]; seg++ }
            val a = pts[seg]; val b = pts[(seg + 1) % samples]
            val f = if (len[seg] > 0.0) min(1.0, (target - acc) / len[seg]) else 0.0
            val x = (a[0] + (b[0] - a[0]) * f) * pulse
            val y = (a[1] + (b[1] - a[1]) * f) * pulse
            dots += OrbDot((c2 + x * size).toFloat(), (c2 + y * size).toFloat(), 0f, max(0.35, re * size).toFloat(), 0.1f)
        }
        return finalize(dots, mutableListOf(), o.rMin)
    }
}

private val Swift = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Lift the tint halfway to white on dark backgrounds and deepen on light ones so depth shading reads cleanly. */
private fun dotColor(w: Float, alpha: Float, dark: Boolean, tint: Color): Color {
    val wc = w.coerceIn(0f, 1f)
    val r: Float; val g: Float; val b: Float
    if (dark) {
        val lr = tint.red + (1f - tint.red) * 0.38f
        val lg = tint.green + (1f - tint.green) * 0.38f
        val lb = tint.blue + (1f - tint.blue) * 0.38f
        r = lr * (1f - wc); g = lg * (1f - wc); b = lb * (1f - wc)
    } else {
        val dr = tint.red * 0.62f
        val dg = tint.green * 0.62f
        val db = tint.blue * 0.62f
        r = dr + (1f - dr) * wc; g = dg + (1f - dg) * wc; b = db + (1f - db) * wc
    }
    return Color(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f), (alpha * tint.alpha).coerceIn(0f, 1f))
}


/** Sort dots into a continuous angular-radial ribbon so morph paths stay short and organic. */
internal fun sortDotsForMorph(dots: List<OrbDot>, cx: Float, cy: Float): List<OrbDot> {
    if (dots.size <= 1) return dots
    return dots.sortedWith(
        compareBy<OrbDot>(
            {
                val ang = atan2((it.y - cy).toDouble(), (it.x - cx).toDouble())
                // Quantize into 16 angular sectors and wind outward inside each sector
                floor(((ang + PI) / (2.0 * PI)) * 16.0).toInt().coerceIn(0, 15)
            },
            {
                val dx = it.x - cx
                val dy = it.y - cy
                dx * dx + dy * dy
            },
            { it.z },
        ),
    )
}

/**
 * Continuous particle morph between two [OrbFrame]s (`t` in `0f..1f`).
 * Extra dots bud smoothly out of / converge smoothly into their nearest paired partner dot
 * with zero sudden pop-in, and constellation edges cross-fade gently.
 */
internal fun morphOrbFrames(
    fromSorted: List<OrbDot>,
    fromLines: List<OrbLine>,
    toFrame: OrbFrame,
    t: Float,
    cx: Float,
    cy: Float,
): OrbFrame {
    val p = t.coerceIn(0f, 1f)
    if (p <= 0.0005f) return OrbFrame(fromSorted.sortedBy { it.z }, fromLines)
    if (p >= 0.9995f) return toFrame

    val toSorted = sortDotsForMorph(toFrame.dots, cx, cy)
    val nFrom = fromSorted.size
    val nTo = toSorted.size
    if (nFrom == 0) return toFrame
    if (nTo == 0) return OrbFrame(emptyList(), emptyList())

    val count = max(nFrom, nTo)
    // Gentle perpendicular arc peaking at mid-morph so particles feel fluid rather than stiffly linear
    val swirl = sin(p * PI).toFloat() * 0.065f
    val dots = ArrayList<OrbDot>(count)

    for (i in 0 until count) {
        val aIdx = if (nFrom == count) i else ((i.toFloat() / max(1, count - 1)) * (nFrom - 1)).roundToInt().coerceIn(0, nFrom - 1)
        val bIdx = if (nTo == count) i else ((i.toFloat() / max(1, count - 1)) * (nTo - 1)).roundToInt().coerceIn(0, nTo - 1)
        val a = fromSorted[aIdx]
        val b = toSorted[bIdx]

        // Distinguish primary 1:1 paired dots from budding / retiring overflow dots
        val budding = nFrom < nTo && i > 0 && aIdx == (((i - 1).toFloat() / max(1, count - 1)) * (nFrom - 1)).roundToInt().coerceIn(0, nFrom - 1)
        val retiring = nTo < nFrom && i > 0 && bIdx == (((i - 1).toFloat() / max(1, count - 1)) * (nTo - 1)).roundToInt().coerceIn(0, nTo - 1)

        val dx = b.x - a.x
        val dy = b.y - a.y
        val dir = if ((i and 1) == 0) 1f else -1f
        val x = a.x + dx * p - dy * swirl * dir
        val y = a.y + dy * p + dx * swirl * dir
        val z = a.z + (b.z - a.z) * p
        val white = a.white + (b.white - a.white) * p

        val r: Float
        val alpha: Float
        when {
            budding -> {
                val k = ((p - 0.12f) / 0.88f).coerceIn(0f, 1f)
                r = b.r * (0.15f + 0.85f * k)
                alpha = b.a * k * k
            }
            retiring -> {
                val k = (1f - p / 0.88f).coerceIn(0f, 1f)
                r = a.r * (0.15f + 0.85f * k)
                alpha = a.a * k * k
            }
            else -> {
                r = a.r + (b.r - a.r) * p
                alpha = a.a + (b.a - a.a) * p
            }
        }
        if (r > 0.05f && alpha > 0.008f) {
            dots.add(OrbDot(x, y, z, r, white, alpha))
        }
    }
    dots.sortBy { it.z }

    val lines = if (fromLines.isEmpty() && toFrame.lines.isEmpty()) {
        emptyList()
    } else {
        val outAlpha = (1f - p).pow(1.4f)
        val inAlpha = p.pow(1.4f)
        ArrayList<OrbLine>(fromLines.size + toFrame.lines.size).apply {
            if (outAlpha > 0.01f) {
                for (l in fromLines) add(l.copy(a = l.a * outAlpha))
            }
            if (inAlpha > 0.01f) {
                for (l in toFrame.lines) add(l.copy(a = l.a * inAlpha))
            }
        }
    }
    return OrbFrame(dots, lines)
}

private val OrbMorphEase = CubicBezierEasing(0.28f, 0.0f, 0.18f, 1.0f)

private class OrbRenderMemo {
    var lastFrame: OrbFrame? = null
    var lastSizePx: Float = 0f
    var fromSorted: List<OrbDot>? = null
    var fromLines: List<OrbLine> = emptyList()
}

private fun DrawScope.drawOrbFrame(frame: OrbFrame, dark: Boolean, tint: Color) {
    if (frame.lines.isNotEmpty()) {
        for (l in frame.lines) {
            drawLine(dotColor(l.white, l.a, dark, tint), Offset(l.x1, l.y1), Offset(l.x2, l.y2), strokeWidth = l.w)
        }
    }
    for (d in frame.dots) {
        drawCircle(dotColor(d.white, d.a, dark, tint), radius = d.r, center = Offset(d.x, d.y))
    }
}

/**
 * Animated dotted orb for AI states (`thinking-orbs` port).
 * Runs its clock only in the draw phase (`withFrameNanos` → `Canvas`), stops completely when
 * [paused] or under reduced motion, and cross-fades cleanly between states (scale + subtle blur).
 */
@Composable
fun DotOrb(
    state: DotOrbState,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    speed: Float = 1f,
    paused: Boolean = false,
) {
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val running = !paused && !reduced
    var clock by remember { mutableFloatStateOf(1.7f) }

    LaunchedEffect(running, speed) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last).coerceIn(0L, 48_000_000L)) / 1_000_000_000f
                last = now
                clock += dt * speed
            }
        }
    }

    // Track ONLY geometry state for particle morphing — color flows straight into the draw phase
    // so an animated color (`animateColorAsState`) never interrupts or resets an active morph!
    val memo = remember { OrbRenderMemo() }
    var targetState by remember { mutableStateOf(state) }
    val morph = remember { Animatable(1f) }

    LaunchedEffect(state) {
        if (state == targetState) return@LaunchedEffect
        val prev = memo.lastFrame
        val prevPx = memo.lastSizePx
        targetState = state
        if (reduced || prev == null || prevPx <= 0f) {
            memo.fromSorted = null
            memo.fromLines = emptyList()
            morph.snapTo(1f)
        } else {
            val half = prevPx * 0.5f
            memo.fromSorted = sortDotsForMorph(prev.dots, half, half)
            memo.fromLines = prev.lines
            morph.snapTo(0f)
            morph.animateTo(1f, tween(580, easing = OrbMorphEase))
            memo.fromSorted = null
            memo.fromLines = emptyList()
        }
    }

    val curResolved = remember(targetState, size, hero) { DotOrbEngine.resolve(targetState, size.value, hero) }

    Canvas(modifier.size(size)) {
        val side = min(this.size.width, this.size.height)
        val liveTarget = DotOrbEngine.frame(curResolved, side, clock.toDouble())
        val p = morph.value
        val fromDots = memo.fromSorted
        val rendered = if (fromDots != null && p < 0.999f && abs(side - memo.lastSizePx) < 2f) {
            val half = side * 0.5f
            morphOrbFrames(fromDots, memo.fromLines, liveTarget, p, half, half)
        } else {
            liveTarget
        }
        memo.lastFrame = rendered
        memo.lastSizePx = side
        drawOrbFrame(rendered, dark, color)
    }
}
