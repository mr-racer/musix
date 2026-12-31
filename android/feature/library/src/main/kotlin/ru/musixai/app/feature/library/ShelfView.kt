package ru.musixai.app.feature.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.CoverStack
import ru.musixai.app.core.designsystem.content.Skel
import ru.musixai.app.core.designsystem.content.StackGather
import ru.musixai.app.core.designsystem.content.StackHead
import ru.musixai.app.core.designsystem.content.StackItem
import ru.musixai.app.core.designsystem.content.StreamText
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.coverAccent
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.Swap
import ru.musixai.app.core.designsystem.motion.flightSpot
import ru.musixai.app.core.designsystem.motion.rememberEntry
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Shelf

/** A cover of the shelf as the album's source: its own key, the same album on the wall below keeps its spot. */
internal data class ShelfCover(val id: String)

/** What the listener has done with the shelf: outlives its place in the list while the wall is scrolled. */
@Stable
class ShelfLook {
    /** The chosen cover of each shelf seen this visit. */
    val chosen = mutableStateMapOf<Int, Int>()
    /** Albums whose words have been written out once: the second look shows them at once. */
    val read = mutableStateMapOf<String, Boolean>()
    /** The words an album was looked at with: texts that come later never swap them under the eyes. */
    val words = HashMap<String, String>()

    internal fun index(s: Shelf): Int = (chosen[s.id] ?: s.sky?.index ?: 0).coerceIn(0, s.albums.lastIndex)
}

/**
 * «Полка» (the library, 2026-12-26): five albums for what is playing now, over the wall. No panel: the
 * chosen cover lights the space around it. The stack chooses, the words say why it is here and one thing
 * worth pressing play for; a tap on the chosen cover or on the words opens the album. Looked through, it
 * waits as one row until the next one: the same covers, gathered.
 *
 * Another shelf is asked for ([turning]): the covers and the words go out of focus on the press, a light
 * passes over them while it is made, and the new covers develop in the same places.
 */
@Composable
internal fun ShelfView(
    shelf: Shelf,
    look: ShelfLook,
    folded: Boolean,
    turning: Boolean,
    pad: Dp,
    onLooked: (Int) -> Unit,
    onOpen: (id: String, from: Any) -> Unit,
    onNext: () -> Unit,
    onUnfold: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val i = look.index(shelf)
    val album = shelf.albums[i]
    val accent by animateColorAsState(remember(album.id, dark) { coverAccent(album.image?.palette, dark, c.accentLight) }, tween(700), label = "shelf_light")
    val at by animateFloatAsState(0.22f + i * 0.14f, tween(700), label = "shelf_light_x")
    val lit by animateFloatAsState(if (folded) 0f else if (dark) 0.34f else 0.17f, tween(500), label = "shelf_lit")
    LaunchedEffect(shelf.id, i, folded) { if (!folded) onLooked(i) }

    // one number folds the shelf and opens it: the covers of the row are the covers of the stack
    val reduced = rememberReducedMotion()
    val here = rememberEntry(Unit)
    val k = remember { Animatable(if (folded) 0f else 1f) }
    LaunchedEffect(folded, reduced) {
        val to = if (folded) 0f else 1f
        // a shelf found folded as the page comes up is simply folded: it does not shut under the eyes
        if (reduced || here.fresh(400)) k.snapTo(to) else k.animateTo(to, spring(dampingRatio = 1f, stiffness = 230f, visibilityThreshold = 0.0004f))
    }
    val open by remember(folded) { derivedStateOf { !folded || k.value > 0.002f } }
    val closed by remember(folded) { derivedStateOf { folded || k.value < 0.998f } }
    val entry = rememberEntry(Unit)
    val gather = remember { StackGather(FoldCover, FoldStep, start = 2.dp) { k.value } }
    fun pick(n: Int) = shelf.albums[n].let { onOpen(it.id, ShelfCover(it.id)) }
    val shown = if (turning) null else shelf.id

    Layout(
        contents = listOf(
            { if (open) ShelfHead(shelf, shown, turning, pad, onNext, Modifier.graphicsLayer { alpha = late(k.value) }) },
            {
                CoverStack(
                    items = shelf.albums.map { StackItem(it.image?.url(512), listOfNotNull(it.title, it.artist).joinToString(", "), it.year?.toString(), it.image) },
                    selected = i,
                    onSelect = { look.chosen[shelf.id] = it },
                    onPick = { n, _ -> pick(n) },
                    modifier = Modifier.padding(horizontal = pad),
                    size = ShelfCoverSize,
                    entry = entry.takeIf { !folded },
                    waiting = turning,
                    enabled = !folded && !turning,
                    gather = gather,
                    spot = { n -> Modifier.flightSpot(ShelfCover(shelf.albums[n].id), radius = 8.dp) },
                )
            },
            {
                if (open) KeptHeight(shown, Modifier.graphicsLayer { alpha = late(k.value) }.padding(horizontal = pad), { WordsWaiting() }) { id ->
                    val s = remember(id) { shelf }.let { if (shelf.id == id) shelf else it }
                    ShelfWords(s, look.index(s), look, accent, Modifier) { pick(i) }
                }
            },
            { if (closed) FoldedShelf(shelf, pad, onUnfold, Modifier.graphicsLayer { alpha = (1f - k.value * 2.6f).coerceIn(0f, 1f) }) },
        ),
        modifier = modifier.fillMaxWidth().drawBehind { glow(accent.copy(alpha = lit), at, 143.dp.toPx(), 0.9f, 272.dp.toPx()) },
    ) { (head, stack, words, row), constraints ->
        val c = constraints.copy(minHeight = 0)
        val h = head.map { it.measure(c) }
        val st = stack.map { it.measure(c) }
        val w = words.map { it.measure(c) }
        val r = row.map { it.measure(c) }
        val stackY = (h.maxOfOrNull { it.height } ?: 0) + 2.dp.roundToPx()
        val wordsY = stackY + st.maxOf { it.height } + 10.dp.roundToPx()
        val tall = wordsY + (w.maxOfOrNull { it.height } ?: 0) + 16.dp.roundToPx()
        val low = FoldHeight.roundToPx()
        val t = k.value.coerceIn(0f, 1f)
        val height = (low + (tall - low) * t).roundToInt()
        // folded, the covers stand with their feet where the row's covers do
        val foldY = 2.dp.toPx() + (FoldRow + FoldCover).toPx() / 2 - (StackHead + ShelfCoverSize).toPx()
        layout(constraints.maxWidth, height) {
            h.forEach { it.place(0, 0) }
            w.forEach { it.place(0, wordsY) }
            r.forEach { it.place(0, 0) }
            // by the layer, not by whole pixels: the last slow steps of the spring do not tick
            st.forEach { it.placeWithLayer(0, 0, zIndex = 1f) { translationY = foldY + (stackY - foldY) * k.value } }
        }
    }
}

/** The covers of the shelf, and of its folded row. */
private val ShelfCoverSize = 124.dp
private val FoldCover = 44.dp
private val FoldStep = 20.dp
private val FoldRow = 60.dp
private val FoldHeight = 78.dp

/** The words come once the covers are most of the way, and are gone before they set out back. */
private fun late(k: Float) = ((k - 0.45f) / 0.5f).coerceIn(0f, 1f)

/** What the shelf's pictures are asked for in: the covers are fetched ahead in this size ([ShelfWarmup]). */
internal fun Shelf.coverUrls(density: Float): List<String> = albums.mapNotNull { it.image?.url((ShelfCoverSize.value * density).roundToInt()) }.distinct()

/**
 * Words in one place that go out while others are being made: [waiting] stands in the very room they
 * took, so what lies under them does not move until the new ones are there. [target] null — waiting.
 */
@Composable
private fun <T : Any> KeptHeight(target: T?, modifier: Modifier, waiting: @Composable () -> Unit, content: @Composable (T) -> Unit) {
    var room by remember { mutableIntStateOf(0) }
    Swap(target, modifier.fillMaxWidth()) { x ->
        if (x == null) Box(Modifier.height(with(LocalDensity.current) { room.toDp() })) { waiting() }
        else Box(Modifier.onSizeChanged { room = it.height }) { content(x) }
    }
}

@Composable
private fun ShelfHead(shelf: Shelf, shown: Int?, turning: Boolean, pad: Dp, onNext: () -> Unit, modifier: Modifier) {
    val c = MusixTheme.colors
    Row(modifier.fillMaxWidth().padding(start = pad, end = pad - 6.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        KeptHeight(shown, Modifier.weight(1f), {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Skel(Modifier.size(176.dp, 16.dp), 6.dp)
                Skel(Modifier.size(118.dp, 11.dp), 5.dp)
            }
        }) { id ->
            val s = remember(id) { shelf }.let { if (shelf.id == id) shelf else it }
            Column {
                Text(s.title(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.lead.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.022).em, lineHeight = 1.15.em, color = c.text))
                s.after()?.let {
                    Text(it, Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textMuted))
                }
            }
        }
        TurnButton(turning, onNext)
    }
}

/** The lines of the words to come. */
@Composable
private fun WordsWaiting() = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Skel(Modifier.size(132.dp, 11.dp), 5.dp)
    Skel(Modifier.size(214.dp, 15.dp), 6.dp)
    Skel(Modifier.fillMaxWidth(0.86f).height(12.dp), 5.dp)
}

/** Why it is here, what it is, and one thing about it. */
@Composable
private fun ShelfWords(shelf: Shelf, i: Int, look: ShelfLook, accent: Color, modifier: Modifier, onOpen: () -> Unit) {
    val c = MusixTheme.colors
    val phrase = MusixTheme.text.reading.copy(fontSize = 14.5.sp, lineHeight = 1.35.em, color = c.textMuted)
    val now = remember(shelf.id) { System.currentTimeMillis() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // the words take the room of the longest of the five: the wall under them does not jump from cover to cover
        val measurer = rememberTextMeasurer()
        val lines = remember(shelf, constraints.maxWidth, phrase) {
            shelf.albums.indices.maxOf { measurer.measure(shelf.line(it), phrase, constraints = Constraints(maxWidth = constraints.maxWidth)).lineCount }.coerceIn(2, 4)
        }
        val high = with(LocalDensity.current) { (phrase.fontSize.toPx() * 1.35f * lines).toDp() }
        Swap(i) { k ->
            val a = shelf.albums[k]
            val text = remember(a.id, shelf.writing) { look.words.getOrPut(a.id) { shelf.line(k) } }
            Column(
                Modifier.fillMaxWidth().pressable(role = Press.Row, onClick = onOpen)
                    .semantics(mergeDescendants = true) { contentDescription = "${shelf.reason(k, now)}. ${a.title}, ${a.artist.orEmpty()}. $text" },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(6.dp).drawBehind { drawCircle(accent) })
                    Text(shelf.reason(k, now), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.label.copy(fontSize = 12.5.sp, color = c.textMuted))
                }
                Text(
                    buildAnnotatedString {
                        append(a.title)
                        val by = listOfNotNull(a.artist, a.year?.toString()).joinToString(", ")
                        if (by.isNotEmpty()) withStyle(SpanStyle(color = c.textMuted, fontWeight = FontWeight.Medium)) { append("  $by") }
                    },
                    Modifier.padding(top = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.018).em, lineHeight = 1.22.em, color = c.text),
                )
                Box(Modifier.padding(top = 7.dp).heightIn(min = high)) {
                    StreamText(text, phrase, live = remember(a.id) { look.read.put(a.id, true) == null })
                }
            }
        }
    }
}

/** «Другая полка»: the arrows turn half a round for each press, and go on while the shelf is being made. */
@Composable
private fun TurnButton(turning: Boolean, onClick: () -> Unit) {
    val haptics = LocalMusixHaptics.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val a = remember { Animatable(0f) }
    suspend fun half() { a.animateTo(a.targetValue + 180f, spring(dampingRatio = 0.72f, stiffness = 210f)) }
    LaunchedEffect(turning) { if (!reduced) while (turning) half() }
    RoundButton(
        MusixIcons.Refresh, if (turning) "Собираю другую полку" else "Другая полка",
        onClick = {
            if (!turning) {
                haptics.perform(HapticPattern.Group, fromUser = true)
                if (!reduced) scope.launch { half() }
                onClick()
            }
        },
        modifier = Modifier.graphicsLayer { rotationZ = a.value },
    )
}

@Composable
private fun FoldedShelf(shelf: Shelf, pad: Dp, onUnfold: () -> Unit, modifier: Modifier) {
    val c = MusixTheme.colors
    Row(
        modifier.fillMaxWidth().padding(horizontal = pad).padding(top = 2.dp, bottom = 16.dp).height(FoldRow).pressable(role = Press.Row, onClick = onUnfold)
            .semantics(mergeDescendants = true) { contentDescription = "Развернуть полку «${shelf.title()}»" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // the covers are the stack's own, gathered here (ShelfView)
        Spacer(Modifier.width(FoldCover + 4.dp + FoldStep * (shelf.albums.size - 1)))
        Column(Modifier.weight(1f)) {
            Text(shelf.title(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.012).em, lineHeight = 1.25.em, color = c.text))
            Text(shelf.comes(remember(shelf.id) { System.currentTimeMillis() }), Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textSubtle))
        }
        Icon(MusixIcons.ChevronDown, null, Modifier.size(18.dp), tint = c.textSubtle)
    }
}

/** A field of light: an ellipse [wide] of the width, [high] px tall, its middle [y] px down, gone to nothing at its edge. */
internal fun DrawScope.glow(color: Color, x: Float, y: Float, wide: Float, high: Float) {
    if (color.alpha < 0.004f) return
    val r = size.width * wide
    val centre = Offset(size.width * x, y)
    scale(1f, high / r, centre) {
        drawCircle(Brush.radialGradient(0f to color, 0.36f to color.copy(alpha = color.alpha * 0.55f), 0.72f to Color.Transparent, center = centre, radius = r), r, centre)
    }
}
