package ru.musixai.app.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.Morph
import ru.musixai.app.core.designsystem.surface.MorphFrom
import ru.musixai.app.core.designsystem.surface.MorphMenu
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text

/** The wall's heading line, and where it stops under the sections' names. */
internal val WallLineHeight = 48.dp
internal val WallLineStop = 50.dp

private const val STUCK_SCALE = 0.84f

/**
 * Where the wall's heading stands. The heading is the last line of the list's first item (under the
 * shelf); once the list has carried it up to [WallLineStop] it stays there as a glass capsule over the
 * wall, so it is drawn twice: in the list, and — while it is stuck — in the glass layer over it.
 */
@Stable
internal class WallFrame(val list: LazyListState) {
    /** How far a pinch in progress has carried the first item (px): its rows above the finger change height. */
    var shift by mutableFloatStateOf(0f)
    /** The first item's height when it was last on screen. */
    var head by mutableIntStateOf(0)

    /** The line's top on screen (under the status bar): [top] is the list's content padding, [line] the line's height, px. */
    fun lineY(top: Float, stop: Float, line: Float): Float {
        val items = list.layoutInfo.visibleItemsInfo
        val first = items.firstOrNull { it.index == 0 } ?: return if (items.isEmpty()) top + head - line else stop
        return maxOf(stop, top + first.offset + first.size - line + shift)
    }

    fun stuck(top: Float, stop: Float, line: Float): Boolean = list.layoutInfo.visibleItemsInfo.isNotEmpty() && lineY(top, stop, line) <= stop + 0.5f

    /** How much of the sections' title has folded: over the first [range] px of the scroll. */
    fun fold(range: Float): Float = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / range).coerceIn(0f, 1f)

    /** The scroll offset of the first item that puts the line exactly at its stop. */
    fun offsetAtStop(top: Float, stop: Float, line: Float): Int = (top + head - line - stop).toInt().coerceAtLeast(0)
}

/** What the heading says: the group under it. */
internal data class WallGroup(val index: Int, val name: String, val count: Int, val flag: String)

internal fun <T> List<LibraryGroup<T>>.heading(i: Int): WallGroup? =
    getOrNull(i.coerceIn(0, (size - 1).coerceAtLeast(0)))?.let { WallGroup(i, if (size > 1) it.name else "Все", it.items.size, countryFlag(it.countryCode)) }

/**
 * The line itself: the group's name with its count (a tap lists the groups) and the sort at the right.
 * [stuck] is 0 as a line of the page and 1 as the capsule; [glass] says whether this copy may draw it.
 */
@Composable
internal fun WallLine(
    group: WallGroup,
    many: Boolean,
    pad: Dp,
    stuck: () -> Float,
    glass: Boolean,
    nameAlpha: () -> Float,
    sortAlpha: () -> Float,
    onGroups: (Rect) -> Unit,
    onSort: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MusixTheme.colors
    val name = remember { Spot() }
    val sort = remember { Spot() }
    Row(modifier.fillMaxWidth().height(WallLineHeight).padding(start = pad, end = pad - 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Box(
            Modifier.weight(1f, fill = false)
                // the capsule's own edge is outside the words: they stay where the line had them
                .offset(x = if (glass) (-16).dp else 0.dp)
                .graphicsLayer {
                    val k = stuck()
                    alpha = nameAlpha()
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    translationX = 11.dp.toPx() * k
                    val s = 1f + (STUCK_SCALE - 1f) * k
                    scaleX = s; scaleY = s
                }
                .onGloballyPositioned { name.at = it }
                .semantics { role = Role.DropdownList; contentDescription = "${group.name}, ${group.count}. Перейти к группе" }
                .pressable(enabled = many, role = Press.Chip) { name.rect()?.let(onGroups) },
        ) {
            if (glass) Box(Modifier.matchParentSize().graphicsLayer { alpha = stuck().coerceIn(0f, 1f) }.liquidGlass(RoundedCornerShape(999.dp), GlassTone.Deep, shadow = false))
            GroupFace(group, many, Modifier.padding(horizontal = if (glass) 16.dp else 0.dp), roll = glass)
        }
        Box(
            Modifier.size(48.dp).graphicsLayer { alpha = sortAlpha() }
                .semantics { role = Role.Button; contentDescription = "Сортировка и вид" }
                .pressable(role = Press.Icon) { sort.rect()?.let(onSort) },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(40.dp).onGloballyPositioned { sort.at = it }, contentAlignment = Alignment.Center) {
                if (glass) Box(Modifier.matchParentSize().graphicsLayer { alpha = stuck().coerceIn(0f, 1f) }.liquidGlass(CircleShape, GlassTone.Deep, shadow = false))
                Icon(MusixIcons.Bars, null, Modifier.size(20.dp), tint = c.text)
            }
        }
    }
}

/** Where a control stands, read when it is pressed: nothing is recomposed as it moves. */
private class Spot { var at: LayoutCoordinates? = null; fun rect(): Rect? = at?.takeIf { it.isAttached }?.boundsInRoot() }

/** The name, its count and the chevron. A new group [roll]s in the way the wall goes. */
@Composable
private fun GroupFace(group: WallGroup, many: Boolean, modifier: Modifier = Modifier, roll: Boolean = false) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    Row(modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val face: @Composable (WallGroup) -> Unit = { g ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (g.flag.isNotEmpty()) Text(g.flag, fontSize = 17.sp)
                Text(g.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.lead.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.026).em, lineHeight = 1.1.em, color = c.text))
                Text("${g.count}", maxLines = 1, style = MusixTheme.text.number.copy(fontSize = 12.5.sp, color = c.textSubtle))
            }
        }
        if (!roll || reduced) Box(Modifier.weight(1f, fill = false)) { face(group) }
        else AnimatedContent(
            group, Modifier.weight(1f, fill = false),
            transitionSpec = {
                val up = if (targetState.index >= initialState.index) 1 else -1
                (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 5 * up }) togetherWith fadeOut(tween(90))
            },
            contentAlignment = Alignment.CenterStart, label = "wall_group",
        ) { face(it) }
        if (many) Icon(MusixIcons.ChevronDown, null, Modifier.size(17.dp), tint = c.textSubtle)
    }
}

/** 0 → 1 as the line becomes the capsule: one spring both ways. */
@Composable
internal fun rememberStuck(stuck: Boolean): () -> Float {
    val reduced = rememberReducedMotion()
    val k = animateFloatAsState(if (stuck) 1f else 0f, if (reduced) tween(0) else spring(dampingRatio = 0.8f, stiffness = 420f), label = "wall_stuck")
    return { k.value }
}

/**
 * The groups, out of the heading itself: names with their ranges and counts; letters and decades (names
 * of three signs at most) as a grid of keys.
 */
@Composable
internal fun <T> GroupMenu(
    morph: Morph,
    anchor: Rect?,
    stuck: Boolean,
    groups: List<LibraryGroup<T>>,
    active: Int,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val keys = groups.all { it.name.length <= 3 }
    val shown = groups.heading(active) ?: return
    fun pick(i: Int) { haptics.perform(HapticPattern.Group, fromUser = true); onClose(); onPick(i) }
    MorphMenu(
        morph, anchor, onClose, radiusFrom = 22.dp, scrim = 0.24f, glass = GlassTone.Deep, maxWidth = if (keys) 320.dp else 280.dp,
        from = MorphFrom(glass = if (stuck) GlassTone.Deep else null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.graphicsLayer { if (stuck) { transformOrigin = TransformOrigin(0f, 0.5f); scaleX = STUCK_SCALE; scaleY = STUCK_SCALE } }) {
                    GroupFace(shown, true, Modifier.padding(horizontal = if (stuck) 16.dp else 0.dp))
                }
            }
        },
    ) {
        if (keys) Column(Modifier.fillMaxWidth().padding(8.dp)) {
            groups.indices.chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { i ->
                        Box(
                            Modifier.weight(1f).height(46.dp).semantics { selected = i == active }.pressable(role = Press.Chip) { pick(i) }
                                .clip(RoundedCornerShape(12.dp)).background(if (i == active) glassInk().copy(alpha = 0.09f) else androidx.compose.ui.graphics.Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) { Text(groups[i].name, style = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.text)) }
                    }
                    repeat(6 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        } else {
            val scroll = rememberScrollState()
            LaunchedEffect(Unit) { snapScroll(scroll, active, groups.size) }
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(scroll).padding(6.dp)) {
                groups.forEachIndexed { i, g ->
                    MenuLine(g.name, g.sub, "${g.items.size}", i == active, countryFlag(g.countryCode)) { pick(i) }
                }
            }
        }
    }
}

/** The chosen line is in sight as a long list opens. */
internal suspend fun snapScroll(scroll: androidx.compose.foundation.ScrollState, active: Int, n: Int) {
    androidx.compose.runtime.withFrameNanos { }
    if (n > 0 && scroll.maxValue > 0) scroll.scrollTo((scroll.maxValue * (active / (n - 1f).coerceAtLeast(1f))).toInt())
}

/** A line of a list that opens out of a heading (the wall's groups, the history's days). */
@Composable
internal fun MenuLine(name: String, sub: String?, value: String, chosen: Boolean, flag: String = "", onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().semantics { selected = chosen }.pressable(role = Press.Row, onClick = onClick)
            .clip(RoundedCornerShape(16.dp)).background(if (chosen) glassInk().copy(alpha = 0.09f) else androidx.compose.ui.graphics.Color.Transparent)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (flag.isNotEmpty()) Text(flag, fontSize = 17.sp)
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium, lineHeight = 1.25.em, color = c.text))
            if (sub != null) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = glassInk(soft = true)))
        }
        Text(value, maxLines = 1, style = MusixTheme.text.number.copy(fontSize = 13.sp, color = glassInk(soft = true)))
    }
}
