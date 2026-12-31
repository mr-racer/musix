package ru.musixai.app.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.control.TextLink
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Maker
import ru.musixai.app.core.model.NearSong
import ru.musixai.app.core.model.PlayerContext
import ru.musixai.app.core.model.Image as CoverImage

/* ================= the lower part of «О песне»: who made it, what it is made of, who took it ================= */

private val PILE = 64.dp
private val GAP = 12.dp
private val SONG = 46.dp
private const val ALL = -1  // the open group shows the names that did not fit

/** One group: its names in words, and the songs behind each name (or behind all of them, for the samples). */
internal data class CreditGroup(val label: String, val names: List<String>, val hidden: List<String>, val pictures: List<CoverImage>, val songs: List<NearSong>, val makers: List<Maker>)

internal fun creditGroups(makers: List<Maker>, samples: List<NearSong>, sampledBy: List<NearSong>): List<CreditGroup> = buildList {
    if (makers.isNotEmpty()) {
        // with someone to open, those who have nothing else here are only counted
        val known = makers.filter { it.songs.isNotEmpty() }
        val named = known.ifEmpty { makers }
        val used = mutableSetOf<String>()
        val pictures = known.take(4).sortedByDescending { it.image != null }.mapNotNull { m ->
            m.image ?: (m.songs.firstOrNull { it.image != null && it.image?.id !in used } ?: m.songs.first()).image?.also { used += it.id }
        }
        add(CreditGroup(if (makers.size > 1) "Продюсеры" else "Продюсер", named.map { it.name }, (makers - named.toSet()).map { it.name }, pictures.take(3), emptyList(), known))
    }
    fun songs(label: String, xs: List<NearSong>) {
        if (xs.isNotEmpty()) add(CreditGroup(label, xs.map { it.title }, emptyList(), xs.mapNotNull { it.image }.distinctBy { it.id }.take(3), xs, emptyList()))
    }
    songs("Собрана из", samples)
    songs("Её взяли в свои песни", sampledBy)
}

/** How many names stand on [lines] lines of [room], leaving a place for «и ещё N» when some do not. At least one. */
internal fun namesThatFit(widths: List<Int>, more: Int, room: Int, gap: Int, lines: Int, hidden: Int = 0): Int {
    fun fits(n: Int): Boolean {
        var line = 1
        var x = 0
        for (w in widths.take(n) + if (n < widths.size || hidden > 0) listOf(more) else emptyList()) {
            val wide = w.coerceAtMost(room)
            if (x > 0 && x + gap + wide > room) { line++; x = wide } else x += (if (x > 0) gap else 0) + wide
        }
        return line <= lines
    }
    return (widths.size downTo 1).firstOrNull(::fits) ?: 1
}

/** The songs fill the room the other groups left; where that is too little for two, three are shown anyway. */
internal fun songsThatFit(room: Dp): Int = ((room + 4.dp) / SONG).toInt().let { if (it >= 2) it else 3 }

@Composable
internal fun Credits(ctx: PlayerContext, onArtist: (String) -> Unit, onPlay: (String) -> Unit, modifier: Modifier = Modifier) {
    val groups = remember(ctx) { creditGroups(ctx.makers, ctx.samples, ctx.sampledBy) }
    if (groups.isEmpty()) return
    var open by remember(ctx.track.id) { mutableStateOf<Int?>(null) }
    var who by remember(ctx.track.id) { mutableIntStateOf(0) }
    var page by remember(ctx.track.id) { mutableIntStateOf(0) }
    var step by remember(ctx.track.id) { mutableIntStateOf(1) }
    var fit by remember(ctx.track.id) { mutableIntStateOf(3) }
    var shown by remember(ctx.track.id) { mutableIntStateOf(groups[0].names.size) }  // names that fit in the first group

    fun songsOf(g: CreditGroup) = if (g.makers.isEmpty()) g.songs else g.makers.getOrNull(who)?.songs.orEmpty()
    fun pages(g: CreditGroup) = ((songsOf(g).size + fit - 1) / fit).coerceAtLeast(1)
    fun turn(g: CreditGroup, by: Int) { if (pages(g) > 1) { step = by; page = (page + by + pages(g)) % pages(g) } }
    fun show(i: Int, name: Int) { open = i; who = name; page = 0 }

    OpenInPlace(groups.size, open, modifier, head = { i, on ->
        val g = groups[i]
        val can = g.makers.isNotEmpty() || g.songs.isNotEmpty()
        val more = if (!on || who == ALL || songsOf(g).size <= fit) null
        else if (page == pages(g) - 1) "сначала" else "ещё ${songsOf(g).size - (page + 1) * fit}"
        Head(g, on, who, can, more,
            onToggle = { if (on) open = null else show(i, 0) },
            onName = { n ->
                val maker = g.makers.getOrNull(n)
                when {
                    maker == null -> if (on) open = null else show(i, 0)
                    on && who == n -> maker.artistId?.let(onArtist) ?: run { open = null }
                    else -> show(i, n)
                }
            },
            onRest = { if (g.makers.isEmpty()) { if (on) open = null else show(i, 0) } else if (on && who == ALL) open = null else show(i, ALL) },
            onMore = { turn(g, 1) }, onFit = { if (g.makers.isNotEmpty()) shown = it })
    }, body = { i, room ->
        val g = groups[i]
        if (who == ALL && g.makers.isNotEmpty()) {
            Text((g.names.drop(shown) + g.hidden).joinToString(", "), Modifier.padding(start = PILE + GAP, top = 4.dp, bottom = 10.dp),
                style = MusixTheme.text.reading.copy(fontSize = 14.5.sp, lineHeight = 1.55.em, color = MusixTheme.colors.textMuted))
        } else {
            val n = songsThatFit(room)
            if (n != fit) fit = n
            // a hair lower where that keeps the sheet exactly as tall as it was
            val line = if (room >= SONG * n - 4.dp) minOf(SONG, room / n) else SONG
            // the room of the richest name of the group: going from name to name moves nothing
            val rows = if (g.makers.isEmpty()) g.songs.size else g.makers.maxOf { it.songs.size }
            Songs(songsOf(g), who, page, n, line, step, onPlay, { turn(g, it) }, Modifier.height(line * rows.coerceAtMost(n)))
        }
    })
}

@Composable
private fun Head(g: CreditGroup, on: Boolean, who: Int, can: Boolean, more: String?, onToggle: () -> Unit, onName: (Int) -> Unit, onRest: () -> Unit, onMore: () -> Unit, onFit: (Int) -> Unit) {
    val c = MusixTheme.colors
    val turn by animateFloatAsState(if (on) 180f else 0f, springKcm(420f, 34f), label = "chevron")
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).then(if (can) Modifier.semantics { stateDescription = if (on) "Раскрыто" else "Свёрнуто" }.pressable(role = Press.Row, onClick = onToggle) else Modifier).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GAP),
        ) {
            if (can) Pile(g.pictures)
            Column(Modifier.weight(1f)) {
                Text(g.label, style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textMuted))
                // the samples' names are repeated by the open rows: one line of them is enough then
                Names(g, on, who, if (on && g.makers.isEmpty()) 1 else 2, onName, onRest, onFit)
            }
            if (can) Icon(MusixIcons.ChevronDown, null, Modifier.then(if (more != null) Modifier.align(Alignment.Bottom).padding(bottom = 4.dp) else Modifier).size(18.dp).graphicsLayer { rotationZ = turn }, tint = c.textSubtle)
        }
        if (more != null) TextLink(more, onMore, Modifier.align(Alignment.TopEnd).padding(top = 5.dp, bottom = 10.dp), style = MusixTheme.text.body.copy(fontSize = 14.sp), color = c.textMuted)
    }
}

/** A small link is touched from as far as 24 dp around, and the label above a name would press the name;
 *  here the reach is shorter, so that the label belongs to its row. */
private class ShortReach(base: ViewConfiguration) : ViewConfiguration by base { override val minimumTouchTargetSize = DpSize(48.dp, 34.dp) }

/** Two lines of names at most; the rest is a number that opens them. */
@Composable
private fun Names(g: CreditGroup, on: Boolean, who: Int, lines: Int, onName: (Int) -> Unit, onRest: () -> Unit, onFit: (Int) -> Unit) {
    val c = MusixTheme.colors
    val style = MusixTheme.text.body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.01).em, lineHeight = 22.sp)
    val measurer = rememberTextMeasurer()
    val touch = LocalViewConfiguration.current
    CompositionLocalProvider(LocalViewConfiguration provides remember(touch) { ShortReach(touch) }) { BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = constraints.maxWidth
        val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.roundToPx() }
        val arrow = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.roundToPx() }  // kept for the arrow of a chosen one
        val n = remember(g, wide, lines, style) {
            fun w(t: String) = measurer.measure(t, style, maxLines = 1, softWrap = false).size.width
            namesThatFit(g.names.mapIndexed { i, t -> w(t) + if (g.makers.getOrNull(i)?.artistId != null) arrow else 0 }, w("и ещё ${g.names.size + g.hidden.size}"), wide, gap, lines, g.hidden.size)
        }
        if (!on) onFit(n)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            g.names.take(n).forEachIndexed { i, name ->
                val maker = g.makers.getOrNull(i)
                val chosen = on && who == i
                if (maker == null) Text(name, Modifier.padding(vertical = 2.dp), style = style.copy(color = c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    TextLink(name, { onName(i) }, Modifier.weight(1f, fill = false).padding(vertical = 2.dp), style = style, color = if (on && !chosen) c.textSubtle else c.text)
                    if (maker.artistId != null) Box(Modifier.size(16.dp)) { if (chosen) Icon(MusixIcons.ChevronRight, "Страница артиста", Modifier.padding(start = 2.dp, top = 1.dp).size(14.dp), tint = c.text) }
                }
            }
            val left = g.names.size - n + g.hidden.size
            if (left > 0) Text("и ещё $left", Modifier.pressable(role = Press.Chip, onClick = onRest).padding(vertical = 2.dp), style = style.copy(color = if (on && who == ALL) c.text else c.textSubtle, fontWeight = FontWeight.Normal), maxLines = 1)
        }
    } }
}

/** Up to three pictures, one behind another; a dashed place when there are none. */
@Composable
private fun Pile(pictures: List<CoverImage>) = Box(Modifier.width(PILE).height(44.dp)) {
    if (pictures.isEmpty()) NoCover(44.dp, 9.dp)
    pictures.asReversed().forEachIndexed { j, im ->
        val at = pictures.size - 1 - j
        Box(Modifier.graphicsLayer { val s = 1f - at * .14f; translationX = at * 11.5f * density; scaleX = s; scaleY = s }) { SongArt(im, null, "", "", 44.dp, 9.dp) }
    }
}

@Composable
private fun NoCover(size: Dp, radius: Dp) {
    val line = MusixTheme.colors.text.copy(alpha = .28f)
    Box(Modifier.size(size).drawBehind {
        val w = 1.5.dp.toPx()
        drawRoundRect(line, androidx.compose.ui.geometry.Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w), CornerRadius(radius.toPx()),
            Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
    }, contentAlignment = Alignment.Center) { Icon(MusixIcons.MusicNote, null, Modifier.size(17.dp), tint = MusixTheme.colors.textSubtle) }
}

/** The songs of a name, a page at a time in the same places: «ещё N» or a swipe turns it. */
@Composable
private fun Songs(songs: List<NearSong>, who: Int, page: Int, n: Int, line: Dp, step: Int, onPlay: (String) -> Unit, onTurn: (Int) -> Unit, modifier: Modifier) {
    val turn by rememberUpdatedState(onTurn)
    AnimatedContent(Triple(songs, who, page), modifier.fillMaxWidth().pointerInput(Unit) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = { if (kotlin.math.abs(dx) > 40.dp.toPx()) turn(if (dx < 0) 1 else -1) }) { ch, by -> dx += by; ch.consume() }
    }, transitionSpec = {
        val side = if (initialState.second == targetState.second) step else 0
        (fadeIn(tween(240, 60)) + slideInHorizontally(tween(320, 40)) { side * 60 }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(tween(160)) { -side * 40 })
    }, label = "songs") { (xs, _, at) ->
        Column { xs.drop(at * n).take(n).forEach { SongLine(it, line, onPlay) } }
    }
}

@Composable
private fun SongLine(x: NearSong, tall: Dp, onPlay: (String) -> Unit) {
    val c = MusixTheme.colors
    val id = x.trackId
    Row(
        Modifier.fillMaxWidth().height(tall).then(if (id != null) Modifier.pressable(role = Press.Row) { onPlay(id) } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(PILE + GAP)) {
            if (id == null) NoCover(38.dp, 8.dp)
            else Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                SongArt(x.image, null, x.title, x.artist, 38.dp, 8.dp)
                Box(Modifier.size(38.dp).background(Color.Black.copy(alpha = .2f)))
                Icon(MusixIcons.Play, "Включить", Modifier.size(14.dp), tint = Color.White)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(x.title, style = MusixTheme.text.body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.01).em, color = if (id == null) c.textMuted else c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(x.artist, if (id == null) "нет в фонотеке" else "").filter { it.isNotBlank() }.joinToString(" · "),
                style = MusixTheme.text.caption.copy(fontSize = 13.sp, lineHeight = 17.sp, color = c.textMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
