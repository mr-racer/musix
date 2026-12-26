package ru.musixai.app.feature.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.Empty
import ru.musixai.app.core.designsystem.content.Skel
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.gesture.rubberBand
import ru.musixai.app.core.designsystem.motion.FlightKey
import ru.musixai.app.core.designsystem.motion.FlightKind
import ru.musixai.app.core.designsystem.motion.flightSpot
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import kotlin.math.abs

/** Flattened row model so LazyColumn handles grouped 2/3/4-column grids and rows cleanly with exact group jump indices. */
internal sealed interface WallEntry<out T> {
    data class Heading<T>(val groupIndex: Int, val group: LibraryGroup<T>, val first: Boolean) : WallEntry<T>
    data class GridRow<T>(val groupIndex: Int, val rowIndex: Int, val items: List<T>, val cols: Int) : WallEntry<T>
    data class LineItem<T>(val groupIndex: Int, val item: T) : WallEntry<T>
}

internal fun <T> buildWallEntries(
    groups: List<LibraryGroup<T>>,
    view: CollectionView,
    cols: Int,
): Pair<List<WallEntry<T>>, IntArray> {
    val entries = mutableListOf<WallEntry<T>>()
    val groupOffsets = IntArray(groups.size)
    val showHeadings = groups.size > 1
    groups.forEachIndexed { gi, g ->
        groupOffsets[gi] = entries.size
        if (showHeadings) {
            entries.add(WallEntry.Heading(gi, g, first = gi == 0))
        }
        if (view == CollectionView.Grid) {
            val chunks = g.items.chunked(cols)
            chunks.forEachIndexed { ri, chunk ->
                entries.add(WallEntry.GridRow(gi, ri, chunk, cols))
            }
        } else {
            g.items.forEach { item ->
                entries.add(WallEntry.LineItem(gi, item))
            }
        }
    }
    return entries to groupOffsets
}

@Composable
internal fun <T> QuickJumpChips(
    groups: List<LibraryGroup<T>>,
    activeIndex: Int,
    showCount: Boolean,
    horizontalPadding: Dp,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val rowState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex in groups.indices) {
            rowState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = rowState,
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadeW = 20.dp.toPx()
                if (rowState.canScrollBackward) {
                    drawRect(
                        Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = fadeW),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (rowState.canScrollForward) {
                    drawRect(
                        Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - fadeW, endX = size.width),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
        contentPadding = PaddingValues(start = horizontalPadding, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(groups, key = { _, g -> g.key }) { i, g ->
            val on = i == activeIndex
            val targetBg = when {
                on -> c.text
                dark -> Color.White.copy(alpha = 0.12f)
                else -> Color(0xECFFFFFF)
            }
            val targetBorder = when {
                on -> Color.Transparent
                dark -> Color.White.copy(alpha = 0.09f)
                else -> Color.Black.copy(alpha = 0.10f)
            }
            val targetFg = when {
                on -> c.bg
                dark -> c.text.copy(alpha = 0.84f)
                else -> c.text.copy(alpha = 0.86f)
            }
            val bg by animateColorAsState(targetBg, tween(180), label = "chip_bg")
            val borderColor by animateColorAsState(targetBorder, tween(180), label = "chip_bd")
            val fg by animateColorAsState(targetFg, tween(180), label = "chip_fg")
            Row(
                Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(bg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                    .pressable(role = Press.Chip) { onJump(i) }
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val flag = countryFlag(g.countryCode)
                if (flag.isNotEmpty()) {
                    Text(flag, fontSize = 13.sp)
                }
                Text(
                    g.name,
                    style = MusixTheme.text.label.copy(
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg,
                    ),
                    maxLines = 1,
                )
                if (showCount) {
                    Text(
                        "${g.items.size}",
                        style = MusixTheme.text.number.copy(
                            fontSize = 11.sp,
                            color = if (on) c.bg.copy(alpha = 0.72f) else c.textSubtle,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun <T> CollectionWall(
    groups: List<LibraryGroup<T>>,
    view: CollectionView,
    cols: Int,
    loaded: Boolean,
    emptyTitle: String,
    emptyBody: String,
    listState: LazyListState,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    horizontalPadding: Dp,
    isArtist: Boolean = false,
    highlightedGroupKey: String? = null,
    wallTransitionAlpha: () -> Float = { 1f },
    wallTransitionOffsetY: () -> Float = { 0f },
    wallTransitionScale: () -> Float = { 1f },
    onColsChange: (Int) -> Unit,
    onActiveGroupChange: (Int) -> Unit,
    onPullSearch: () -> Unit,
    onPinchActive: (Boolean) -> Unit,
    itemKey: (T) -> String,
    tileContent: @Composable (T, Int, Int, () -> Float, Modifier) -> Unit,
    rowContent: @Composable (T, Int) -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()

    val currentGroups by rememberUpdatedState(groups)
    val currentCols by rememberUpdatedState(cols)
    val currentOnColsChange by rememberUpdatedState(onColsChange)
    val currentOnPullSearch by rememberUpdatedState(onPullSearch)
    val currentOnPinchActive by rememberUpdatedState(onPinchActive)

    val (entries, _) = remember(groups, view, cols) { buildWallEntries(groups, view, cols) }

    // Track active group for top quick-jump chips (right-edge scrubber removed per owner feedback)
    val activeGroup by remember(entries, groups) {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            val e = entries.getOrNull(first)
            when (e) {
                is WallEntry.Heading -> e.groupIndex
                is WallEntry.GridRow -> e.groupIndex
                is WallEntry.LineItem -> e.groupIndex
                null -> 0
            }
        }
    }
    LaunchedEffect(activeGroup) { onActiveGroupChange(activeGroup) }

    // Pull-to-Search: calibrated rubber-band curve (52 dp visual threshold reached at ~101 dp thumb pull,
    // max asymptote 140 dp so the circle fills smoothly past 100% without hitting an asymptotic ceiling).
    val pullState = rememberPullToSearchState(
        isAtTop = { !listState.canScrollBackward },
        onTrigger = { currentOnPullSearch() },
    )

    // Apple-Photos-style per-tile pinch morph (2 <-> 3 <-> 4 columns)
    var activePinchPlan by remember { mutableStateOf<PinchPlan<T>?>(null) }
    val pinchProgress = remember { Animatable(0f) }
    var pinchBoundaryScale by remember { mutableFloatStateOf(1f) }
    val topPadPx = with(density) { topContentPadding.toPx() }
    val horizPadPx = with(density) { horizontalPadding.toPx() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportW = constraints.maxWidth.toFloat()
        val viewportH = constraints.maxHeight.toFloat()

        val pinchModifier = if (view == CollectionView.Grid) {
            Modifier.pointerInput(viewportW, viewportH, topPadPx, horizPadPx, isArtist) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zooming = false
                    var cumulativeZoom = 1f
                    var crossedNotch = false
                    var inPlan: PinchPlan<T>? = null
                    var outPlan: PinchPlan<T>? = null
                    var currentDir = 0
                    var activePlan: PinchPlan<T>? = null

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 && (zooming || activePinchPlan == null)) {
                            if (!zooming) {
                                zooming = true
                                currentOnPinchActive(true)
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val cx = if (centroid == Offset.Unspecified) viewportW * 0.5f else centroid.x
                                val cy = if (centroid == Offset.Unspecified) viewportH * 0.42f else centroid.y

                                // Snapshot exact Box-relative screen top of every currently visible GridRow
                                // (LazyListItemInfo.offset is relative to content start, i.e. viewportStartOffset = -beforeContentPadding)
                                val measured = HashMap<Pair<Int, Int>, Float>()
                                val contentStartY = -listState.layoutInfo.viewportStartOffset.toFloat()
                                val curEntries = buildWallEntries(currentGroups, CollectionView.Grid, currentCols).first
                                for (info in listState.layoutInfo.visibleItemsInfo) {
                                    val e = curEntries.getOrNull(info.index) as? WallEntry.GridRow ?: continue
                                    measured[e.groupIndex to e.rowIndex] = contentStartY + info.offset.toFloat()
                                }
                                val c0 = currentCols
                                inPlan = if (c0 < 4) {
                                    buildPinchPlan(
                                        groups = currentGroups,
                                        fromCols = c0,
                                        toCols = c0 + 1,
                                        viewportWidthPx = viewportW,
                                        viewportHeightPx = viewportH,
                                        topContentPaddingPx = topPadPx,
                                        horizontalPaddingPx = horizPadPx,
                                        density = density.density,
                                        isArtist = isArtist,
                                        measuredRowTops = measured,
                                        centroidX = cx,
                                        centroidY = cy,
                                        itemKey = itemKey,
                                    )
                                } else null
                                outPlan = if (c0 > 2) {
                                    buildPinchPlan(
                                        groups = currentGroups,
                                        fromCols = c0,
                                        toCols = c0 - 1,
                                        viewportWidthPx = viewportW,
                                        viewportHeightPx = viewportH,
                                        topContentPaddingPx = topPadPx,
                                        horizontalPaddingPx = horizPadPx,
                                        density = density.density,
                                        isArtist = isArtist,
                                        measuredRowTops = measured,
                                        centroidX = cx,
                                        centroidY = cy,
                                        itemKey = itemKey,
                                    )
                                } else null
                            }

                            val z = event.calculateZoom()
                            if (z != 1f) {
                                cumulativeZoom = (cumulativeZoom * z).coerceIn(0.48f, 2.05f)
                                val dir = if (cumulativeZoom < 1f) 1 else -1
                                val chosen = if (dir > 0) inPlan else outPlan
                                if (dir != currentDir) {
                                    currentDir = dir
                                    crossedNotch = false
                                    activePlan = chosen
                                    activePinchPlan = chosen
                                }
                                if (chosen != null) {
                                    pinchBoundaryScale = 1f
                                    val wA = wallGridMetrics(chosen.fromCols, viewportW, horizPadPx, density.density, isArtist).tileSizePx
                                    val wB = wallGridMetrics(chosen.toCols, viewportW, horizPadPx, density.density, isArtist).tileSizePx
                                    val ratio = wB / wA
                                    val rawP = if (abs(1f - ratio) > 0.001f) (1f - cumulativeZoom) / (1f - ratio) else 0f
                                    val p = when {
                                        rawP < 0f -> -rubberBand(-rawP, 1f, 0.22f)
                                        rawP > 1f -> 1f + rubberBand(rawP - 1f, 1f, 0.22f)
                                        else -> rawP
                                    }
                                    scope.launch { pinchProgress.snapTo(p) }
                                    val notch = p >= 0.45f
                                    if (notch != crossedNotch) {
                                        crossedNotch = notch
                                        if (notch) haptics.perform(HapticPattern.Notch, fromUser = true)
                                    }
                                } else {
                                    // At boundary (already 2 or 4 cols): subtle in-place rubber give
                                    activePinchPlan = null
                                    val over = (cumulativeZoom - 1f).coerceIn(-0.4f, 0.4f)
                                    pinchBoundaryScale = 1f + over * 0.12f
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } else if (zooming) {
                            val plan = activePlan
                            val pNow = pinchProgress.value
                            if (plan != null && pNow >= 0.38f) {
                                haptics.perform(HapticPattern.Detent, fromUser = true)
                                // Trigger new column count immediately so LazyColumn recomposes behind the morph stage,
                                // then align scroll once the new entries are laid out and the settle spring lands at 1f
                                currentOnColsChange(plan.toCols)
                                scope.launch {
                                    if (reduced) {
                                        pinchProgress.snapTo(1f)
                                    } else {
                                        pinchProgress.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 310f))
                                    }
                                    listState.scrollToItem(plan.commitTarget.entryIndex, plan.commitTarget.scrollOffsetPx)
                                    withFrameNanos { }
                                    activePinchPlan = null
                                    pinchProgress.snapTo(0f)
                                    pinchBoundaryScale = 1f
                                    currentOnPinchActive(false)
                                }
                            } else if (plan != null) {
                                scope.launch {
                                    if (reduced) {
                                        pinchProgress.snapTo(0f)
                                    } else {
                                        pinchProgress.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 380f))
                                    }
                                    activePinchPlan = null
                                    pinchBoundaryScale = 1f
                                    currentOnPinchActive(false)
                                }
                            } else {
                                pinchBoundaryScale = 1f
                                activePinchPlan = null
                                currentOnPinchActive(false)
                            }
                            break
                        } else if (pressed == 0) {
                            break
                        }
                    }
                }
            }
        } else Modifier

        val isMosaic = view == CollectionView.Grid && cols == 4
        val padH = if (isMosaic) 2.dp else horizontalPadding
        val colGap = when {
            view == CollectionView.Rows -> 0.dp
            cols == 4 -> 2.dp
            cols == 3 -> 10.dp
            else -> 14.dp
        }
        val rowGap = when {
            view == CollectionView.Rows -> 10.dp
            cols == 4 -> 2.dp
            cols == 3 -> 16.dp
            else -> 20.dp
        }

        val pinchStageActive = activePinchPlan != null

        Box(
            Modifier
                .fillMaxSize()
                .pullToSearch(pullState)
                .then(pinchModifier)
        ) {
            if (!loaded) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(top = topContentPadding + 12.dp, start = horizontalPadding, end = horizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    repeat(3) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Skel(Modifier.weight(1f).aspectRatio(0.82f), 10.dp)
                            Skel(Modifier.weight(1f).aspectRatio(0.82f), 10.dp)
                        }
                    }
                }
            } else if (entries.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().padding(top = topContentPadding + 40.dp, start = 32.dp, end = 32.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(emptyTitle, style = MusixTheme.text.lead.copy(color = c.text))
                        Empty(emptyBody)
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (pinchStageActive) 0f else wallTransitionAlpha()
                            val s = pinchBoundaryScale * wallTransitionScale()
                            scaleX = s
                            scaleY = s
                            translationY = pullState.visualPx + wallTransitionOffsetY()
                        },
                    contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding),
                    verticalArrangement = Arrangement.spacedBy(rowGap),
                ) {
                    itemsIndexed(
                        items = entries,
                        key = { _, e ->
                            when (e) {
                                is WallEntry.Heading -> "h_${e.group.key}"
                                is WallEntry.GridRow -> "r_${e.groupIndex}_${e.rowIndex}_${e.cols}_${itemKey(e.items.first())}"
                                is WallEntry.LineItem -> "l_${e.groupIndex}_${itemKey(e.item)}"
                            }
                        },
                    ) { entryIdx, entry ->
                        when (entry) {
                            is WallEntry.Heading -> {
                                GroupHeadingRow(
                                    group = entry.group,
                                    first = entry.first,
                                    horizontalPadding = horizontalPadding,
                                    highlighted = highlightedGroupKey == entry.group.key,
                                )
                            }
                            is WallEntry.GridRow -> {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = padH),
                                    horizontalArrangement = Arrangement.spacedBy(colGap),
                                ) {
                                    entry.items.forEachIndexed { colIdx, item ->
                                        val waveMs = ((colIdx * 42) + ((entry.rowIndex % 5) * 30)).coerceAtMost(220)
                                        tileContent(item, entry.cols, waveMs, { 1f }, Modifier.weight(1f))
                                    }
                                    repeat(entry.cols - entry.items.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            is WallEntry.LineItem -> {
                                val waveMs = ((entryIdx % 6) * 28).coerceAtMost(160)
                                Box(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding)) {
                                    rowContent(entry.item, waveMs)
                                }
                            }
                        }
                    }
                }
            }

            // GPU-only Apple-Photos-style pinch morph stage (zero per-frame recomposition!)
            activePinchPlan?.let { plan ->
                PinchTransitionStage(
                    plan = plan,
                    progress = { pinchProgress.value },
                    tileContent = tileContent,
                )
            }

            // Spotlight-style Pull-to-Search pocket nested cleanly in the rubber-band gap above the wall
            val pullPxNow = pullState.visualPx
            if (pullPxNow > 3f) {
                PullToSearchPocket(
                    pullPx = pullPxNow,
                    thresholdPx = pullState.thresholdPx,
                    armed = pullState.armed,
                    topOffset = topContentPadding,
                )
            }
        }
    }
}

@Composable
private fun <T> PinchTransitionStage(
    plan: PinchPlan<T>,
    progress: () -> Float,
    tileContent: @Composable (T, Int, Int, () -> Float, Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val renderCols = plan.fromCols
    val fadeTitlesOut = plan.toCols == 4 && plan.fromCols != 4
    Box(Modifier.fillMaxSize().clipToBounds()) {
        for (tile in plan.tiles) {
            val wDp = with(density) { tile.rectA.width.toDp() }
            Box(
                Modifier
                    .width(wDp)
                    .graphicsLayer {
                        val pRaw = progress()
                        val p = pRaw.coerceIn(0f, 1f)
                        val over = pRaw - p
                        val elastic = 1f - (abs(over) * 0.32f).coerceAtMost(0.10f)
                        val aw = tile.rectA.width
                        val bw = tile.rectB.width
                        val targetW = aw + (bw - aw) * p
                        val curW = targetW * elastic
                        val off = (targetW - curW) * 0.5f
                        val ax = tile.rectA.left
                        val ay = tile.rectA.top
                        val bx = tile.rectB.left
                        val by = tile.rectB.top
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = ax + (bx - ax) * p + off
                        translationY = ay + (by - ay) * p + off
                        val s = (curW / aw).coerceAtLeast(0.05f)
                        scaleX = s
                        scaleY = s
                    }
            ) {
                tileContent(
                    tile.item,
                    renderCols,
                    0,
                    { if (fadeTitlesOut) (1f - progress().coerceIn(0f, 1f) * 1.7f).coerceIn(0f, 1f) else 1f },
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PullToSearchPocket(
    pullPx: Float,
    thresholdPx: Float,
    armed: Boolean,
    topOffset: Dp,
) {
    val c = MusixTheme.colors
    val density = LocalDensity.current
    val t = (pullPx / thresholdPx).coerceIn(0f, 1.35f)
    val clamped = t.coerceIn(0f, 1f)
    val pocketHeightDp = with(density) { pullPx.toDp() }
    val armedBg by animateColorAsState(
        targetValue = if (armed) c.text else Color.Transparent,
        animationSpec = tween(160),
        label = "pull_bg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (armed) c.bg else c.text,
        animationSpec = tween(160),
        label = "pull_ink",
    )

    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = topOffset)
            .height(pocketHeightDp.coerceAtLeast(1.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val showAlpha = ((t - 0.12f) / 0.35f).coerceIn(0f, 1f)
        val labelAlpha = ((t - 0.38f) / 0.42f).coerceIn(0f, 1f)
        val scale = if (armed) 1.04f else 0.78f + 0.22f * clamped
        Row(
            Modifier
                .graphicsLayer {
                    alpha = showAlpha
                    scaleX = scale
                    scaleY = scale
                }
                .then(
                    if (armed) {
                        Modifier.clip(RoundedCornerShape(999.dp)).background(armedBg)
                    } else {
                        Modifier.liquidGlass(RoundedCornerShape(999.dp), GlassTone.Label, shadow = false)
                    }
                )
                .padding(horizontal = if (labelAlpha > 0.05f) 14.dp else 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                if (!armed) {
                    Canvas(Modifier.fillMaxSize()) {
                        val sw = 1.6.dp.toPx()
                        drawArc(
                            color = c.text.copy(alpha = 0.16f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(sw),
                        )
                        drawArc(
                            color = c.accent,
                            startAngle = -90f,
                            sweepAngle = 360f * clamped,
                            useCenter = false,
                            style = Stroke(sw, cap = StrokeCap.Round),
                        )
                    }
                }
                Icon(MusixIcons.Search, null, Modifier.size(12.dp), tint = iconTint)
            }
            if (labelAlpha > 0.05f) {
                Text(
                    if (armed) "Отпустить — поиск" else "Поиск",
                    Modifier.graphicsLayer { alpha = labelAlpha },
                    style = MusixTheme.text.label.copy(
                        fontSize = 12.5.sp,
                        fontWeight = if (armed) FontWeight.SemiBold else FontWeight.Medium,
                        color = iconTint,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun <T> GroupHeadingRow(
    group: LibraryGroup<T>,
    first: Boolean,
    horizontalPadding: Dp,
    highlighted: Boolean = false,
) {
    val c = MusixTheme.colors
    val titleColor by animateColorAsState(
        targetValue = if (highlighted) c.accent else c.text,
        animationSpec = tween(if (highlighted) 180 else 480),
        label = "gh_color",
    )
    val dividerColor by animateColorAsState(
        targetValue = if (highlighted) c.accent.copy(alpha = 0.55f) else c.border,
        animationSpec = tween(if (highlighted) 180 else 480),
        label = "gh_div",
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding)) {
        if (!first) {
            HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 10.dp), color = dividerColor)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = if (first) 2.dp else 0.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val flag = countryFlag(group.countryCode)
            if (flag.isNotEmpty()) {
                Text(flag, fontSize = 14.sp)
            }
            Text(
                group.name,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = titleColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val meta = listOfNotNull(group.sub, "${group.items.size}").joinToString(" · ")
            Text(
                meta,
                style = MusixTheme.text.number.copy(fontSize = 12.sp, color = c.textSubtle),
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun AlbumWallTile(
    album: AlbumCard,
    cols: Int,
    sealed: Boolean,
    peeling: Boolean,
    waveDelayMs: Int = 0,
    titleAlpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
    onPeelOpen: () -> Unit,
    onClick: () -> Unit,
) {
    val c = MusixTheme.colors
    val radius = when (cols) {
        4 -> 2.dp
        3 -> 6.dp
        else -> 8.dp
    }
    val titleSize = if (cols == 2) 15.sp else 13.sp
    val subSize = if (cols == 2) 13.sp else 11.5.sp
    Column(modifier.pressable(role = Press.Card, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(radius))
                .flightSpot(FlightKey.albumCover(album.id), radius = radius),
        ) {
            Cover(
                image = album.image,
                title = album.title,
                artist = album.artist.orEmpty(),
                modifier = Modifier.fillMaxSize(),
                size = null,
                radius = radius,
                shadow = cols != 4,
                develop = true,
                waveDelayMs = waveDelayMs,
            )
            if (sealed || peeling) {
                ShrinkFilmOverlay(
                    peeling = peeling,
                    showSticker = cols != 4,
                    onOpenReady = onPeelOpen,
                )
            }
        }
        if (cols != 4) {
            Column(Modifier.graphicsLayer { alpha = titleAlpha() }) {
                Text(
                    album.title,
                    Modifier
                        .padding(top = if (cols == 2) 8.dp else 6.dp)
                        .flightSpot(FlightKey.albumTitle(album.id), FlightKind.Word, text = titleSize),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.body.copy(
                        fontSize = titleSize,
                        lineHeight = 1.22.em,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.012).em,
                        color = c.text,
                    ),
                )
                Text(
                    listOfNotNull(album.artist, album.year?.toString()).joinToString(" · "),
                    Modifier.padding(top = 2.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = subSize, color = c.textSubtle),
                )
            }
        }
    }
}

@Composable
internal fun AlbumWallRow(album: AlbumCard, sealed: Boolean, waveDelayMs: Int = 0, onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().pressable(role = Press.Row, onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).flightSpot(FlightKey.albumCover(album.id), radius = 8.dp)) {
            Cover(album.image, album.title, album.artist.orEmpty(), size = 52.dp, radius = 8.dp, shadow = false, develop = true, waveDelayMs = waveDelayMs)
            if (sealed) {
                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.14f)))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                album.title,
                Modifier.flightSpot(FlightKey.albumTitle(album.id), FlightKind.Word, text = 15.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text),
            )
            Text(
                listOfNotNull(album.artist, album.year?.toString(), "${album.tracks} тр").joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, color = c.textSubtle),
            )
        }
        if (sealed) {
            Text(
                "не слушал",
                Modifier.clip(RoundedCornerShape(4.dp)).background(c.plate).padding(horizontal = 6.dp, vertical = 3.dp),
                style = MusixTheme.text.cap.copy(fontSize = 9.5.sp, color = c.textMuted),
            )
        }
    }
}

@Composable
internal fun ArtistWallTile(
    artist: ArtistCard,
    cols: Int,
    waveDelayMs: Int = 0,
    titleAlpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = MusixTheme.colors
    val titleSize = if (cols == 2) 15.sp else 13.sp
    val subSize = if (cols == 2) 13.sp else 11.5.sp
    Column(
        modifier.pressable(role = Press.Card, onClick = onClick),
        horizontalAlignment = if (cols == 4) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        val shape = if (cols == 4) RoundedCornerShape(2.dp) else CircleShape
        val radius = if (cols == 4) 2.dp else 999.dp
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape),
        ) {
            Cover(
                image = artist.image,
                title = artist.name,
                artist = "",
                modifier = Modifier.fillMaxSize(),
                size = null,
                radius = radius,
                shadow = cols != 4,
                develop = true,
                waveDelayMs = waveDelayMs,
            )
        }
        if (cols != 4) {
            Column(
                Modifier.graphicsLayer { alpha = titleAlpha() },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    artist.name,
                    Modifier.padding(top = if (cols == 2) 8.dp else 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.body.copy(
                        fontSize = titleSize,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text,
                    ),
                )
                Text(
                    "${artist.tracks} ${pluralRu(artist.tracks, "песня", "песни", "песен")}",
                    Modifier.padding(top = 2.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = subSize, color = c.textSubtle),
                )
            }
        }
    }
}

@Composable
internal fun ArtistWallRow(artist: ArtistCard, waveDelayMs: Int = 0, onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().pressable(role = Press.Row, onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp).clip(CircleShape)) {
            Cover(artist.image, artist.name, "", size = 50.dp, radius = 25.dp, shadow = false, develop = true, waveDelayMs = waveDelayMs)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                artist.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text),
            )
            val sub = buildList {
                add("${artist.tracks} ${pluralRu(artist.tracks, "песня", "песни", "песен")}")
                if (artist.albums > 0) add("${artist.albums} ${pluralRu(artist.albums, "альбом", "альбома", "альбомов")}")
                if (!artist.countryCode.isNullOrBlank()) add(countryName(artist.countryCode))
            }.joinToString(" · ")
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, color = c.textSubtle))
        }
    }
}

private const val PULL_RUBBER_C = 0.82f

/** Pure function exposed for unit tests: maps raw downward finger drag (px) to visual pocket height (px). */
internal fun pullToSearchVisualPx(rawPullPx: Float, maxVisualPx: Float): Float =
    if (rawPullPx <= 0f) 0f else rubberBand(rawPullPx, maxVisualPx, c = PULL_RUBBER_C)

internal class PullToSearchState(
    val thresholdPx: Float,
    val maxPx: Float,
    val isAtTop: () -> Boolean,
    private val onTrigger: () -> Unit,
    private val onArmHaptic: () -> Unit,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    private val visual = Animatable(0f)
    var rawPullPx by mutableFloatStateOf(0f)
        private set
    var armed by mutableStateOf(false)
        private set
    var eligible by mutableStateOf(false)

    val visualPx: Float get() = visual.value

    private fun updateRaw(nextRaw: Float, allowHaptic: Boolean) {
        rawPullPx = nextRaw
        val v = pullToSearchVisualPx(nextRaw, maxPx)
        scope.launch { visual.snapTo(v) }
        val armedNow = v >= thresholdPx
        if (allowHaptic && armedNow && !armed) {
            onArmHaptic()
        }
        armed = armedNow
    }

    fun settleOrTrigger() {
        if (rawPullPx <= 0f && visual.value <= 0.5f) {
            eligible = false
            return
        }
        val trigger = armed
        rawPullPx = 0f
        armed = false
        eligible = false
        if (trigger) {
            onTrigger()
        }
        scope.launch {
            visual.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 420f))
        }
    }

    val nestedScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && rawPullPx > 0f && available.y < 0f) {
                val nextRaw = (rawPullPx + available.y).coerceAtLeast(0f)
                val consumedY = nextRaw - rawPullPx
                updateRaw(nextRaw, allowHaptic = false)
                return Offset(0f, consumedY)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && eligible && available.y > 0f && isAtTop()) {
                val nextRaw = (rawPullPx + available.y).coerceAtMost(maxPx * 6f)
                updateRaw(nextRaw, allowHaptic = true)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            settleOrTrigger()
            return Velocity.Zero
        }
    }
}

@Composable
internal fun rememberPullToSearchState(
    isAtTop: () -> Boolean,
    onTrigger: () -> Unit,
): PullToSearchState {
    val density = LocalDensity.current
    val haptics = LocalMusixHaptics.current
    val scope = rememberCoroutineScope()
    val currentAtTop by rememberUpdatedState(isAtTop)
    val currentOnTrigger by rememberUpdatedState(onTrigger)
    val thresholdPx = with(density) { 52.dp.toPx() }
    val maxPx = with(density) { 140.dp.toPx() }
    return remember(thresholdPx, maxPx, scope, haptics) {
        PullToSearchState(
            thresholdPx = thresholdPx,
            maxPx = maxPx,
            isAtTop = { currentAtTop() },
            onTrigger = { currentOnTrigger() },
            onArmHaptic = { haptics.perform(HapticPattern.Pull, fromUser = true) },
            scope = scope,
        )
    }
}

internal fun Modifier.pullToSearch(state: PullToSearchState): Modifier = this
    .pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.eligible = state.isAtTop()
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Final)
                if (ev.changes.none { it.pressed }) {
                    if (state.rawPullPx > 0f || state.visualPx > 0.5f) {
                        state.settleOrTrigger()
                    } else {
                        state.eligible = false
                    }
                    break
                }
            }
        }
    }
    .nestedScroll(state.nestedScroll)

@Composable
internal fun PullToSearchContainer(
    isAtTop: () -> Boolean,
    topOffset: Dp,
    onPullSearch: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (pullOffsetPx: () -> Float) -> Unit,
) {
    val pullState = rememberPullToSearchState(isAtTop = isAtTop, onTrigger = onPullSearch)
    Box(modifier.fillMaxSize().pullToSearch(pullState)) {
        content { pullState.visualPx }
        val pullPxNow = pullState.visualPx
        if (pullPxNow > 3f) {
            PullToSearchPocket(
                pullPx = pullPxNow,
                thresholdPx = pullState.thresholdPx,
                armed = pullState.armed,
                topOffset = topOffset,
            )
        }
    }
}
