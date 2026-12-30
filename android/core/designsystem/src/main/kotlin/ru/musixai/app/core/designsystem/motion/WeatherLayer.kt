package ru.musixai.app.core.designsystem.motion

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import ru.musixai.app.core.designsystem.MusixTheme
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The weather of a page: one [engine] and the frame loop that moves it, asleep while nothing falls. The
 * page puts the engine's bar and ball where they stand now ([place], called on every step) and draws it
 * twice: [WeatherLayer] behind its words, [WeatherCap] — what lies on the bar — on the bar itself.
 */
@Stable
class WeatherState internal constructor(val engine: WeatherEngine) {
    internal lateinit var loop: ParkingLoop
    internal var awake = false
    internal val frame get() = loop.frame

    /** Another page stands over this one: the weather waits as it is, and goes on from there. */
    var away: Boolean = false
        set(v) { if (field != v) { field = v; if (!v) { engine.forgetBar(); wake() } } }

    /** Something changed (a scroll, a finger, the kind of weather): run until still. */
    fun wake() { if (!awake && !away) { awake = true; loop.wake() } }
}

/**
 * [place] tells the engine where the bar and the ball are, once a frame before the step; [onStep] hears
 * each step (the finger's ticks). Under reduced motion one still picture of the same weather is kept.
 */
@Composable
fun rememberWeather(kind: Falling, onStep: (WeatherEngine) -> Unit = {}, place: (WeatherEngine) -> Unit): WeatherState {
    val state = remember { WeatherState(WeatherEngine()) }
    val engine = state.engine
    val reduced = rememberReducedMotion()
    val loop = rememberParkingLoop { dt ->
        engine.kind = kind
        place(engine)
        val moving = when {
            state.away -> false
            reduced -> { if (engine.fall.isEmpty() && kind != Falling.None) repeat(90) { engine.step(.033f, 0L) }; false }
            else -> { engine.step(dt, SystemClock.uptimeMillis()); onStep(engine); !engine.still }
        }
        state.awake = moving
        moving
    }
    state.loop = loop
    LaunchedEffect(kind, reduced) { if (reduced) engine.reset(); state.wake() }
    return state
}

private fun fade(y: Float, low: Float) = if (y < low) 1f else (1 - (y - low) / 90).coerceIn(0f, 1f)

/** What falls, flies and drips; behind the page's words. Draw-phase only: no recomposition per frame. */
@Composable
fun WeatherLayer(state: WeatherState, modifier: Modifier = Modifier) {
    val dark = MusixTheme.isDark
    Canvas(modifier) {
        state.frame  // read here: the loop redraws the canvas and nothing else
        scale(density, Offset.Zero) { drawWeather(state.engine, dark) }
    }
}

private fun DrawScope.drawWeather(w: WeatherEngine, dark: Boolean) {
    val ink = if (dark) Color(0xFFD6E4FF) else Color(0xFF3A4E80)
    val low = w.bar?.let { max(it.y + it.h, 120f) } ?: 320f
    for (p in w.fall) {
        val f = w.on * fade(p.y, low)
        if (f <= 0f) continue
        if (p.rain) {
            val a = (.13f + .44f * p.z * p.z) * f
            val k = 62 * (.5f + .6f * p.z) / p.v
            val sw = .7f + .65f * p.z
            val end = Offset(p.x, p.y)
            drawLine(ink.copy(alpha = a * .45f), Offset(p.x - k * p.l, p.y - p.l), end, sw, StrokeCap.Round)
            drawLine(ink.copy(alpha = a), Offset(p.x - k * p.l * .4f, p.y - p.l * .4f), end, sw, StrokeCap.Round)
        } else {
            val a = (.34f + .62f * p.z) * f
            if (p.z > .84f) drawFlake(p.x, p.y, p.r * 3.3f, p.a, p.k, a, dark) else drawSnow(p.x, p.y, p.r, a, dark)
        }
    }
    for (q in w.bits) {
        val f = fade(q.y, low)
        if (f <= 0f) continue
        if (q.snow) drawSnow(q.x, q.y, q.r, .96f * f, dark) else drawCircle(ink.copy(alpha = .85f * f), q.r, Offset(q.x, q.y))
    }
    for (q in w.drips) drawLine(ink.copy(alpha = .75f * fade(q.y, low)), Offset(q.x, q.y - min(9f, q.v * .012f)), Offset(q.x, q.y), q.r * 1.5f, StrokeCap.Round)
    for (q in w.rings) {
        val r = 1.5f + q.t * 62 * (.5f + q.z * .6f)
        drawLine(ink.copy(alpha = .6f * (1 - q.t / WeatherEngine.RING_S)), Offset(q.x + q.ny * r, q.y - q.nx * r), Offset(q.x - q.ny * r, q.y + q.nx * r), .8f, StrokeCap.Round)
    }
}

/** Snow is white in both themes; in the light one a soft shade around it keeps it visible. */
private fun DrawScope.drawSnow(x: Float, y: Float, r: Float, a: Float, dark: Boolean) {
    if (!dark) drawCircle(SnowShade.copy(alpha = a * .28f), r + .75f, Offset(x + .3f, y + .6f))
    drawCircle(Color.White.copy(alpha = a), r, Offset(x, y))
}

private val SnowShade = Color(0xFF4A5C92)

/** Three crystals of six branches, drawn as one path each in a 48-unit box. */
private val Flakes: List<Path> by lazy {
    val twigs = listOf(listOf(-9f to 6f, -15f to 4.5f), listOf(-12f to 7f), listOf(-7f to 4f, -12f to 5.5f, -17f to 3.5f))
    twigs.map { set ->
        Path().apply {
            for (a in 0 until 6) {
                val c = cos(a * Math.PI / 3).toFloat()
                val s = sin(a * Math.PI / 3).toFloat()
                fun to(x: Float, y: Float, move: Boolean) { val px = x * c - y * s; val py = x * s + y * c; if (move) moveTo(px, py) else lineTo(px, py) }
                to(0f, 0f, true); to(0f, -21f, false)
                for ((y, l) in set) { to(-l * .86f, y - l * .5f, true); to(0f, y, false); to(l * .86f, y - l * .5f, false) }
            }
        }
    }
}

private fun DrawScope.drawFlake(x: Float, y: Float, side: Float, angle: Float, k: Int, a: Float, dark: Boolean) {
    val z = side / 48f
    translate(x, y) {
        rotate(angle * 57.29578f, Offset.Zero) {
            scale(z, Offset.Zero) {
                if (!dark) drawPath(Flakes[k], SnowShade.copy(alpha = a * .34f), style = Stroke(8f, cap = StrokeCap.Round))
                drawPath(Flakes[k], Color.White.copy(alpha = a), style = Stroke(3f, cap = StrokeCap.Round))
            }
        }
    }
}

/**
 * What lies on the bar, drawn on the bar: it cannot come off it while the page moves. The canvas is the
 * bar's own box; the snow stands above its top edge, so nothing may clip it.
 */
@Composable
fun WeatherCap(state: WeatherState, modifier: Modifier = Modifier) {
    val dark = MusixTheme.isDark
    val outline = remember { Path() }
    Canvas(modifier) {
        state.frame
        scale(density, Offset.Zero) { drawCap(state.engine, outline, dark) }
    }
}

private fun DrawScope.drawCap(w: WeatherEngine, outline: Path, dark: Boolean) {
    val b = w.bar ?: return
    val h = w.depth
    val n = h.size
    if (n < 12) return
    val base = w.ground
    val grain = w.grain
    // the outline is smoothed over three cells and grained by the depth: a thin layer has no torn edge
    fun y(i: Int): Float { val q = (h[max(0, i - 1)] + h[i] * 2 + h[min(n - 1, i + 1)]) / 4; return base[i] - q - grain[i] * min(1f, q / 5) * .9f }
    var top = 0f
    for (x in h) if (x > top) top = x
    if (top > .05f) {
        outline.rewind()
        outline.moveTo(0f, base[0])
        for (i in 0 until n) outline.lineTo(i + .5f, y(i))
        for (i in n - 1 downTo 0) outline.lineTo(i + .5f, base[i] + min(.7f, h[i]))
        outline.close()
        if (!dark) drawPath(outline, Color(0x33425490), style = Stroke(1.6f))
        drawPath(outline, Brush.verticalGradient(listOf(Color.White, if (dark) Color(0xFFC3CFE8) else Color(0xFFDFE6F6)), startY = -max(4f, top), endY = 5f))
        var i = 2
        while (i < n - 2) { if (h[i] > 1.4f && grain[i] > .12f) drawCircle(Color.White, .5f + grain[i] * .5f, Offset(i + .5f, y(i) - .2f)); i += 3 }
    }
    val r = b.h / 2
    val ink = if (dark) Color(0xFFDEEAFF) else Color(0xFF465C92)
    for (q in w.beads) {
        val k = (if (q.u < r) (q.u - r) / r else if (q.u > n - r) (q.u - n + r) / r else 0f).coerceIn(-1f, 1f)
        val s = min(4.6f, min(1f, q.m * 3) + sqrt(q.m) * .92f)
        val top0 = r - sqrt(max(0f, 1 - k * k)) * r
        translate(q.u, top0) {
            rotate(asin(k) * 57.29578f, Offset.Zero) {
                val size = Size(s * 2.3f, s * 1.4f)
                drawArc(ink.copy(alpha = .26f), 180f, 180f, true, Offset(-s * 1.15f, .4f - s * .7f), size)
                drawArc(ink.copy(alpha = .6f), 180f, 180f, false, Offset(-s * 1.15f, .4f - s * .7f), size, style = Stroke(.5f))
                drawCircle(Color.White.copy(alpha = .95f), max(.4f, s * .15f), Offset(-s * .3f, -s * .42f))
            }
        }
    }
}
