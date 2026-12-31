package ru.musixai.app.feature.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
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
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import kotlin.math.abs

/** Flattened row model so LazyColumn handles grouped 2/3/4-column grids and rows cleanly with exact group jump indices. */
internal sealed interface WallEntry<out T> {
    data class Heading<T>(val groupIndex: Int, val group: LibraryGroup<T>) : WallEntry<T>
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
        // the first group's name is the wall's own heading (WallLine)
        if (showHeadings && gi > 0) {
            entries.add(WallEntry.Heading(gi, g))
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
internal fun <T> CollectionWall(
    groups: List<LibraryGroup<T>>,
    view: CollectionView,
    cols: Int,
    loaded: Boolean,
    emptyTitle: String,
    emptyBody: String,
    frame: WallFrame,
    lineStop: Dp,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    horizontalPadding: Dp,
    isArtist: Boolean = false,
    wallTransitionAlpha: () -> Float = { 1f },
    wallTransitionOffsetY: () -> Float = { 0f },
    wallTransitionScale: () -> Float = { 1f },
    onColsChange: (Int) -> Unit,
    onActiveGroupChange: (Int) -> Unit,
    onPinchActive: (Boolean) -> Unit,
    itemKey: (T) -> String,
    head: @Composable () -> Unit,
    tileContent: @Composable (T, Int, Int, () -> Float, Modifier) -> Unit,
    rowContent: @Composable (T, Int) -> Unit,
) {
    val listState = frame.list
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()

    val currentGroups by rememberUpdatedState(groups)
    val currentCols by rememberUpdatedState(cols)
    val currentOnColsChange by rememberUpdatedState(onColsChange)
    val currentOnPinchActive by rememberUpdatedState(onPinchActive)

    val (entries, _) = remember(groups, view, cols) { buildWallEntries(groups, view, cols) }

    val topPadPx = with(density) { topContentPadding.toPx() }
    val stopPx = with(density) { lineStop.toPx() }
    val linePx = with(density) { WallLineHeight.toPx() }

    // the group whose rows are under the wall's heading: it takes the next name as that name goes under it
    val activeGroup by remember(entries, topPadPx, stopPx) {
        derivedStateOf {
            val at = stopPx + linePx * 0.5f
            val under = listState.layoutInfo.visibleItemsInfo.lastOrNull { it.index > 0 && topPadPx + it.offset <= at }
            when (val e = under?.let { entries.getOrNull(it.index - 1) }) {
                is WallEntry.Heading -> e.groupIndex
                is WallEntry.GridRow -> e.groupIndex
                is WallEntry.LineItem -> e.groupIndex
                null -> 0
            }
        }
    }
    LaunchedEffect(activeGroup) { onActiveGroupChange(activeGroup) }

    // Apple-Photos-style per-tile pinch morph (2 <-> 3 <-> 4 columns)
    var activePinchPlan by remember { mutableStateOf<PinchPlan<T>?>(null) }
    val pinchProgress = remember { Animatable(0f) }
    var pinchBoundaryScale by remember { mutableFloatStateOf(1f) }
    val horizPadPx = with(density) { horizontalPadding.toPx() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportW = constraints.maxWidth.toFloat()
        val viewportH = constraints.maxHeight.toFloat()

        val pinchModifier = if (view == CollectionView.Grid) {
            Modifier.pointerInput(viewportW, viewportH, topPadPx, stopPx, horizPadPx, isArtist) {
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
                                    val e = curEntries.getOrNull(info.index - 1) as? WallEntry.GridRow ?: continue
                                    measured[e.groupIndex to e.rowIndex] = contentStartY + info.offset.toFloat()
                                }
                                val c0 = currentCols
                                val headShown = listState.layoutInfo.visibleItemsInfo.any { it.index == 0 }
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
                                        headPx = frame.head.toFloat(),
                                        headShown = headShown,
                                        lineBottomPx = stopPx + linePx,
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
                                        headPx = frame.head.toFloat(),
                                        headShown = headShown,
                                        lineBottomPx = stopPx + linePx,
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
        // what stands over the rows travels with them while they morph
        LaunchedEffect(Unit) {
            snapshotFlow { (activePinchPlan?.headShiftPx ?: 0f) * pinchProgress.value }.collect { frame.shift = it }
        }

        Box(
            Modifier
                .fillMaxSize()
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
                            alpha = wallTransitionAlpha()
                            val s = pinchBoundaryScale * wallTransitionScale()
                            scaleX = s
                            scaleY = s
                            translationY = wallTransitionOffsetY()
                        },
                    contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding),
                    verticalArrangement = Arrangement.spacedBy(rowGap),
                ) {
                    item(key = "head") {
                        Box(
                            Modifier.fillMaxWidth()
                                .onSizeChanged { frame.head = it.height }
                                .graphicsLayer { translationY = (activePinchPlan?.headShiftPx ?: 0f) * pinchProgress.value },
                        ) { head() }
                    }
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
                                    horizontalPadding = horizontalPadding,
                                    modifier = Modifier.graphicsLayer {
                                        // it goes out as it runs under the wall's heading, which takes its name
                                        val at = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == entryIdx + 1 }
                                        val y = if (at == null) Float.MAX_VALUE else topPadPx + at.offset
                                        alpha = if (pinchStageActive) 0f else ((y - stopPx - linePx * 0.25f) / (linePx * 0.6f)).coerceIn(0f, 1f)
                                    },
                                )
                            }
                            is WallEntry.GridRow -> {
                                Row(
                                    Modifier.fillMaxWidth().graphicsLayer { alpha = if (pinchStageActive) 0f else 1f }.padding(horizontal = padH),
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
private fun <T> GroupHeadingRow(group: LibraryGroup<T>, horizontalPadding: Dp, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = horizontalPadding)) {
        HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 10.dp), color = c.border)
        Row(
            Modifier.fillMaxWidth().padding(bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val flag = countryFlag(group.countryCode)
            if (flag.isNotEmpty()) {
                Text(flag, fontSize = 14.sp)
            }
            Text(
                group.name,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text),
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
