package ru.musixai.app.feature.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.float
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sin

private val CardHeight = 186.dp
private val CardShape = RoundedCornerShape(22.dp)

/**
 * Swipeable stack of up to 5 visually distinct discovery cards.
 * Vertical drags pass straight through to the parent scroller; horizontal drags past touchSlop
 * carry the top card and send it under the pile with [HapticPattern.Turn].
 */
@Composable
internal fun AssistantDeck(
    cards: List<DeckCard>,
    cardIndex: Int,
    totalCount: Int,
    enabled: Boolean,
    onAsk: (DeckCard) -> Unit,
    onSwipeNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (cards.isEmpty()) return
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val cardsNow by rememberUpdatedState(cards)
    val onNextNow by rememberUpdatedState(onSwipeNext)
    val onAskNow by rememberUpdatedState(onAsk)
    val enabledNow by rememberUpdatedState(enabled)

    // Gesture & animation state live on the stationary container so graphicsLayer transforms
    // on the moving card never feed back into pointer coordinates.
    var deckWidthPx by remember { mutableFloatStateOf(0f) }
    val dragAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var liveDragX by remember { mutableFloatStateOf(0f) }
    var isPressed by remember { mutableStateOf(false) }
    var animatingOut by remember { mutableStateOf(false) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !isDragging) 0.985f else 1f,
        animationSpec = if (reduced) tween(0) else MusixSprings.snap(),
        label = "deckPress",
    )

    fun dismissCard(dir: Float, startX: Float? = null, initialVelocity: Float = 0f) {
        if (animatingOut || cardsNow.size <= 1) return
        animatingOut = true
        haptics.perform(HapticPattern.Turn, fromUser = true)
        val widthPx = deckWidthPx.coerceAtLeast(with(density) { 320.dp.toPx() })
        val flyOutPx = widthPx * 1.28f
        scope.launch {
            try {
                if (startX != null) dragAnim.snapTo(startX)
                isDragging = false
                if (reduced) {
                    dragAnim.snapTo(dir * flyOutPx)
                } else {
                    dragAnim.animateTo(
                        targetValue = dir * flyOutPx,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = 4f),
                        initialVelocity = initialVelocity.coerceIn(-4500f, 4500f),
                    )
                }
                onNextNow()
                dragAnim.snapTo(0f)
                liveDragX = 0f
            } finally {
                animatingOut = false
            }
        }
    }

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Из твоей музыки",
                style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textSubtle),
            )
            if (totalCount > 1) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .pressable(enabled = enabled && !animatingOut, role = Press.Chip) {
                            dismissCard(dir = -1f)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "${(cardIndex % totalCount) + 1} из $totalCount",
                        style = MusixTheme.text.number.copy(fontSize = 11.5.sp, color = c.textSubtle),
                    )
                    Icon(MusixIcons.ChevronRight, "Следующая карточка", Modifier.size(13.dp), tint = c.textSubtle)
                }
            }
        }

        // Render up to 4 layers (bottom-to-top); layer 3 starts invisible and fades in smoothly
        // as the top card is swiped, giving a zero-jump handoff when the deck rotates.
        val visible = cards.take(4)
        val swipeGesture = Modifier.pointerInput(Unit) {
            val minSwipePx = with(density) { 84.dp.toPx() }
            val flingPx = with(density) { 520.dp.toPx() }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!enabledNow || animatingOut) return@awaitEachGesture
                val canSwipe = cardsNow.size > 1
                val slop = viewConfiguration.touchSlop
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var dragging = false
                var yieldedVertical = false
                var dx = 0f
                isPressed = true

                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Main)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    val total = ch.position - down.position
                    if (!dragging) {
                        if (abs(total.y) > slop && abs(total.y) > abs(total.x)) {
                            yieldedVertical = true
                            isPressed = false
                            break // yield cleanly to parent vertical scroll
                        }
                        if (canSwipe && abs(total.x) > slop && abs(total.x) >= abs(total.y)) {
                            dragging = true
                            isPressed = false
                            isDragging = true
                            scope.launch { dragAnim.stop() }
                        }
                    }
                    if (dragging) {
                        ch.consume()
                        dx = total.x
                        liveDragX = dx
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                    }
                }

                isPressed = false
                if (dragging) {
                    val vx = tracker.calculateVelocity().x
                    val widthPx = deckWidthPx.coerceAtLeast(with(density) { 320.dp.toPx() })
                    val swipePx = (widthPx * 0.27f).coerceAtLeast(minSwipePx)
                    val flickForward = abs(vx) > flingPx && (dx == 0f || sign(dx) == sign(vx))
                    if (abs(dx) > swipePx || flickForward) {
                        val dir = if (abs(dx) > 10f) sign(dx) else sign(vx).takeIf { it != 0f } ?: -1f
                        dismissCard(dir = dir, startX = dx, initialVelocity = vx)
                    } else {
                        scope.launch {
                            dragAnim.snapTo(dx)
                            isDragging = false
                            dragAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = if (reduced) tween(0) else MusixSprings.gesture(),
                                initialVelocity = vx.coerceIn(-3000f, 3000f),
                            )
                        }
                    }
                } else if (!yieldedVertical && enabledNow && !animatingOut) {
                    // Clean tap on the top card
                    cardsNow.firstOrNull()?.let { top ->
                        haptics.perform(HapticPattern.Press, fromUser = true)
                        onAskNow(top)
                    }
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(CardHeight + 18.dp)
                .onSizeChanged { deckWidthPx = it.width.toFloat() }
                .then(swipeGesture),
        ) {
            for (pos in visible.lastIndex downTo 0) {
                val card = visible[pos]
                key(card.id) {
                    val isTop = pos == 0
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(CardHeight)
                            .zIndex((10 - pos).toFloat())
                            .graphicsLayer {
                                val x = if (isDragging) liveDragX else dragAnim.value
                                val widthRef = deckWidthPx.coerceAtLeast(320.dp.toPx())
                                val progress = (abs(x) / (widthRef * 0.52f)).coerceIn(0f, 1f)
                                if (isTop) {
                                    translationX = x
                                    translationY = -abs(x) * 0.03f
                                    scaleX = pressScale
                                    scaleY = pressScale
                                    rotationZ = ((x / widthRef) * 10.5f).coerceIn(-12f, 12f)
                                    transformOrigin = TransformOrigin(0.5f, 1.15f)
                                    val fadeStart = widthRef * 0.48f
                                    val fadeSpan = widthRef * 0.72f
                                    alpha = (1f - ((abs(x) - fadeStart) / fadeSpan).coerceIn(0f, 1f)).coerceIn(0f, 1f)
                                } else {
                                    val effPos = (pos - progress).coerceAtLeast(0f)
                                    translationX = 0f
                                    translationY = (effPos * 9f).dp.toPx()
                                    val s = 1f - effPos * 0.045f
                                    scaleX = s
                                    scaleY = s
                                    alpha = if (pos <= 2) {
                                        (1f - effPos * 0.22f).coerceIn(0f, 1f)
                                    } else {
                                        // 4th card fades smoothly into slot 2 as top card leaves
                                        (progress * (1f - 2f * 0.22f)).coerceIn(0f, 1f)
                                    }
                                }
                            },
                    ) {
                        DeckCardSurface(card, active = isTop)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckCardSurface(card: DeckCard, active: Boolean) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val stateColor = orbColorFor(card.orbState)
    val wash = stateColor.copy(alpha = if (dark) 0.14f else 0.10f)
    Box(
        Modifier
            .fillMaxSize()
            .clip(CardShape)
            .background(c.float)
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(
                        0f to wash,
                        0.68f to wash.copy(alpha = 0.02f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.22f, size.height * 0.18f),
                        radius = size.width * 0.85f,
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.22f, size.height * 0.18f),
                )
            }
            .border(0.75.dp, c.border, CardShape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        when (card) {
            is DeckCard.NameOrigin -> NameOriginLayout(card, stateColor, active)
            is DeckCard.Anniversary -> AnniversaryLayout(card, stateColor, active)
            is DeckCard.Guest -> GuestLayout(card, stateColor, active)
            is DeckCard.LyricHook -> LyricHookLayout(card, stateColor, active)
            is DeckCard.SampleLink -> SampleLinkLayout(card, stateColor, active)
        }
    }
}

@Composable
private fun CardKicker(card: DeckCard, color: Color, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        DotOrb(card.orbState, color, size = 18.dp, paused = !active)
        Text(
            card.kicker,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MusixTheme.text.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MusixTheme.colors.textSubtle),
        )
    }
}

@Composable
private fun CardCta(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MusixTheme.text.label.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MusixTheme.colors.text),
        )
        Icon(MusixIcons.ChevronRight, null, Modifier.size(15.dp), tint = MusixTheme.colors.textMuted)
    }
}

/** 1 · Откуда название: portrait on the left, bold question in the middle, dedicated CTA row at bottom. */
@Composable
private fun NameOriginLayout(card: DeckCard.NameOrigin, color: Color, active: Boolean) {
    val c = MusixTheme.colors
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Cover(card.image, card.artistName, "", Modifier.width(96.dp).fillMaxHeight(), size = null, radius = 14.dp, shadow = true)
        Column(Modifier.weight(1f).fillMaxHeight()) {
            CardKicker(card, color, active)
            Spacer(Modifier.weight(1f))
            val highlighted = remember(card.question, card.artistName, color, c.text) {
                val idx = card.question.indexOf(card.artistName, ignoreCase = true)
                if (idx >= 0) buildAnnotatedString {
                    append(card.question.substring(0, idx))
                    withStyle(SpanStyle(color = color)) { append(card.question.substring(idx, idx + card.artistName.length)) }
                    append(card.question.substring(idx + card.artistName.length))
                } else buildAnnotatedString { append(card.question) }
            }
            Text(
                highlighted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.heading.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.2.em, letterSpacing = (-0.02).em, color = c.text),
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CardCta("Узнать")
            }
        }
    }
}

/** 2 · Юбилей альбома: sleeve + peeking vinyl on left, tabular big years + title + subtitle, dedicated bottom CTA row. */
@Composable
private fun AnniversaryLayout(card: DeckCard.Anniversary, color: Color, active: Boolean) {
    val c = MusixTheme.colors
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(114.dp).height(96.dp), contentAlignment = Alignment.CenterStart) {
            // Peeking matte vinyl record behind the sleeve
            Canvas(Modifier.offset(x = 24.dp).size(88.dp)) {
                val r = size.minDimension / 2f
                val ctr = Offset(size.width / 2f, size.height / 2f)
                drawCircle(Color(0xFF141418), r, ctr)
                drawCircle(Color.White.copy(alpha = 0.06f), r - 2f, ctr, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f))
                drawCircle(Color.White.copy(alpha = 0.04f), r * 0.72f, ctr, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                drawCircle(Color(0xFFD2AE68), r * 0.25f, ctr)
                drawCircle(Color(0xFF0B0B0E), r * 0.09f, ctr)
            }
            Cover(card.image, card.albumTitle, card.artist.orEmpty(), size = 90.dp, radius = 9.dp, shadow = true)
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            CardKicker(card, color, active)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${card.years}",
                    style = MusixTheme.text.number.copy(fontSize = 34.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.04).em, lineHeight = 1.em, color = c.text),
                )
                Text(
                    ruYears(card.years),
                    Modifier.padding(bottom = 4.dp),
                    style = MusixTheme.text.caption.copy(fontSize = 13.5.sp, color = c.textSubtle),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                card.albumTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em, color = c.text),
            )
            val sub = listOfNotNull(card.artist?.takeIf { it.isNotBlank() }, card.releaseYear?.toString()).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, color = c.textSubtle),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CardCta("История альбома")
            }
        }
    }
}

/** 3 · Гость в твоей музыке: round avatar + hosts line, bottom row with mini cover stack & CTA. */
@Composable
private fun GuestLayout(card: DeckCard.Guest, color: Color, active: Boolean) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxSize()) {
        CardKicker(card, color, active)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(56.dp).border(1.5.dp, color.copy(alpha = 0.55f), CircleShape).padding(2.dp).clip(CircleShape)) {
                Cover(card.image, card.name, "", Modifier.fillMaxSize(), size = null, radius = 28.dp, shadow = false)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    card.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.heading.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, color = c.text),
                )
                Text(
                    card.line,
                    Modifier.padding(top = 2.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, lineHeight = 1.35.em, color = c.textSubtle),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (card.covers.isNotEmpty()) {
                Box(Modifier.height(34.dp).width((34 + (card.covers.take(4).size - 1) * 24).dp)) {
                    card.covers.take(4).forEachIndexed { idx, img ->
                        Box(
                            Modifier
                                .offset(x = (idx * 24).dp)
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .border(1.5.dp, c.float, RoundedCornerShape(9.dp)),
                        ) {
                            Cover(img, "", "", Modifier.fillMaxSize(), size = null, radius = 8.dp, shadow = false)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            val cta = card.trackCount?.let { "Собрать $it ${ruSongs(it)}" } ?: "Собрать песни"
            CardCta(cta)
        }
    }
}

/** 4 · Строчка-крючок: the lyric line itself is the hero, dotted bar + CTA at bottom. */
@Composable
private fun LyricHookLayout(card: DeckCard.LyricHook, color: Color, active: Boolean) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxSize()) {
        CardKicker(card, color, active)
        Spacer(Modifier.weight(1f))
        Text(
            "«${card.line}»",
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            style = MusixTheme.text.reading.copy(fontSize = 19.sp, fontStyle = FontStyle.Italic, lineHeight = 1.34.em, color = c.text),
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Canvas(Modifier.weight(1f).height(8.dp)) {
                val step = 8.dp.toPx()
                val r = 1.3.dp.toPx()
                var x = r
                while (x < size.width) {
                    drawCircle(color.copy(alpha = 0.55f), r, Offset(x, size.height / 2f))
                    x += step
                }
            }
            CardCta("Найти песню")
        }
    }
}

/** 5 · Что зашито в битах: two library covers connected by a dotted arc (or 1 cover + hook), dedicated bottom CTA. */
@Composable
private fun SampleLinkLayout(card: DeckCard.SampleLink, color: Color, active: Boolean) {
    val c = MusixTheme.colors
    val hasPair = card.dstTitle != null || card.dstCover != null
    Column(Modifier.fillMaxSize()) {
        CardKicker(card, color, active)
        Spacer(Modifier.weight(1f))
        if (hasPair) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(84.dp), horizontalAlignment = Alignment.Start) {
                    Cover(card.srcCover, card.srcTitle.orEmpty(), card.srcArtist.orEmpty(), size = 64.dp, radius = 10.dp, shadow = true)
                    Text(
                        card.srcTitle.orEmpty(),
                        Modifier.padding(top = 5.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.body.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.text),
                    )
                }
                DottedArc(color, Modifier.weight(1f).height(64.dp).padding(bottom = 14.dp))
                Column(Modifier.width(84.dp), horizontalAlignment = Alignment.End) {
                    Cover(card.dstCover, card.dstTitle.orEmpty(), card.dstArtist.orEmpty(), size = 64.dp, radius = 10.dp, shadow = true)
                    Text(
                        card.dstTitle.orEmpty(),
                        Modifier.padding(top = 5.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.body.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.text),
                    )
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Cover(card.srcCover, card.srcTitle ?: card.headline, card.srcArtist.orEmpty(), size = 76.dp, radius = 12.dp, shadow = true)
                Column(Modifier.weight(1f)) {
                    Text(
                        card.headline.replaceFirstChar { it.uppercase() },
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.28.em, color = c.text),
                    )
                    card.badge?.let { b ->
                        Text(
                            b,
                            Modifier.padding(top = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = color),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (hasPair && !card.badge.isNullOrBlank()) {
                Text(
                    card.badge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = color),
                )
            }
            Spacer(Modifier.weight(1f))
            CardCta("Как это сделано")
        }
    }
}

@Composable
internal fun DottedArc(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val count = 11
        val pad = 8.dp.toPx()
        val span = (size.width - pad * 2f).coerceAtLeast(4f)
        for (i in 0..count) {
            val t = i.toFloat() / count
            val arc = sin(PI * t).toFloat()
            val x = pad + t * span
            val y = size.height * 0.62f - arc * size.height * 0.34f
            val r = (1.1f + arc * 1.1f).dp.toPx()
            drawCircle(color.copy(alpha = 0.38f + 0.62f * arc), r, Offset(x, y))
        }
    }
}
