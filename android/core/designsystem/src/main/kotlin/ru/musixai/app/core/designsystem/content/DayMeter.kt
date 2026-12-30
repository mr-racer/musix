package ru.musixai.app.core.designsystem.content

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text

/** One column of a [DayMeter]: [lit] of [DayMeter]'s bars, null for a day that was missed. */
data class MeterDay(val label: String, val lit: Int?)

/** The sizes of a [DayMeter]: a column's width, a bar's height, the gaps. */
data class MeterSize(val column: Dp = 14.dp, val bar: Dp = 4.dp, val gap: Dp = 2.dp, val between: Dp = 8.dp) {
    fun columnHeight(bars: Int): Dp = bar * bars + gap * (bars - 1)
}

/** The first day of the row that reaches the last column; the last column itself when it broke yesterday. */
fun runStart(days: List<MeterDay>): Int {
    var from = days.lastIndex
    while (from > 0 && days[from - 1].lit != null) from--
    return from
}

/**
 * «Столбики серии»: days in a row as the meter of an equaliser. A column is a day, a lit bar is a right
 * answer, so [bars] of them are a clean game; the line under the days joins the ones played in a row, and
 * where it breaks, the row broke. The last column is today: [today] bars of it in the accent (null = not
 * played yet), and [reached] draws the line up to it. [onToday] says where today's bars stand (root px).
 */
@Composable
fun DayMeter(
    days: List<MeterDay>,
    today: Int?,
    reached: Boolean,
    modifier: Modifier = Modifier,
    bars: Int = 10,
    size: MeterSize = MeterSize(),
    big: Boolean = false,
    onToday: (Rect) -> Unit = {},
) {
    val c = MusixTheme.colors
    // a day's words are wider than its column: they may stand out of it, but never reach the next one's
    val scale = LocalDensity.current.fontScale
    val fit = minOf(1f, 1.4f / scale)
    val over = (minOf(scale, 1.4f)).coerceAtLeast(1f)
    val from = runStart(days)
    val last = days.lastIndex
    val reduced = rememberReducedMotion()
    val span = (last - from + 1).toFloat()
    val line by animateFloatAsState(if (reached) 1f else (last - from) / span, if (reduced) tween(0) else tween(500, easing = Arrive), label = "run")
    val said = days.mapIndexed { i, d ->
        "${d.label}: " + when {
            i == last -> today?.let { "$it из $bars" } ?: "ещё не сыграно"
            d.lit == null -> "пропущен"
            else -> "${d.lit} из $bars"
        }
    }.joinToString(", ")
    Column(modifier.clearAndSetSemantics { contentDescription = said }) {
        Row(horizontalArrangement = Arrangement.spacedBy(size.between)) {
            days.forEachIndexed { i, d ->
                val now = i == last
                val lit = if (now) today ?: 0 else d.lit ?: 0
                val on = when { now -> c.accent; i >= from -> c.text.copy(alpha = .72f); else -> c.text.copy(alpha = .3f) }
                val off = c.text.copy(alpha = when { now -> .2f; d.lit == null -> .06f; else -> .1f })
                Column(Modifier.width(size.column), horizontalAlignment = Alignment.CenterHorizontally) {
                    val n = if (now) today?.takeIf { it > 0 } else d.lit
                    Box(Modifier.height((if (big) 22.dp else 15.dp) * over).wrapContentWidth(unbounded = true), contentAlignment = Alignment.TopCenter) {
                        Text(n?.toString().orEmpty(), maxLines = 1, softWrap = false,
                            style = MusixTheme.text.number.copy(fontSize = (if (big) 14.sp else 11.sp) * fit, color = if (now) c.text else c.textMuted))
                    }
                    Canvas(
                        Modifier.width(size.column).height(size.columnHeight(bars))
                            .then(if (now) Modifier.onGloballyPositioned { onToday(it.boundsInRoot()) } else Modifier),
                    ) {
                        val h = size.bar.toPx()
                        val step = h + size.gap.toPx()
                        for (j in 0 until bars) drawRoundRect(if (j < lit) on else off, Offset(0f, this.size.height - h - j * step), Size(this.size.width, h), CornerRadius(h / 2))
                    }
                    Spacer(Modifier.height(if (big) 10.dp else 7.dp))
                    Text(d.label, Modifier.wrapContentWidth(unbounded = true), maxLines = 1, softWrap = false,
                        style = MusixTheme.text.caption.copy(fontSize = (if (big) 13.5.sp else 11.5.sp) * fit, lineHeight = 14.sp * fit, color = if (now) c.text else c.textSubtle))
                }
            }
        }
        val whole = size.column * days.size + size.between * last
        Canvas(Modifier.height(if (big) 11.dp else 7.dp).width(whole)) {
            val step = (size.column + size.between).toPx()
            val h = (if (big) 4.dp else 3.dp).toPx()
            val x = from * step
            val w = span * step - size.between.toPx()
            val y = this.size.height - h
            drawRoundRect(c.text.copy(alpha = .12f), Offset(x, y), Size(w, h), CornerRadius(h / 2))
            if (line > 0f) drawRoundRect(c.accent, Offset(x, y), Size(w * line, h), CornerRadius(h / 2))
        }
    }
}
