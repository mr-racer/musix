package ru.musixai.app.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collectLatest
import ru.musixai.app.core.designsystem.DarkMusixColors
import ru.musixai.app.core.designsystem.MusixFontFamilies
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.control.PlayPauseGlyph
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.LiquidGlass
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.SoundField
import ru.musixai.app.core.model.TrackSound
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private val HUE = mapOf(
    "vocals" to Color(255, 223, 177), "guitar" to Color(254, 172, 136), "piano" to Color(140, 224, 198),
    "other" to Color(195, 180, 250), "bass" to Color(125, 184, 246), "kick" to Color(232, 138, 174),
    "snare" to Color(244, 160, 198), "toms" to Color(208, 144, 198), "hh" to Color(250, 198, 222),
    "cym" to Color(250, 214, 234), "drums" to Color(240, 150, 188),
)
/** A part heard but not named. */
private val PLAIN = Color(190, 197, 214)

/** The same hue, fuller: what a loud stroke is drawn in. */
private fun deep(c: Color): Color {
    val m = (c.red + c.green + c.blue) / 3
    fun f(v: Float) = (m + (v - m) * 1.7f - 14 / 255f).coerceIn(0f, 1f)
    return Color(f(c.red), f(c.green), f(c.blue))
}

/** The field's measures in dp, for a stage 403 wide with at most seven rows on it. */
private object Plot {
    const val LEFT = 20f; const val NAMES = 154f; const val SIDE = 22f
    const val STEP_MIN = 44f; const val STEP_MAX = 94f
    const val FONT_MIN = 15.5f; const val FONT_MAX = 19f
    const val HALF_MIN = 20f; const val HALF_MAX = 38f
    const val GAP = 6.5f; const val PEN = 3f; const val FILL = 0.43f
}

private fun between(a: Float, b: Float, k: Float) = a + (b - a) * k.coerceIn(0f, 1f)

/** A part's look: its colours, its glyph, its name in one line and, when it has two words, in two. */
private class Look(val soft: Color, val full: Color, val ink: Color, val glyph: List<Pair<Path, Boolean>>, val one: TextLayoutResult, val two: TextLayoutResult?)

/**
 * The «Звук» side: the sound field over the three scales. It is watched, not pressed (the owner,
 * 2026-12-26): a tap anywhere pauses the song, as on the cover, and a glass mark says so; a swipe turns
 * the song. The screen stays on while it plays.
 */
@Composable
internal fun FieldFace(s: TrackSound, field: SoundField?, clock: Clock, accent: Color, height: Dp, playing: Boolean, open: Boolean, taps: Int) {
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    val small = height < 330.dp
    val top = if (small) 50f else 64f
    val bottom = if (small) 16f else 26f

    val live = remember(field) { field?.let { LiveField(it, Plot.STEP_MAX) } }
    val playNow by rememberUpdatedState(playing)
    // what the rows may take, dp: the stage without the scales and the edges
    val room by rememberUpdatedState(height.value - SCALES - top - bottom)
    LaunchedEffect(live, open, reduced) {
        val l = live ?: return@LaunchedEffect
        if (!open) return@LaunchedEffect
        if (reduced) { // a still picture of the second under the playhead
            snapshotFlow { floor(clock.sec) }.collectLatest { l.step(clock.sec, 0f, room, still = true) }
            return@LaunchedEffect
        }
        snapshotFlow { if (playNow) -1f else clock.sec }.collectLatest {
            var last = 0L
            while (true) {
                val go = withFrameNanos { n -> val dt = stepMs(last, n); last = n; l.step(clock.sec, dt, room) }
                if (!go && !playNow) break
            }
        }
    }
    // it is watched with the hands off the phone: the screen does not go dark on it
    val view = LocalView.current
    DisposableEffect(view, playing && open) {
        view.keepScreenOn = playing && open
        onDispose { view.keepScreenOn = false }
    }

    val measurer = rememberTextMeasurer()
    val type = MusixTheme.text.label
    // the names are measured once at their largest and scaled as they are drawn. They grow with the
    // system's font size as far as the column lets them
    val grown = density.fontScale.coerceIn(1f, 1.2f)
    val looks = remember(live, type, density) {
        val px = Density(density.density, 1f)
        val style = type.copy(fontSize = Plot.FONT_MAX.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.01).em, lineHeight = 1.02.em)
        live?.rows.orEmpty().map { r ->
            val p = r.part
            val c = if (p.sure) HUE[p.kind] ?: PLAIN else PLAIN
            val words = p.label.split(' ')
            val half = (words.size + 1) / 2
            val two = if (words.size > 1) words.take(half).joinToString(" ") + "\n" + words.drop(half).joinToString(" ") else null
            Look(
                c, deep(c), if (p.sure) Color.White else Color(0xFFD3D8E6),
                InstrumentGlyphs.of(if (p.key == "perc") "toms" else p.key).map { PathParser().parsePathString(it.d).toPath() to it.fill },
                measurer.measure(p.label, style, softWrap = false, density = px),
                two?.let { measurer.measure(it, style, density = px) },
            )
        }
    }
    val sides = "Где звучит каждая партия" + field?.parts?.joinToString(prefix = ": ") { it.label }.orEmpty()

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0A10).copy(alpha = 0.3f)).background(Brush.verticalGradient(0f to Color(0xE609090D), 0.55f to Color(0xC409090D), 1f to Color(0xD609090D)))) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(0f to accent.copy(alpha = 0.24f), 0.62f to Color.Transparent, center = Offset(size.width / 2, size.height * 1.08f), radius = size.width * 0.9f))
        }
        Canvas(Modifier.fillMaxWidth().height(height - SCALES.dp).semantics { contentDescription = sides }) {
            val l = live ?: return@Canvas
            l.tick.longValue // redrawn on every step
            drawField(l, looks, top, bottom, grown)
        }
        Ear("слева", Modifier.align(Alignment.TopStart).padding(start = Plot.NAMES.dp, top = 14.dp))
        Ear("справа", Modifier.align(Alignment.TopEnd).padding(end = Plot.SIDE.dp, top = 14.dp))
        Scales(s, open, reduced, Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = 16.dp))
        TapMark(taps, playing, Modifier.align(Alignment.Center))
    }
}

/** What the scales take at the bottom of the stage, dp. */
private const val SCALES = 58f

private fun DrawScope.drawField(l: LiveField, looks: List<Look>, top: Float, bottom: Float, grown: Float) {
    val dp = density
    val step = l.step.x
    // 0 a full band … 1 a few parts with room to be large
    val big = (step - Plot.STEP_MIN) / (Plot.STEP_MAX - Plot.STEP_MIN)
    val h = size.height / dp
    val w = size.width / dp
    val x1 = w - Plot.SIDE
    val mid = (Plot.NAMES + x1) / 2
    val reach = (x1 - Plot.NAMES) / 2
    val font = min(step * 0.5f, between(Plot.FONT_MIN, Plot.FONT_MAX, big) * grown)
    val glyph = font * 1.34f
    val half = min(step * Plot.FILL, between(Plot.HALF_MIN, Plot.HALF_MAX, big))
    fun yOf(r: FieldRow) = top + (h - top - bottom) / 2 - r.row.x * step

    // the middle: a hairline as tall as the group it measures
    var ya = Float.MAX_VALUE
    var yb = -Float.MAX_VALUE
    for (r in l.rows) if (r.vis > 0.01f) { val y = yOf(r); ya = min(ya, y); yb = max(yb, y) }
    if (yb < ya) return
    ya -= step * 0.5f + 8; yb += step * 0.5f + 8
    val line = Color.White.copy(alpha = 0.1f)
    drawRect(
        Brush.verticalGradient(0f to Color.Transparent, 0.2f to line, 0.8f to line, 1f to Color.Transparent, startY = ya * dp, endY = yb * dp),
        Offset((mid - 0.5f) * dp, ya * dp), Size(dp, (yb - ya) * dp),
    )

    val m = floor(reach / Plot.GAP).toInt()
    l.rows.forEachIndexed { index, r ->
        val open = r.vis
        if (open <= 0.01f) return@forEachIndexed
        val look = looks[index]
        val y = yOf(r)
        val peak = Bells.ring(r.zones, ring)
        val lift = min(step * 0.47f / half, 0.8f + 0.5f * r.hot)
        // fine strokes, each as tall as the sound is loud at that very place: a wide sound is an even
        // light rank of them, a narrow one a gathered accent, silence a line of points
        for (i in -m..m) {
            val u = i / m.toFloat()
            val show = ((open * 1.15f - abs(u)) / 0.15f).coerceIn(0f, 1f)
            if (show == 0f) continue
            val q = (u + 1) / 2 * Bells.N
            val q0 = min(Bells.N - 1, q.toInt())
            val z = ring[q0] + (ring[q0 + 1] - ring[q0]) * (q - q0)
            val tall = max(Plot.PEN, 2 * half * z.pow(1.2f) * lift)
            // quiet is pale, loud is the full colour, and an accent goes white at its heart
            val at = z / peak
            val c = lerp(lerp(look.soft, look.full, min(1f, z * 1.5f)), Color.White, r.hot * at * at * 0.85f)
            val a = open * show * min(1f, 0.24f + 0.62f * min(1f, z * 1.6f) + 0.3f * r.hot * at)
            val x = (mid + i * Plot.GAP) * dp
            val d = (tall - Plot.PEN) / 2 * dp
            if (d < 0.25f) drawCircle(c, Plot.PEN / 2 * dp, Offset(x, y * dp), alpha = a)
            else drawLine(c, Offset(x, y * dp - d), Offset(x, y * dp + d), Plot.PEN * dp, StrokeCap.Round, alpha = a)
        }
        // the name comes in from the left and leaves the same way
        val nx = Plot.LEFT - (1 - open) * 12
        translate(nx * dp, (y - glyph / 2) * dp) { scale(glyph / 24 * dp, Offset.Zero) { drawGlyph(look.glyph, look.soft.copy(alpha = open), 1.6f) } }
        val tx = nx + glyph + 9
        val space = Plot.NAMES - tx - 10
        val k = font / Plot.FONT_MAX
        val wide = look.one.size.width / dp * k
        val fits = min(1f, space / wide)
        val text = if (fits >= 0.8f || look.two == null) look.one else look.two
        val kk = if (text === look.one) k * fits else k * min(0.9f, space / (text.size.width / dp * k))
        translate(tx * dp, y * dp - text.size.height * kk / 2) { scale(kk, Offset.Zero) { drawText(text, look.ink, alpha = open) } }
    }
}

/** One frame draws at a time, on one thread: the places between the ears are worked out here. */
private val ring = FloatArray(Bells.N + 1)

@Composable
private fun Ear(text: String, modifier: Modifier) =
    Text(text.uppercase(), modifier, style = MusixTheme.text.cap.copy(fontSize = 11.sp, color = Color.White.copy(alpha = 0.42f)))

/** The three scales in one low row: a name, a number, a bar. */
@Composable
private fun Scales(s: TrackSound, open: Boolean, reduced: Boolean, modifier: Modifier) {
    val grow = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(open) { if (open) grow.animateTo(1f, tween(900, 160, CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
    // the names stand whole at any width and any system font size: they step down together
    val tight = maxWidth < 330.dp
    val gap = if (tight) 10.dp else 14.dp
    val keys = listOf("tech", "space", "odd").filter { it != "space" || s.ratings.space != null }
    val figure = MusixTheme.text.number.copy(fontFamily = MusixFontFamilies.Mono, fontSize = if (tight) 12.sp else 14.sp, fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer(4)
    val figures = with(LocalDensity.current) { measurer.measure("00", figure, density = this).size.width.toDp() }
    val name = scaleNameSize((maxWidth - gap * (keys.size - 1)) / keys.size - figures - 5.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (key in keys) {
            // the stage is dark in both themes: its scales take the dark theme's hues
            val hue = when (key) { "tech" -> DarkMusixColors.soundTech; "space" -> DarkMusixColors.soundSpace; else -> DarkMusixColors.soundOdd }
            val value = shown(s, key)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(SCALE.getValue(key), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = name, color = Color.White.copy(alpha = 0.72f)))
                    Text("$value", Modifier.padding(start = 4.dp), style = figure.copy(color = hue))
                }
                Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                    val r = CornerRadius(2.dp.toPx())
                    drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = r)
                    drawRoundRect(hue, size = Size(size.width * value / 100f * grow.value, size.height), cornerRadius = r)
                }
            }
        }
    }
    }
}

/** The answer to a tap: a glass mark with what the song does now, there and gone. */
@Composable
private fun TapMark(taps: Int, playing: Boolean, modifier: Modifier) {
    val seen = remember { intArrayOf(taps) }
    val a = remember { Animatable(0f) }
    LaunchedEffect(taps) {
        if (taps == seen[0]) return@LaunchedEffect
        seen[0] = taps
        a.snapTo(0f)
        a.animateTo(0f, keyframes { durationMillis = 900; 1f at 200; 1f at 540 })
    }
    if (a.value > 0.01f) LiquidGlass(
        modifier.size(84.dp).graphicsLayer { alpha = a.value; val k = 0.8f + 0.2f * a.value; scaleX = k; scaleY = k },
        radius = 42.dp, tone = GlassTone.Label, onArt = true,
    ) { PlayPauseGlyph(if (playing) 1f else 0f, Modifier.align(Alignment.Center).size(32.dp), Color.White) }
}
