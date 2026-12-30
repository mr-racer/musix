package ru.musixai.app.feature.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.data.DayStatus
import ru.musixai.app.core.data.FrontFact
import ru.musixai.app.core.data.FrontHello
import ru.musixai.app.core.data.FrontIcon
import ru.musixai.app.core.data.FrontRequest
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.DayMeter
import ru.musixai.app.core.designsystem.content.MeterDay
import ru.musixai.app.core.designsystem.content.ProgressiveImage
import ru.musixai.app.core.designsystem.content.Skel
import ru.musixai.app.core.designsystem.gesture.CardDeck
import ru.musixai.app.core.designsystem.gesture.DeckPips
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.gesture.rememberCardDeckState
import ru.musixai.app.core.designsystem.hexColor
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.DotArc
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.MattePlate
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Image
import java.time.LocalDate

/** The name on a tile and the title it becomes are the same words in two sizes. */
internal const val TILE_SP = 15.5f

@Composable
internal fun tileName(): TextStyle = MusixTheme.text.body.copy(fontSize = TILE_SP.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.18.em, letterSpacing = (-.014).em, lineBreak = LineBreak.Heading, color = MusixTheme.colors.text)

// ── the greeting ────────────────────────────────────────────────────────────

/** «Среда, вечер» and one line; its link is a request like any tile. */
@Composable
internal fun Greeting(title: String, hello: FrontHello?, onAsk: (FrontRequest) -> Unit, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    Column(modifier.fillMaxWidth().heightIn(min = 86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Modifier.semantics { heading() }, textAlign = TextAlign.Center, style = MusixTheme.text.title.copy(fontSize = 28.sp, letterSpacing = (-.034).em, color = c.text))
        if (hello != null && (hello.text.isNotBlank() || hello.link != null)) {
            val line = remember(hello, c.text) {
                buildAnnotatedString {
                    append(hello.text)
                    val r = hello.request
                    val link = hello.link
                    if (link != null && r != null) withLink(LinkAnnotation.Clickable("ask", TextLinkStyles(SpanStyle(color = c.text, textDecoration = TextDecoration.Underline))) { onAsk(r) }) { append(link) }
                    append(hello.tail)
                }
            }
            Text(line, Modifier.padding(top = 7.dp).widthIn(max = 330.dp), textAlign = TextAlign.Center,
                style = MusixTheme.text.reading.copy(lineHeight = 1.4.em, lineBreak = LineBreak.Heading, color = c.textMuted))
        }
    }
}

/** A section's name with what stands at its end. */
@Composable
internal fun SectionHead(title: String, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, Modifier.semantics { heading() }, style = MusixTheme.text.lead.copy(fontSize = 19.sp, letterSpacing = (-.022).em, color = MusixTheme.colors.text))
        end()
    }
}

@Composable
internal fun OthersLink(turns: Int, onClick: () -> Unit) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val turn by animateFloatAsState(turns * 360f, if (reduced) tween(0) else tween(620, easing = Arrive), label = "turn")
    Row(Modifier.height(44.dp).pressable(role = Press.Chip, haptic = HapticCue.Press, onClick = onClick).padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(MusixIcons.Refresh, null, Modifier.size(17.dp).graphicsLayer { rotationZ = turn }, tint = c.textMuted)
        Text("Другие", style = MusixTheme.text.label.copy(fontSize = 14.sp, color = c.textMuted))
    }
}

// ── the requests ────────────────────────────────────────────────────────────

/** Four requests, two in a row. A new deal comes in tile by tile, each in its place. */
@Composable
internal fun RequestTiles(tiles: List<FrontRequest>, still: Boolean, flying: (String) -> Boolean, onAsk: (FrontRequest, LayoutCoordinates?) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 12.dp
        val w = (maxWidth - gap) / 2
        val name = tileName()
        val line = tileLine()
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            tiles.chunked(2).forEachIndexed { r, row ->
                // both of a row are as tall as the longer words ask for
                val need = remember(row, w, density) {
                    with(density) {
                        val inside = Constraints(maxWidth = (w - 28.dp).roundToPx().coerceAtLeast(1))
                        val text = row.maxOf { measurer.measure(it.name, name, maxLines = 2, constraints = inside).size.height + measurer.measure(it.line, line, maxLines = 2, constraints = inside).size.height }
                        maxOf(96.dp + 50.dp * fontScale, 14.dp + 64.dp + 10.dp + 3.dp + 13.dp + text.toDp())
                    }
                }
                val h by animateDpAsState(need, tween(340, easing = Arrive), label = "row")
                Row(Modifier.height(h), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEachIndexed { i, q -> RequestTile(q, r * 2 + i, still, flying, onAsk, Modifier.weight(1f).fillMaxSize()) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Where the tiles will stand while the page for this moment is being fetched. */
@Composable
internal fun WaitingTiles(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(2) { Skel(Modifier.weight(1f).height(96.dp + 50.dp * LocalDensity.current.fontScale), radius = 26.dp) }
            }
        }
    }
}

@Composable
private fun tileLine() = MusixTheme.text.caption.copy(fontSize = 12.5.sp, lineHeight = 1.3.em, lineBreak = LineBreak.Heading, color = MusixTheme.colors.textMuted)

@Composable
private fun RequestTile(q: FrontRequest, index: Int, still: Boolean, flying: (String) -> Boolean, onAsk: (FrontRequest, LayoutCoordinates?) -> Unit, modifier: Modifier) {
    val reduced = rememberReducedMotion()
    val state = orbNamed(q.orb)
    var word by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val wait = index * 45
    val change = if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
    else (fadeIn(tween(340, 130 + wait, Arrive)) + slideInVertically(tween(340, 130 + wait, Arrive)) { it / 12 }) togetherWith fadeOut(tween(130, wait))
    MattePlate(
        onClick = { onAsk(q, word) },
        modifier = modifier,
        haptic = HapticCue.Press,
        tint = if (q.icon == FrontIcon.Orb) orbColorFor(state) else q.images.lastOrNull()?.palette?.vibrant?.let(::hexColor) ?: orbColorFor(state),
        under = { AnimatedContent(q, Modifier.matchParentSize(), transitionSpec = { change }, label = "under") { TileGround(it) } },
    ) {
        AnimatedContent(q, Modifier.fillMaxSize(), transitionSpec = { change }, label = "tile") { r ->
            Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 13.dp)) {
                TileFace(r, still)
                Spacer(Modifier.weight(1f))
                Text(r.name, Modifier.padding(top = 10.dp).onPlaced { if (r.key == q.key) word = it }.graphicsLayer { alpha = if (flying(r.key)) 0f else 1f }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tileName())
                Text(r.line, Modifier.padding(top = 3.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = tileLine())
            }
        }
    }
}

/** What lies under the glass: the artist, the first cover, or the same orb once more, large. */
@Composable
private fun BoxScope.TileGround(q: FrontRequest) {
    val image = if (q.icon == FrontIcon.Covers) q.images.firstOrNull() else q.images.lastOrNull()
    if (q.icon != FrontIcon.Orb && image != null) {
        ProgressiveImage(null, image.url(256), Modifier.fillMaxSize().alpha(if (MusixTheme.isDark) .66f else .6f), alignment = BiasAlignment(0f, -.5f), hash = image.blurhash)
    } else {
        val state = orbNamed(q.orb)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) { DotOrb(state, orbColorFor(state), size = 190.dp, modifier = Modifier.offset(26.dp, (-8).dp), hero = true, paused = true) }
    }
}

@Composable
private fun TileFace(q: FrontRequest, still: Boolean) {
    Box(Modifier.size(64.dp)) {
        when {
            q.icon == FrontIcon.Artist && q.images.size >= 2 -> {
                Portrait(q.images[0], 46.dp, Modifier.offset(0.dp, 2.dp))
                Portrait(q.images[1], 46.dp, Modifier.offset(27.dp, 18.dp))
            }
            q.icon == FrontIcon.Artist && q.images.isNotEmpty() -> Portrait(q.images[0], 58.dp, Modifier.offset(3.dp, 3.dp))
            q.icon == FrontIcon.Covers && q.images.isNotEmpty() -> q.images.take(3).withIndex().reversed().forEach { (i, img) ->
                Cover(img, q.name, "", Modifier.offset(16.dp, 12.dp).graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1.2f)
                    rotationZ = floatArrayOf(-3f, 11f, -17f)[i]
                    translationX = floatArrayOf(0f, 9f, -9f)[i].dp.toPx()
                }, size = 44.dp, radius = 8.dp)
            }
            else -> { val s = orbNamed(q.orb); DotOrb(s, orbColorFor(s), size = 64.dp, paused = still) }
        }
    }
}

@Composable
private fun Portrait(image: Image, side: Dp, modifier: Modifier) =
    Box(modifier.size(side).dropShadow(CircleShape, Shadow(radius = 14.dp, color = Color(0x47000000), offset = DpOffset(0.dp, 4.dp))).clip(CircleShape)) {
        ProgressiveImage(null, image.url(256), Modifier.fillMaxSize(), alignment = BiasAlignment(0f, -.4f), hash = image.blurhash)
    }

// ── the game of the day ─────────────────────────────────────────────────────

/** How many days in a row, how each of them went, and what is left for today. */
@Composable
internal fun GameCard(day: DayStatus, onOpen: () -> Unit) {
    val c = MusixTheme.colors
    val left = day.total - day.answered
    val say = when {
        day.finished -> "${day.score} из ${day.total}. Новая игра завтра."
        day.answered > 0 -> "Осталось $left ${plural(left, "вопрос", "вопроса", "вопросов")}."
        else -> "Десять вопросов о твоей музыке, есть и на слух."
    }
    MattePlate(onOpen, Modifier.fillMaxWidth(), radius = 28.dp, tint = c.accent, press = Press.Card, haptic = HapticCue.Press) {
        Row(Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(start = 20.dp, end = 18.dp, top = 18.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f).heightIn(min = 144.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Игра дня", style = MusixTheme.text.heading.copy(lineHeight = 1.05.em, letterSpacing = (-.034).em, color = c.text))
                    Text(say, Modifier.padding(top = 7.dp), style = MusixTheme.text.reading.copy(fontSize = 14.5.sp, lineHeight = 1.4.em, color = c.textMuted))
                }
                Box(
                    Modifier.padding(top = 12.dp).height(40.dp).background(if (day.finished) c.text.copy(alpha = .12f) else c.text, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (day.finished) "Ответы" else if (day.answered > 0) "Продолжить" else "Играть", maxLines = 1,
                        style = MusixTheme.text.label.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = if (day.finished) c.text else c.bg))
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(buildAnnotatedString {
                    pushStyle(SpanStyle(color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)); append("${day.streak}"); pop()
                    append(" ${plural(day.streak, "день", "дня", "дней")} подряд")
                }, Modifier.padding(top = 4.dp, bottom = 10.dp), maxLines = 1, style = MusixTheme.text.caption.copy(fontSize = 13.5.sp, color = c.textMuted))
                DayMeter(day.meter(), if (day.answered > 0) day.score else null, day.finished, bars = day.total.coerceAtLeast(1))
            }
        }
    }
}

internal fun DayStatus.meter(): List<MeterDay> = week.map { (d, score) -> MeterDay(shortDay(d), score) }
internal fun shortDay(d: LocalDate) = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")[d.dayOfWeek.value - 1]

// ── «Из твоей музыки» ───────────────────────────────────────────────────────

/** Things worth knowing, one card behind another. Nothing here offers to play a list: the requests do that. */
@Composable
internal fun FactDeck(cards: List<FrontFact>, onAsk: (FrontFact) -> Unit) {
    val deck = rememberCardDeckState(cards)
    var turned by remember(cards) { mutableIntStateOf(-1) }
    val scale = LocalDensity.current.fontScale
    SectionHead("Из твоей музыки") { DeckPips(cards.size, deck) }
    CardDeck(
        cards.size, deck,
        onTap = { i -> if (cards[i].kind == "line" && turned != i) turned = i else onAsk(cards[i]) },
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(232.dp + 120.dp * (scale - 1f).coerceAtLeast(0f)),
    ) { i -> FactCard(cards[i], turned == i) }
}

@Composable
private fun cardColor(f: FrontFact): Color {
    val own = (f.images.lastOrNull())?.palette?.vibrant?.let(::hexColor) ?: MusixTheme.colors.accent
    return if (MusixTheme.isDark) lerp(Color(0xFF17171D), own, .17f) else lerp(Color.White, own, .16f)
}

@Composable
private fun FactCard(f: FrontFact, turned: Boolean) {
    val shape = RoundedCornerShape(28.dp)
    val dark = MusixTheme.isDark
    val ground = cardColor(f)
    val face = Modifier.fillMaxSize()
        .dropShadow(shape, Shadow(radius = 20.dp, color = if (dark) Color(0x4D000000) else Color(0x21342A60), offset = DpOffset(0.dp, 8.dp)))
        .clip(shape).background(ground)
    if (f.kind == "line") LineCard(f, turned, face) else Box(face) {
        val c = MusixTheme.colors
        val art = f.kind == "artist" && f.images.isNotEmpty()
        if (art) {
            ProgressiveImage(null, f.images[0].url(512), Modifier.fillMaxSize(), alignment = BiasAlignment(.2f, -.56f), hash = f.images[0].blurhash)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(.2f to Color(0x0008080C), .56f to Color(0x8008080C), .94f to Color(0xE008080C))) })
        }
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            val head: @Composable () -> Unit = { Text(f.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = factTitle(if (art) Color.White else c.text)) }
            val body: @Composable () -> Unit = { Text(f.text, Modifier.padding(top = 6.dp), maxLines = 5, overflow = TextOverflow.Ellipsis, style = factText(if (art) Color(0xD6FFFFFF) else c.textMuted)) }
            when {
                f.kind == "sample" -> {
                    head()
                    Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(f.images.getOrNull(0), f.title, "", size = 88.dp, radius = 9.dp)
                        DotArc(Modifier.weight(1f).height(60.dp))
                        Cover(f.images.getOrNull(1), f.title, "", size = 88.dp, radius = 9.dp)
                    }
                    body()
                }
                f.kind == "years" -> {
                    head()
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                        f.years.forEachIndexed { i, (name, year) ->
                            Column {
                                Text("$year", style = MusixTheme.text.title.copy(fontSize = 54.sp, lineHeight = .9.em, letterSpacing = (-.06).em, fontFeatureSettings = "tnum", color = if (i == f.years.lastIndex) c.text else c.text.copy(alpha = .5f)))
                                Text(name, Modifier.padding(top = 6.dp), style = MusixTheme.text.body.copy(fontWeight = FontWeight.Medium, color = c.textMuted))
                            }
                        }
                    }
                    body()
                }
                art -> { Spacer(Modifier.weight(1f)); head(); body() }
                else -> {
                    Box(Modifier.weight(1f)) { Cover(f.images.firstOrNull(), f.title, "", size = 76.dp, radius = 10.dp) }
                    Spacer(Modifier.height(10.dp))
                    head(); body()
                }
            }
        }
    }
}

@Composable
private fun factTitle(color: Color) = MusixTheme.text.heading.copy(fontSize = 22.sp, lineHeight = 1.1.em, letterSpacing = (-.03).em, lineBreak = LineBreak.Heading, color = color)
@Composable
private fun factText(color: Color) = MusixTheme.text.reading.copy(fontSize = 14.5.sp, lineHeight = 1.4.em, color = color)

/** «Строчка на сегодня»: a line of one's own song; turned over, the song is there. */
@Composable
private fun LineCard(f: FrontFact, turned: Boolean, face: Modifier) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val a = animateFloatAsState(if (turned) 180f else 0f, if (reduced) tween(0) else tween(620, easing = Arrive), label = "flip")
    val back by remember { derivedStateOf { a.value > 90f } }
    Box(Modifier.fillMaxSize().graphicsLayer { rotationY = a.value; cameraDistance = 14f * density }) {
        Box(face.graphicsLayer { if (back) scaleX = -1f }) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                if (!back) {
                    Text("Строчка на сегодня", style = factTitle(c.text))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Text("«${f.line.orEmpty()}»", maxLines = 4, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.reading.copy(fontSize = 19.sp, lineHeight = 1.4.em, color = c.text))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Чья она?", style = MusixTheme.text.label.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.text))
                        Icon(MusixIcons.ChevronRight, null, Modifier.size(16.dp), tint = c.text)
                    }
                } else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Cover(f.images.firstOrNull(), f.track?.title.orEmpty(), f.track?.artist.orEmpty(), size = 120.dp, radius = 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(f.track?.title.orEmpty(), maxLines = 3, overflow = TextOverflow.Ellipsis, style = factTitle(c.text))
                        Text(f.track?.artist.orEmpty(), Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = factText(c.textMuted))
                    }
                }
            }
        }
    }
}
