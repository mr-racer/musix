package ru.musixai.app.feature.quiz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.drop
import ru.musixai.app.core.data.DayStatus
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.DayMeter
import ru.musixai.app.core.designsystem.content.MeterDay
import ru.musixai.app.core.designsystem.content.MeterSize
import ru.musixai.app.core.designsystem.content.TrackRow
import ru.musixai.app.core.designsystem.control.GlassPlayButton
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.motion.rememberEntry
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.motion.rise
import ru.musixai.app.core.designsystem.text

internal fun DayStatus.columns(): List<MeterDay> = week.map { (d, score) -> MeterDay(listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")[d.dayOfWeek.value - 1], score) }

/** When the [k]-th right answer leaves the row and when it stands in the column, ms from the start. */
internal object BarFlight {
    const val WAIT = 260
    const val STEP = 70
    const val WAY = 520
    fun landed(ms: Float, of: Int): Int = (0 until of).count { ms >= WAIT + it * STEP + WAY }
    fun whole(of: Int): Int = WAIT + of * STEP + WAY
    fun way(ms: Float, k: Int): Float = ((ms - WAIT - k * STEP) / WAY).coerceIn(0f, 1f)
}

private val Along = CubicBezierEasing(.3f, .1f, .2f, 1f)

/** The day as a whole: the right answers leave the row at the top one by one and light today's column. */
@Composable
internal fun GameResult(ui: GameUi, row: Rect, pad: Dp, top: Dp, bottom: Dp, onPlay: (String?) -> Unit, onBack: () -> Unit) {
    val game = ui.game ?: return
    val st = game.status
    val c = MusixTheme.colors
    val of = game.questions.size
    val haptics = LocalMusixHaptics.current
    val moves = ui.fresh && !rememberReducedMotion()
    val clock = remember { Animatable(if (moves) 0f else BarFlight.whole(of).toFloat() + TAIL) }
    val lit by remember(st.score) { derivedStateOf { BarFlight.landed(clock.value, st.score) } }
    val counted by remember(st.score) { derivedStateOf { clock.value >= BarFlight.whole(st.score) + TAIL * .8f } }
    LaunchedEffect(Unit) { if (moves) { val all = BarFlight.whole(st.score) + TAIL; clock.animateTo(all, tween(all.toInt(), easing = LinearEasing)) } }
    LaunchedEffect(Unit) {
        if (moves) snapshotFlow { lit }.drop(1).collect { haptics.perform(HapticPattern.Notch, fromUser = true) }
    }
    LaunchedEffect(counted) { if (counted && moves) haptics.perform(HapticCue.Confirm, fromUser = true) }
    val days = if (counted) st.streak else (st.streak - 1).coerceAtLeast(0)
    val entry = rememberEntry(Unit)
    fun Modifier.comes(i: Int) = if (moves) rise(delayMs = 420 + minOf(i, 12) * 34, distance = 14.dp, durationMs = 380, entry = entry) else this

    var today by remember { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val between = 12.dp
        val columns = st.week.size.coerceAtLeast(1)
        val meter = MeterSize(column = minOf(56.dp, (maxWidth - pad * 2 - between * (columns - 1)) / columns), bar = 8.dp, gap = 4.dp, between = between)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = pad, end = pad, top = top + 10.dp, bottom = bottom + 116.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Big(if (moves) lit else st.score, "из $of сегодня", Alignment.Start)
                Big(days, "${plural(days, "день", "дня", "дней")} подряд", Alignment.End)
            }
            DayMeter(st.columns(), if (moves) lit else st.score, reached = lit == st.score && clock.value >= BarFlight.whole(st.score), Modifier.padding(top = 24.dp, bottom = 20.dp), bars = of, size = meter, big = true, onToday = { today = it })
            Text("Один столбик на день, одно деление на верный ответ. Лучшая серия: ${st.best} ${plural(st.best, "день", "дня", "дней")}.", Modifier.comes(0),
                style = MusixTheme.text.reading.copy(fontSize = 14.5.sp, lineHeight = 1.42.em, color = c.textMuted))
            Spacer(Modifier.height(18.dp))
            game.answers.forEachIndexed { i, a ->
                val id = a.trackId
                Row(Modifier.comes(1 + i).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TrackRow(
                        title = a.title.orEmpty(), number = "", duration = "", onClick = { if (id != null) onPlay(id) }, modifier = Modifier.weight(1f).heightIn(min = 58.dp), sub = a.subtitle,
                        now = id != null && id == ui.playingTrackId, playing = ui.isPlaying, divider = i < game.answers.lastIndex,
                        art = { Cover(a.image, a.title.orEmpty(), a.subtitle.orEmpty(), size = 40.dp, radius = 7.dp, shadow = false) },
                    )
                    Sign(a.correct, Modifier.padding(start = 8.dp).clearAndSetSemantics { contentDescription = if (a.correct) "верно" else "мимо" }, size = 24.dp)
                }
            }
        }
        val bg = c.bg
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(0f to bg.copy(alpha = 0f), .34f to bg, 1f to bg)) }.padding(start = pad, end = pad, top = 28.dp, bottom = bottom + 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val on = ui.isPlaying && ui.playingTrackId in ui.songs
            if (ui.songs.isNotEmpty()) GlassPlayButton(on, { onPlay(null) }, source = null, size = 54.dp, label = if (on) "Пауза" else "Песни из игры", onArt = false)
            MainButton("Готово", shown = true, enabled = true, Modifier.weight(1f), onBack)
        }
        // the bars on their way: drawn over everything, by one clock
        if (moves) Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val ms = clock.value
            if (row.width <= 0f || today.width <= 0f || ms >= BarFlight.whole(st.score)) return@Canvas
            val gap = SEG_GAP.toPx()
            val h = SEG_HEIGHT.toPx()
            val w = (row.width - gap * (of - 1)) / of
            val bar = meter.bar.toPx()
            val step = bar + meter.gap.toPx()
            var k = 0
            game.answers.forEachIndexed { i, a ->
                val x = row.left - origin.x + i * (w + gap)
                val y = row.top - origin.y
                if (!a.correct) {
                    val left = 1f - (ms / 300f).coerceIn(0f, 1f)
                    if (left > 0f) drawRoundRect(c.text.copy(alpha = .34f * left), Offset(x, y + h * .29f), Size(w, h * .42f), CornerRadius(h / 2))
                    return@forEachIndexed
                }
                val n = k++
                val t = BarFlight.way(ms, n)
                if (t >= 1f) return@forEachIndexed
                val e = Along.transform(t)
                val tx = today.left - origin.x
                val ty = today.bottom - origin.y - bar - n * step
                // it falls a little later than it goes aside: a throw, not a ruler's line
                val down = e * e * (1f - e) + e * e
                drawRoundRect(c.accent, Offset(lerp(x, tx, e), lerp(y, ty, down.coerceIn(0f, 1f))), Size(lerp(w, today.width, e), lerp(h, bar, e)), CornerRadius(lerp(h, bar, e) / 2))
            }
        }
    }
}

/** After the last bar has landed: the line reaches today, then the day is counted. */
private const val TAIL = 480f

@Composable
private fun Big(n: Int, under: String, side: Alignment.Horizontal) {
    val c = MusixTheme.colors
    Column(horizontalAlignment = side) {
        Text("$n", style = MusixTheme.text.title.copy(fontSize = 76.sp, lineHeight = .9.em, letterSpacing = (-.07).em, fontFeatureSettings = "tnum", color = c.text))
        Text(under, Modifier.padding(top = 6.dp), style = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.textMuted))
    }
}
