package ru.musixai.app.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.ParkingLoop
import ru.musixai.app.core.designsystem.motion.rememberParkingLoop
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.LiquidGlass
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What the wave can be set to. It is the app's own (the owner, 2026-12-31): the ring opens whole, nothing is asked of the
 * server; a new setting comes with an update. The ids are the server's `stream_presets`, in the order they stand on the ring.
 */
internal val WAVE_WHAT = listOf("favorites" to "Любимое", "mix" to "Микс", "rediscover" to "Давно не слушал", "unfamiliar" to "Незнакомое")
internal val WAVE_MOODS = listOf(null to "Любое", "calm" to "Спокойное", "energetic" to "Бодрое", "live" to "Живой звук")
private const val MIX = 1

private fun whatAt(id: String) = WAVE_WHAT.indexOfFirst { it.first == id }.let { if (it < 0) MIX else it }
private fun moodAt(id: String?) = WAVE_MOODS.indexOfFirst { it.first == id }.coerceAtLeast(0)

private fun capsuleText(t: Tune) = listOfNotNull(
    WAVE_WHAT.firstOrNull { it.first == t.familiarity }?.second ?: "Другое",
    t.sound?.let { s -> WAVE_MOODS.firstOrNull { it.first == s }?.second ?: "Другое" },
).joinToString(" · ")

/** «Моя волна» as a glass capsule — what · mood · chevron; 40 high, 48 to touch. A tap opens the ring ([WaveRingLayer]). */
@Composable
internal fun WaveCapsule(tune: Tune, enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    Box(modifier.heightIn(min = 48.dp).pressable(enabled = enabled, onClick = onOpen)
        .semantics { role = Role.Button; contentDescription = "Моя волна: ${capsuleText(tune)}. Настроить" },
        contentAlignment = Alignment.Center) {
        LiquidGlass(Modifier.height(40.dp), radius = 20.dp) {
            Row(Modifier.height(40.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(capsuleText(tune), maxLines = 1, style = MusixTheme.type.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.text))
                Icon(MusixIcons.ChevronDown, null, Modifier.size(12.dp), tint = c.textMuted)
            }
        }
    }
}

/** The ring and the loop that moves it: the hero under it reads [progress] to make room. */
@Stable
internal class WaveRingState(val ring: WaveRing, val loop: ParkingLoop) {
    /** 0 the home as it is, 1 the ring is open; a little past 1 as it lands. Read it where it is drawn. */
    val progress: Float get() { loop.frame; return ring.grow.x }
    fun open(on: Boolean, atOnce: Boolean = false) { ring.open(on, atOnce); loop.wake() }
}

@Composable
internal fun rememberWaveRing(tune: Tune, onChoose: (String, String?) -> Unit, onClose: () -> Unit): WaveRingState {
    val reduced = rememberReducedMotion()
    val haptics = LocalMusixHaptics.current
    val ring = remember(reduced) { WaveRing(reduced, whatAt(tune.familiarity), moodAt(tune.sound)) }
    val loop = rememberParkingLoop { dt -> ring.step(dt) }
    val state = remember(ring, loop) { WaveRingState(ring, loop) }
    SideEffect {
        ring.onChoose = { w, m -> onChoose(WAVE_WHAT[w].first, WAVE_MOODS[m].first) }
        ring.onAway = onClose
        ring.onFeel = { f ->
            when (f) {
                RingFeel.Notch -> haptics.perform(HapticPattern.Notch, fromUser = true)
                RingFeel.Detent -> haptics.perform(HapticPattern.Detent, fromUser = true)
                RingFeel.Mood -> haptics.perform(HapticCue.ToggleOn, fromUser = true)
            }
        }
    }
    LaunchedEffect(ring, tune.familiarity, tune.sound) { ring.show(whatAt(tune.familiarity), moodAt(tune.sound)); loop.wake() }
    val first = remember(ring) { booleanArrayOf(true) }
    LaunchedEffect(ring, tune.open) {
        if (ring.open != tune.open) {
            state.open(tune.open, atOnce = first[0])
            if (!first[0]) haptics.perform(if (tune.open) HapticCue.Lift else HapticCue.Confirm, fromUser = true)
        }
        first[0] = false
    }
    return state
}

/** Where the ring opens: its centre in the scene and one unit of the mock in px. [spills]: the hero is too low for it (a small
 *  phone), so it takes the room of its neighbours and they step back almost whole. */
internal data class RingSpot(val center: Offset, val unit: Float, val spills: Boolean)

/** The ring takes the hero's own place, between the phrase and the vibes; [page] is what the header and the bars leave. */
internal fun ringSpot(hero: Rect, page: Rect, density: Float): RingSpot {
    val wide = (page.width / density - 24f) / 280f
    val fits = minOf(1.1f, hero.height / density / RING_NEED, wide)
    val u = if (fits >= RING_LEAST) fits else minOf(RING_LEAST, wide, page.height / density / RING_NEED)
    val s = u * density
    val half = RING_NEED * s / 2
    val mid = if (fits >= RING_LEAST) hero.center.y else hero.center.y.coerceIn(page.top + half, max(page.top + half, page.bottom - half))
    return RingSpot(Offset(page.center.x, mid - 35f * s), s, fits < RING_LEAST)
}

/** Below this the names on the band are no longer comfortable to read or the band to hold. */
private const val RING_LEAST = .76f

/** A name on the band: its letters measured one by one, each with its middle along the word. */
private class Engraved(val letters: List<Pair<TextLayoutResult, Float>>, val width: Float)

private fun engrave(m: TextMeasurer, text: String, style: TextStyle): Engraved {
    val whole = m.measure(text, style)
    return Engraved(
        text.mapIndexedNotNull { i, ch -> if (ch == ' ') null else m.measure(ch.toString(), style) to (whole.getHorizontalPosition(i, true) + (if (i == text.lastIndex) whole.size.width.toFloat() else whole.getHorizontalPosition(i + 1, true))) / 2f },
        whole.size.width.toFloat(),
    )
}

/**
 * The open ring over the home, which stays where it is. Everything it draws follows [WaveRing]: the band, the names that turn
 * with it, the window at the top, the wave on the line of the moods. A touch on the orb goes through to the orb; one beside
 * the ring closes it.
 */
@Composable
internal fun WaveRingLayer(state: WaveRingState, spot: RingSpot, tint: Color, error: String?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val ring = state.ring
    val loop = state.loop
    val alive by remember(state) { derivedStateOf { ring.open || state.progress > .002f } }
    BackHandler(enabled = ring.open, onBack = onClose)
    if (!alive) return
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val s = spot.unit
    val window by animateColorAsState(tint, tween(1600), label = "window")
    val failed by animateFloatAsState(if (error != null) 1f else 0f, tween(220), label = "failed")
    val base = MusixTheme.type.body
    // engraved: they belong to the band and keep its size, whatever the system's font size
    val names = remember(s, density, base) {
        val style = base.copy(fontSize = with(density) { (15f * s).toSp() }, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
        WAVE_WHAT.map { engrave(measurer, it.second, style) }
    }
    BoxWithConstraints(modifier.fillMaxSize().testTag("wave-ring")) {
        val width = constraints.maxWidth.toFloat()
        // the words follow the system's font size as far as the row lets them
        val (style, words) = remember(width, density, base, s) {
            val gapMin = with(density) { 14.dp.toPx() }
            val edge = with(density) { 20.dp.toPx() }
            var st = base.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            fun widths() = WAVE_MOODS.map { measurer.measure(it.second, st, maxLines = 1).size.width.toFloat() }
            var w = widths()
            val room = width - 2 * edge - 3 * gapMin
            if (w.sum() > room) { st = st.copy(fontSize = (14.5f * room / w.sum()).sp); w = widths() }
            val gap = min(with(density) { 30.dp.toPx() }, (width - 2 * edge - w.sum()) / 3)
            var x = (width - w.sum() - gap * 3) / 2
            st to w.map { one -> RingPlace.Word(x + one / 2, one).also { x += one + gap } }
        }
        remember(spot, words) { ring.place = RingPlace(spot.center.x, spot.center.y, s, words) }
        fun shown() = (state.progress * 1.25f).coerceIn(0f, 1f)

        Canvas(Modifier.fillMaxSize()) {
            val g = state.progress
            if (g <= .002f) return@Canvas
            band(ring, spot, g, shown(), names, window, c.text, dark)
            moodLine(ring, spot, g, shown() * (1f - failed), c.text)
        }
        // the whole layer takes the touches but for the orb's own round
        if (ring.open) Box(
            Modifier.fillMaxSize()
                .graphicsLayer { clip = true; shape = Around(spot.center, RING_ORB / 2 * s) }
                .pointerInput(ring) {
                    val slop = 6.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        ring.down(down.position.x, down.position.y); loop.wake()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null || (!ch.pressed && ch.isConsumed)) { ring.up(ev.changes.firstOrNull()?.uptimeMillis ?: 0L, cancelled = true); break }
                            if (!ch.pressed) { ch.consume(); ring.up(ch.uptimeMillis); break }
                            ring.move(ch.position.x, ch.position.y, ch.uptimeMillis, slop); ch.consume()
                            loop.wake()
                        }
                        loop.wake()
                    }
                },
        )
        // for TalkBack: the ring is one control with its four choices as actions
        val r = with(density) { (RING_OUT * s).toDp() }
        val choice by remember(ring) { derivedStateOf { loop.frame; ring.chosenWhat to ring.chosenMood } }
        if (ring.open) Box(Modifier.offset { IntOffset((spot.center.x - RING_OUT * s).roundToInt(), (spot.center.y - RING_OUT * s).roundToInt()) }.size(r * 2).testTag("wave-band").semantics {
            contentDescription = "Что играть"
            stateDescription = WAVE_WHAT[choice.first].second
            customActions = WAVE_WHAT.mapIndexed { i, w -> CustomAccessibilityAction(w.second) { ring.pickWhat(i); loop.wake(); true } }
        })
        val high = with(density) { 20.dp.toPx() }
        WAVE_MOODS.forEachIndexed { i, m ->
            Box(
                Modifier.offset { IntOffset((words[i].x - words[i].width / 2).roundToInt(), (spot.center.y + MOOD_WORDS * s - high).roundToInt()) }.height(40.dp)
                    .graphicsLayer {
                        translationY = (1f - state.progress) * -22f * s
                        alpha = shown() * (.56f + .44f * (1f - abs(ring.mood.x - i)).coerceIn(0f, 1f))
                    }
                    .semantics { if (ring.open) { role = Role.RadioButton; selected = choice.second == i; onClick { ring.pickMood(i); loop.wake(); true } } },
                contentAlignment = Alignment.Center,
            ) { Text(m.second, maxLines = 1, softWrap = false, style = style.copy(color = c.text)) }
        }
        if (failed > 0f) Text(
            error ?: "", Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (spot.center.y + MOOD_LINE * s - high / 2).roundToInt()) }.widthIn(max = 320.dp).graphicsLayer { alpha = shown() * failed },
            maxLines = 1, textAlign = TextAlign.Center, style = base.copy(fontSize = 13.sp, color = c.red),
        )
    }
}

/** Everything but a circle: the clip also decides what the layer catches. */
private class Around(private val center: Offset, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Generic(Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(Offset.Zero, size))
        addOval(Rect(center, radius))
    })
    override fun equals(other: Any?) = other is Around && other.center == center && other.radius == radius
    override fun hashCode() = 31 * center.hashCode() + radius.hashCode()
}

private const val QUARTER_TURN = (PI / 2).toFloat()

/** The calm band of the first mock: a sheer strip, two hairlines, notches, the names among them, the window at the top. */
private fun DrawScope.band(ring: WaveRing, spot: RingSpot, g: Float, al: Float, names: List<Engraved>, window: Color, ink: Color, dark: Boolean) {
    val s = spot.unit
    val o = spot.center
    val k = mix(.5f, 1f, g)
    val held = ring.press.x
    val r0 = RING_IN * s * k
    val r1 = (RING_OUT + 1.6f * held) * s * k
    val m = (r0 + r1) / 2
    val w = r1 - r0
    // it unscrews from the orb as it opens
    val turn = -ring.what.x * QUARTER_TURN - QUARTER_TURN - (1f - g) * 1.1f
    val hair = 1.dp.toPx()
    drawCircle(ink.copy(alpha = (.07f + .025f * held) * al), m, o, style = Stroke(w))
    drawCircle(ink.copy(alpha = ((.17f + .1f * held) * al).coerceIn(0f, 1f)), r1, o, style = Stroke(hair))
    drawCircle(ink.copy(alpha = .13f * al), r0, o, style = Stroke(hair))

    val half = FloatArray(4) { (names[it].width / 2 + 8f * s) / m }
    val q = wrap(ring.what.x, 4)
    val i = floor(q).toInt() % 4
    val win = mix(half[i], half[(i + 1) % 4], q - floor(q))
    for (j in 0 until 72) {
        val at = j / 18f
        val n = at.roundToInt() % 4
        if (abs((at - at.roundToInt()) * QUARTER_TURN) < half[n] + .035f) continue
        val a = turn + at * QUARTER_TURN
        val up = abs(atan2(sin(a + QUARTER_TURN), cos(a + QUARTER_TURN)))
        if (up < win + .1f) continue
        val l = 4.5f * s
        val dir = Offset(cos(a), sin(a))
        drawLine(ink.copy(alpha = (.13f + .24f * (1f - up / 1.5f).coerceIn(0f, 1f)) * al), o + dir * (m - l), o + dir * (m + l), 1.6f * s, StrokeCap.Round)
    }
    // the window is as wide as the word that stands in it; its round ends are a part of that width
    val thick = w - 8f * s
    val e = max(.02f, win - (thick / 2 - 4f * s) / m)
    val deg = 180f / PI.toFloat()
    drawArc(window.copy(alpha = al), -90f - e * deg, 2 * e * deg, false, o - Offset(m, m), Size(2 * m, 2 * m), style = Stroke(thick, cap = StrokeCap.Round))

    for (j in 0 until 4) {
        val near = (1f - abs(away(ring.what.x, j)) * 2.2f).coerceIn(0f, 1f)
        val color = if (dark || near > .5f) Color.White.copy(alpha = (.5f + .5f * near) * al) else ink.copy(alpha = .68f * al)
        for ((letter, mid) in names[j].letters) {
            val a = turn + j * QUARTER_TURN + (mid - names[j].width / 2) / m
            withTransform({
                translate(o.x + cos(a) * m, o.y + sin(a) * m)
                rotate((a + QUARTER_TURN) * deg, Offset.Zero)
            }) { drawText(letter, color, topLeft = Offset(-letter.size.width / 2f, -letter.firstBaseline + 15f * s * .35f)) }
        }
    }
}

/** Each mood's own ripple, units of the mock around the word: none, long, quick, uneven. */
private fun ripple(mood: Int, x: Float): Float = when (mood) {
    0 -> 0f
    1 -> cos(x * .105f) * 9f
    2 -> cos(x * .36f) * 10f
    else -> cos(x * .47f) * (5.2f + 6.4f * cos(x * .17f + .7f))
}

/** The four moods as one thin line: it is lit and ripples over the chosen word and nowhere else. */
private fun DrawScope.moodLine(ring: WaveRing, spot: RingSpot, g: Float, al: Float, ink: Color) {
    val place = ring.place ?: return
    if (al <= .01f) return
    val s = spot.unit
    val p = ring.mood.x
    val c = place.xOf(p)
    val q = p.coerceIn(0f, 3f)
    val i = min(2, q.toInt())
    val t = q - i
    val y = spot.center.y + MOOD_LINE * s - (1f - g) * 22f * s
    val moved = (abs(ring.mood.v) / 9f).coerceIn(0f, 1f)
    val x0 = 12.dp.toPx()
    val x1 = size.width - x0
    val reach = 26f * s + place.widthOf(p) / 2 * .55f
    val fade = 34.dp.toPx()
    val stops = Array(33) { k ->
        val x = mix(x0, x1, k / 32f)
        val near = ((x - c) / (reach * 1.25f)).let { exp(-it * it) }
        k / 32f to ink.copy(alpha = (mix(.16f, .95f, near) * (min(x - x0, x1 - x) / fade).coerceIn(0f, 1f) * al).coerceIn(0f, 1f))
    }
    val path = Path()
    val step = 1.dp.toPx()
    var x = x0
    while (x <= x1) {
        val d = (x - c) / s
        val over = ((x - c) / reach).let { exp(-it * it * 1.5f) }
        val h = if (over < .004f) 0f else mix(ripple(i, d), ripple(i + 1, d), t) * (1f + moved * .5f) * over * s * g.coerceIn(0f, 1f)
        if (x == x0) path.moveTo(x, y - h) else path.lineTo(x, y - h)
        x += step
    }
    drawPath(path, Brush.horizontalGradient(*stops, startX = x0, endX = x1), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
