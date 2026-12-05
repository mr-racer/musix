package ru.musixai.app.core.designsystem.content

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixFontFamilies
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* ======================================================================================
 * «Проявка» — an answer that is still being written comes into focus, not onto the page
 * (owner, 2026-12-05: words appeared «резко и сразу»; at the frontier chats they arrive
 * smoothly and the lines «разблюрриваются»).
 *
 * - A clock uncovers the text at a reading pace that follows the model: never more than
 *   ~0.45 s behind it, never in the jumps the socket delivers (a frame every 150 ms).
 * - Each character takes [FOCUS_MS] to settle: it appears blurred and faint, then sharpens
 *   (API 31+; older phones only fade). A new line rises 5 dp as the paragraph grows into it.
 * - Everything per frame lives in the draw and layout phases: nothing recomposes while the
 *   words arrive; at rest — and for answers already in the history — not a single frame.
 * ====================================================================================== */

/** How long one character takes to come into focus. */
private const val FOCUS_MS = 420f
/** The `swift` easing token (`design/tokens`, `--mx-ease-swift`): a strong ease-out. */
private val Swift = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
/** The reveal trails the model by at most about this. */
private const val LAG_S = 0.45f
/** Once the answer is whole, what is left comes in about this long. */
private const val FINISH_S = 1.1f
private const val BASE_CPS = 42f
private const val MAX_CPS = 720f
/** A card takes the time of this many characters: it lands before the next paragraph starts. */
internal const val SLOT_COST = 26

/**
 * The reveal's own time and its cursor. [instant]: the text is shown whole (an answer from the
 * history, reduced motion). Read only in draw/layout lambdas and in [StreamText]'s frame loop.
 */
@Stable
internal class RevealClock(val instant: Boolean) {
    var target by mutableIntStateOf(0)
        private set
    var streaming by mutableStateOf(false)
    /** Characters uncovered: char i is out once `cursor > i`. */
    var cursor by mutableFloatStateOf(0f)
        private set
    /** The clock's own milliseconds; it stands still while nothing moves. */
    var now by mutableFloatStateOf(0f)
        private set
    private var times = FloatArray(512)
    private var vel = 0f
    private var finishRate = 0f

    fun retarget(t: Int) {
        if (t > target && !streaming) finishRate = 0f
        target = t
        if (cursor > t) cursor = t.toFloat()   // a withdrawn draft or a shorter final text
    }

    private val out: Int get() = ceil(cursor).toInt()

    /** 0 — not out yet, 1 — settled. */
    fun progress(i: Int): Float {
        if (instant) return 1f
        if (i < 0 || i >= out) return if (i < 0) 1f else 0f
        return ((now - times[i]) / FOCUS_MS).coerceIn(0f, 1f)
    }

    /** The first character still coming into focus; `out` when all of them have settled. */
    fun firstFresh(): Int {
        val n = out
        if (instant || n == 0) return n
        val edge = now - FOCUS_MS
        var lo = 0
        var hi = n
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (times[mid] > edge) hi = mid else lo = mid + 1 }
        return lo
    }

    fun active(): Boolean = !instant && (cursor < target || (out > 0 && now - times[out - 1] < FOCUS_MS))

    fun settled(): Boolean = instant || (!streaming && !active())

    /** The listener asked for the rest at once: it comes in together, in one focus pull. */
    fun finish() { if (!instant) advanceTo(target.toFloat(), 0f) }

    fun step(dtMs: Float) {
        now += dtMs
        val backlog = target - cursor
        val want = when {
            backlog <= 0f -> { finishRate = 0f; 0f }
            streaming -> { finishRate = 0f; max(BASE_CPS, backlog / LAG_S) }
            else -> {
                if (finishRate == 0f) finishRate = max(BASE_CPS * 1.5f, backlog / FINISH_S)
                finishRate
            }
        }.coerceAtMost(MAX_CPS)
        vel += (want - vel) * (1f - exp(-dtMs / 140f))
        if (backlog > 0f) advanceTo(min(target.toFloat(), cursor + max(vel, BASE_CPS * 0.5f) * dtMs / 1000f), dtMs)
    }

    private fun advanceTo(to: Float, dtMs: Float) {
        val from = cursor
        val a = ceil(from).toInt()
        val b = ceil(to).toInt()
        if (b > times.size) times = times.copyOf(max(b, times.size * 2))
        val span = (to - from).coerceAtLeast(1e-3f)
        for (i in a until b) times[i] = now - dtMs + dtMs * ((i - from) / span).coerceIn(0f, 1f)
        cursor = to
    }
}

/* ---------- the answer as rows: paragraphs, items, quotes, code, cards ---------- */

internal enum class RowKind { Para, Heading, Item, Quote, Code }

internal sealed interface StreamRow { val start: Int; val len: Int; val key: String }
internal class TextRow(val kind: RowKind, val text: AnnotatedString, val marker: String?, override val start: Int, override val key: String) : StreamRow {
    override val len: Int get() = text.length
}
internal class SlotRow(val n: Int, override val start: Int, override val key: String) : StreamRow {
    override val len: Int get() = SLOT_COST
}

internal class StreamDoc(val rows: List<StreamRow>) {
    val total: Int = rows.lastOrNull()?.let { it.start + it.len } ?: 0
}

private val TAIL_MARK = Regex("""\[\[\d{0,2}]?$|\[$""")
private val TAIL_PREFIX = Regex("""(^|\n)[ \t]*([-*+>#]+|\d{1,3}[.)]?)[ \t]*$""")
private val LONE_STAR = Regex("""(?<!\*)\*(?!\*)""")
private val BULLET_STAR = Regex("""(?m)^[ \t]*\*[ \t]""")

/**
 * What of a text still being written can be drawn without taking it back later: a half-typed
 * card mark (`[[2`), a lone list or quote sign at the very end, and an italic run whose closing
 * `*` has not come yet wait for the next words, so nothing that was shown jumps or vanishes.
 */
internal fun stableTail(text: String): String {
    var t = text.trimEnd()
    t = t.replace(TAIL_MARK, "").trimEnd()
    t = t.replace(TAIL_PREFIX, "").trimEnd()
    val paraStart = t.lastIndexOf("\n\n").let { if (it < 0) 0 else it + 2 }
    val tail = t.substring(paraStart).replace(BULLET_STAR) { " ".repeat(it.value.length) }
    val stars = LONE_STAR.findAll(tail).toList()
    if (stars.size % 2 == 1) t = t.substring(0, paraStart + stars.last().range.first).trimEnd()
    return t
}

/** [slots]: how many cards the answer has; a mark past them (or with none) is dropped. */
internal fun streamDoc(text: String, streaming: Boolean, slots: Int, link: TextLinkStyles, code: SpanStyle): StreamDoc {
    val src = if (streaming) stableTail(text) else text
    val out = ArrayList<StreamRow>()
    var at = 0
    fun add(kind: RowKind, s: String, marker: String? = null) {
        val a = inlineMarkdown(s, link, code, null, bold = true)
        if (a.isEmpty()) return
        out += TextRow(kind, a, marker, at, "${out.size}:$kind")
        at += a.length
    }
    for (b in parseBlocks(src, slots = true)) when (b) {
        is Block.Para -> add(RowKind.Para, b.text)
        is Block.Heading -> add(RowKind.Heading, b.text)
        is Block.Quote -> add(RowKind.Quote, b.text)
        is Block.Code -> if (b.text.isNotEmpty()) { out += TextRow(RowKind.Code, AnnotatedString(b.text), null, at, "${out.size}:code"); at += b.text.length }
        is Block.Items -> b.items.forEachIndexed { i, s -> add(RowKind.Item, s, if (b.ordered) "${b.start + i}." else "•") }
        is Block.Slot -> if (b.n in 1..slots && out.none { it is SlotRow && it.n == b.n }) { out += SlotRow(b.n, at, "${out.size}:slot${b.n}"); at += SLOT_COST }
    }
    return StreamDoc(out)
}

/** The card numbers (1-based) an answer places itself. */
fun placedSlots(text: String): Set<Int> = Regex("""\[\[(\d{1,2})]]""").findAll(text).map { it.groupValues[1].toInt() }.toSet()

/** The answer without its card marks (for the history sent back to the model). */
fun withoutSlots(text: String): String = text.replace(Regex("""[ \t]*\[\[\d{1,2}]][ \t]*"""), "").replace(Regex("""\n{3,}"""), "\n\n").trim()

/**
 * The assistant's answer in the player's chat: markdown (bold, italic, quotes, lists, code) and
 * its cards in their places, coming into focus as it is written.
 *
 * @param live the answer is arriving now (asked in this sheet): it develops; false — shown whole.
 * @param streaming more text is coming.
 * @param slots how many cards there are; [slot] draws card n (1-based) where the text puts `[[n]]`.
 * @param skip each change shows what is left at once (the stop button pressed while it develops).
 * @param onSettled whether everything there is has come into focus (false while it develops).
 */
@Composable
fun StreamText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    live: Boolean = false,
    streaming: Boolean = false,
    accent: Color = MusixTheme.colors.accentLight,
    slots: Int = 0,
    skip: Int = 0,
    onSettled: (Boolean) -> Unit = {},
    slot: @Composable (n: Int, fresh: Boolean) -> Unit = { _, _ -> },
) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val clock = remember { RevealClock(instant = !live || reduced) }
    val link = TextLinkStyles(SpanStyle(color = c.accentLight, textDecoration = TextDecoration.Underline))
    val code = SpanStyle(fontFamily = MusixFontFamilies.Mono, fontSize = style.fontSize * 0.9f, background = Color(0x1F8080A0))
    val doc = remember(text, streaming, slots, c) { streamDoc(text, streaming, slots, link, code) }
    SideEffect { clock.retarget(doc.total); clock.streaming = streaming }

    val settledNow by rememberUpdatedState(onSettled)
    LaunchedEffect(clock) {
        if (clock.instant) { settledNow(true); return@LaunchedEffect }
        snapshotFlow { clock.settled() }.collect { settledNow(it) }
    }
    DisposableEffect(Unit) { onDispose { settledNow(true) } }
    LaunchedEffect(skip) { if (skip > 0) clock.finish() }
    // the frame loop runs only while something is still coming into focus
    LaunchedEffect(clock) {
        if (clock.instant) return@LaunchedEffect
        while (true) {
            if (!clock.active()) snapshotFlow { clock.target > clock.cursor }.first { it }
            var last = withFrameMillis { it }
            while (clock.active()) withFrameMillis { t -> clock.step((t - last).coerceIn(0L, 48L).toFloat()); last = t }
        }
    }

    val docNow = rememberUpdatedState(doc)
    // rows join the column as the cursor reaches them: a recomposition per row, not per frame
    val shown by remember(clock) { derivedStateOf { if (clock.instant) Int.MAX_VALUE else docNow.value.rows.count { it.start < clock.cursor } } }
    val rows = doc.rows
    Column(modifier) {
        for (i in 0 until min(shown, rows.size)) {
            val r = rows[i]
            key(r.key) {
                val top = if (i == 0) 0.dp else gap(rows[i - 1], r)
                when (r) {
                    // the gap is part of the card's room, so it opens with it
                    is SlotRow -> ArriveInPlace(clock.instant) { Box(Modifier.padding(top = top)) { slot(r.n, !clock.instant) } }
                    is TextRow -> TextRowView(r, clock, style, accent, Modifier.gapIn(top, clock, r.start))
                }
            }
        }
    }
}

/** Settles with character [i]: a derived state, so a settled row stops listening to the clock. */
@Composable
private fun rememberProgress(clock: RevealClock, i: Int) = remember(clock, i) { derivedStateOf { clock.progress(i) } }

/** The gap above a row opens as its first line comes in (layout phase), so a new paragraph never jumps in. */
private fun Modifier.gapIn(top: androidx.compose.ui.unit.Dp, clock: RevealClock, start: Int): Modifier =
    if (clock.instant || top.value == 0f) padding(top = top) else composed {
        val p by rememberProgress(clock, start)
        layout { m, cons ->
            val pl = m.measure(cons)
            val g = (top.toPx() * Swift.transform(p)).roundToInt()
            layout(pl.width, pl.height + g) { pl.place(0, g) }
        }
    }

private fun gap(prev: StreamRow, next: StreamRow) = when {
    prev is SlotRow && next is SlotRow -> 8.dp
    prev is SlotRow -> 16.dp
    next is SlotRow -> 12.dp
    prev is TextRow && next is TextRow && prev.kind == RowKind.Item && next.kind == RowKind.Item -> 6.dp
    else -> 12.dp
}

@Composable
private fun TextRowView(r: TextRow, clock: RevealClock, style: TextStyle, accent: Color, modifier: Modifier) {
    val c = MusixTheme.colors
    when (r.kind) {
        RowKind.Para -> RevealText(r.text, r.start, clock, style, modifier)
        RowKind.Heading -> RevealText(r.text, r.start, clock, style.copy(fontWeight = FontWeight.SemiBold, fontSize = style.fontSize * 1.08f, letterSpacing = (-0.015).em), modifier)
        RowKind.Item -> Row(modifier) {
            val p by rememberProgress(clock, r.start)
            Text(r.marker.orEmpty(), Modifier.widthIn(min = 18.dp).padding(end = 6.dp).graphicsLayer { alpha = p }, style = style.copy(color = c.textMuted))
            RevealText(r.text, r.start, clock, style, Modifier)
        }
        // a quote of the song's words: italic, on a hairline of the song's accent that grows with it
        RowKind.Quote -> {
            val p by rememberProgress(clock, r.start)
            RevealText(r.text, r.start, clock, style.copy(fontStyle = FontStyle.Italic, color = style.color.copy(alpha = style.color.alpha * 0.86f)),
                modifier.drawBehind {
                    val w = 2.dp.toPx()
                    drawRoundRect(accent.copy(alpha = 0.75f * p), Offset(0f, 2.dp.toPx()), Size(w, (size.height - 4.dp.toPx()).coerceAtLeast(0f)), CornerRadius(w / 2))
                }.padding(start = 14.dp))
        }
        RowKind.Code -> Box(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x148080A0)).padding(horizontal = 12.dp, vertical = 9.dp)) {
            RevealText(r.text, r.start, clock, style.copy(fontFamily = MusixFontFamilies.Mono, fontSize = style.fontSize * 0.9f, lineHeight = 1.4.em), Modifier)
        }
    }
}

/* ---------- one block of text, developing ---------- */

private fun smooth(e0: Float, e1: Float, x: Float): Float { val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun sharpOf(p: Float, blur: Boolean) = if (blur) smooth(0.16f, 1f, p) else smooth(0f, 1f, p)
private fun blurOf(p: Float) = min(1f, p / 0.22f) * (1f - smooth(0.16f, 1f, p)) * 0.9f

@Composable
private fun RevealText(text: AnnotatedString, start: Int, clock: RevealClock, style: TextStyle, modifier: Modifier) {
    if (clock.instant) { Text(text, modifier, style = style); return }
    val d = LocalDensity.current
    val rise = with(d) { 5.dp.toPx() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val blur: GraphicsLayer? = if (Build.VERSION.SDK_INT >= 31) rememberGraphicsLayer() else null
    val blurPx = with(d) { 5.dp.toPx() }
    if (blur != null) SideEffect { if (blur.renderEffect == null) blur.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Decal) }
    // the block is as tall as its lines that are out; the newest one grows in (layout phase only)
    val height = remember(clock, start) { derivedStateOf { visibleHeight(layout, clock, start) } }
    // once all of it is out and sharp, the block stops listening to the clock: no redraws at rest
    val done = remember(clock, start, text.length) {
        derivedStateOf { clock.cursor >= start + text.length && clock.firstFresh() >= start + text.length }
    }
    Text(
        text,
        modifier
            .layout { m, cons ->
                val p = m.measure(cons)
                val h = if (done.value) -1f else height.value
                layout(p.width, if (h < 0f) p.height else min(p.height, ceil(h).toInt())) { p.place(0, 0) }
            }
            .drawWithContent { if (done.value) drawContent() else drawReveal(layout, clock, start, rise, blur) },
        style = style,
        onTextLayout = { layout = it },
    )
}

private fun visibleHeight(l: TextLayoutResult?, clock: RevealClock, start: Int): Float {
    l ?: return 0f
    val n = l.layoutInput.text.length
    val shown = (ceil(clock.cursor).toInt() - start).coerceIn(0, n)
    if (shown <= 0) return 0f
    val line = l.getLineForOffset(shown - 1)
    val p = clock.progress(start + l.getLineStart(line))
    val top = l.getLineTop(line)
    return top + (l.getLineBottom(line) - top) * Swift.transform(p)
}

private const val SAMPLES = 10

private fun ContentDrawScope.drawReveal(l: TextLayoutResult?, clock: RevealClock, start: Int, rise: Float, blur: GraphicsLayer?) {
    val lay = l ?: return
    if (clock.now < 0f) return  // the read makes the draw follow the clock
    val n = lay.layoutInput.text.length
    val shown = (ceil(clock.cursor).toInt() - start).coerceIn(0, n)
    if (shown <= 0) return
    val fresh = (clock.firstFresh() - start).coerceIn(0, shown)
    if (fresh >= shown && shown == n) { drawContent(); return }   // all of it is out and sharp
    val w = size.width
    if (w <= 0f) return
    val lastLine = lay.getLineForOffset(shown - 1)
    val firstLine = if (fresh >= shown) lastLine else lay.getLineForOffset(fresh)
    val settledTop = lay.getLineTop(firstLine)
    if (settledTop > 0f) clipRect(0f, 0f, w, settledTop) { this@drawReveal.drawContent() }

    // the lines still developing, recorded once for the blurred copy
    val bandTop = settledTop
    val bandBottom = lay.getLineBottom(lastLine)
    if (blur != null && bandBottom > bandTop) {
        blur.record(IntSize(w.roundToInt(), ceil(bandBottom - bandTop).toInt().coerceAtLeast(1))) {
            translate(0f, -bandTop) { this@drawReveal.drawContent() }
        }
    }
    val xs = FloatArray(SAMPLES + 6)
    val ps = FloatArray(SAMPLES + 6)
    for (line in firstLine..lastLine) {
        val ls = lay.getLineStart(line)
        val le = lay.getLineEnd(line)
        val top = lay.getLineTop(line)
        val bottom = lay.getLineBottom(line)
        val dy = (1f - Swift.transform(clock.progress(start + ls))) * rise
        // alpha along the line: settled chars 1, developing ones by their progress, the rest 0
        var k = 0
        val a = max(ls, fresh)
        val b = min(le, shown)
        xs[k] = 0f; ps[k] = if (a > ls) 1f else clock.progress(start + ls); k++
        if (a > ls) { xs[k] = lay.getHorizontalPosition(a, true).coerceIn(0f, w); ps[k] = 1f; k++ }
        if (b > a) {
            val steps = min(SAMPLES, b - a)
            for (s in 0 until steps) {
                val ci = a + ((b - a - 1) * s) / max(1, steps - 1)
                val x0 = lay.getHorizontalPosition(ci, true)
                val x1 = lay.getHorizontalPosition(min(ci + 1, n), true)
                xs[k] = ((x0 + x1) / 2f).coerceIn(xs[k - 1], w); ps[k] = clock.progress(start + ci); k++
            }
        }
        // past the last char out: nothing (a hard edge — the char itself fades in)
        if (b < le) {
            val xe = lay.getHorizontalPosition(b, true).coerceIn(xs[k - 1], w)
            xs[k] = xe; ps[k] = ps[k - 1]; k++
            xs[k] = min(w, xe + 0.5f); ps[k] = 0f; k++
        }
        xs[k] = w; ps[k] = ps[k - 1]; k++
        val band = Rect(0f, top + dy, w, bottom + dy)
        val sharp = Brush.horizontalGradient(*Array(k) { (xs[it] / w).coerceIn(0f, 1f) to Color.Black.copy(alpha = sharpOf(ps[it], blur != null)) }, startX = 0f, endX = w)
        drawContext.canvas.saveLayer(band, Paint())
        translate(0f, dy) { clipRect(0f, top, w, bottom) { this@drawReveal.drawContent() } }
        drawRect(sharp, band.topLeft, band.size, blendMode = BlendMode.DstIn)
        drawContext.canvas.restore()
        if (blur != null && (0 until k).any { blurOf(ps[it]) > 0.01f }) {
            val soft = Brush.horizontalGradient(*Array(k) { (xs[it] / w).coerceIn(0f, 1f) to Color.Black.copy(alpha = blurOf(ps[it])) }, startX = 0f, endX = w)
            drawContext.canvas.saveLayer(band, Paint())
            translate(0f, bandTop + dy) { clipRect(0f, top - bandTop, w, bottom - bandTop) { drawLayer(blur) } }
            drawRect(soft, band.topLeft, band.size, blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
        }
    }
}

/* ---------- a card arriving in its place ---------- */

/**
 * A card takes its room as the samples spoiler does (the height eases 380 ms `swift`, so what is
 * below slides, never jumps), and rises 10 dp from .97 into it on the house spring, fading in.
 */
@Composable
fun ArriveInPlace(instant: Boolean, modifier: Modifier = Modifier, delayMs: Long = 0L, content: @Composable () -> Unit) {
    val room = remember { Animatable(if (instant) 1f else 0f) }
    val lift = remember { Animatable(if (instant) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (instant) return@LaunchedEffect
        delay(delayMs)
        coroutineScope {
            launch { room.animateTo(1f, tween(380, easing = Swift)) }
            launch { delay(40); lift.animateTo(1f, MusixSprings.settle()) }
        }
    }
    Box(
        modifier
            .layout { m, cons ->
                val p = m.measure(cons)
                layout(p.width, (p.height * room.value).roundToInt()) { p.place(0, 0) }
            }
            .graphicsLayer {
                val k = lift.value
                alpha = (k * 1.6f).coerceIn(0f, 1f)
                translationY = (1f - k) * 10.dp.toPx()
                val s = 0.97f + 0.03f * k
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(0.5f, 0f)
            },
    ) { content() }
}
