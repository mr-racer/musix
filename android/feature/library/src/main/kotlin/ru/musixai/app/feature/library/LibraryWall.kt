package ru.musixai.app.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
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
import ru.musixai.app.core.designsystem.motion.FlightKey
import ru.musixai.app.core.designsystem.motion.FlightKind
import ru.musixai.app.core.designsystem.motion.flightSpot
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
    val rowState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex in groups.indices) {
            rowState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth().height(40.dp),
        contentPadding = PaddingValues(start = horizontalPadding, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(groups, key = { _, g -> g.key }) { i, g ->
            val on = i == activeIndex
            val bg = if (on) c.text else if (MusixTheme.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
            val fg = if (on) c.bg else c.textMuted
            Row(
                Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(bg)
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
                    style = MusixTheme.text.label.copy(fontSize = 13.sp, color = fg),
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
    onColsChange: (Int) -> Unit,
    onActiveGroupChange: (Int) -> Unit,
    onPullSearch: () -> Unit,
    onPinchActive: (Boolean) -> Unit,
    itemKey: (T) -> String,
    tileContent: @Composable (T, Int, Modifier) -> Unit,
    rowContent: @Composable (T) -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val (entries, _) = remember(groups, view, cols) { buildWallEntries(groups, view, cols) }

    // Track active group for chips & right-edge scrubber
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

    // Scrubber pill visibility while scrolling
    var showScrubber by remember { mutableStateOf(false) }
    var lastScrubGroup by remember { mutableIntStateOf(-1) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.distinctUntilChanged().collect { scrolling ->
            if (scrolling && groups.size > 1) {
                showScrubber = true
            } else {
                delay(700)
                showScrubber = false
            }
        }
    }
    LaunchedEffect(activeGroup, showScrubber) {
        if (showScrubber && lastScrubGroup >= 0 && activeGroup != lastScrubGroup) {
            val atEdge = activeGroup == 0 || activeGroup == groups.lastIndex
            haptics.perform(if (atEdge) HapticPattern.Edge else HapticPattern.Group, fromUser = true)
        }
        lastScrubGroup = activeGroup
    }

    // Pull-to-search overscroll at top of list
    val pullThresholdPx = with(density) { 68.dp.toPx() }
    var pullPx by remember { mutableFloatStateOf(0f) }
    var pullArmed by remember { mutableStateOf(false) }
    val nestedPull = remember(listState, pullThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && pullPx > 0f && available.y < 0f) {
                    val consume = minOf(pullPx, -available.y)
                    pullPx -= consume
                    pullArmed = pullPx >= pullThresholdPx
                    return Offset(0f, -consume)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f &&
                    listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                ) {
                    pullPx = (pullPx + available.y * 0.45f).coerceAtMost(pullThresholdPx * 1.6f)
                    val armedNow = pullPx >= pullThresholdPx
                    if (armedNow && !pullArmed) {
                        haptics.perform(HapticPattern.Pull, fromUser = true)
                    }
                    pullArmed = armedNow
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullPx > 0f) {
                    val trigger = pullArmed
                    pullPx = 0f
                    pullArmed = false
                    if (trigger) onPullSearch()
                }
                return Velocity.Zero
            }
        }
    }

    // Pinch-to-zoom (2 <-> 3 <-> 4 columns) without sideways drift
    val pinchScale = remember { Animatable(1f) }
    var pinchTargetCols by remember { mutableIntStateOf(cols) }
    val pinchModifier = if (view == CollectionView.Grid) {
        Modifier.pointerInput(cols) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var zooming = false
                var cumulativeZoom = 1f
                var crossedNotch = false
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.count { it.pressed }
                    if (pressed >= 2) {
                        if (!zooming) {
                            zooming = true
                            onPinchActive(true)
                        }
                        val z = event.calculateZoom()
                        if (z != 1f) {
                            cumulativeZoom = (cumulativeZoom * z).coerceIn(0.62f, 1.55f)
                            val wantCols = when {
                                cumulativeZoom < 1f -> (cols + 1).coerceAtMost(4)
                                cumulativeZoom > 1f -> (cols - 1).coerceAtLeast(2)
                                else -> cols
                            }
                            pinchTargetCols = wantCols
                            val canStep = wantCols != cols
                            val displayScale = if (canStep) {
                                1f + (cumulativeZoom - 1f) * 0.45f
                            } else {
                                1f + (cumulativeZoom - 1f) * 0.14f
                            }
                            scope.launch { pinchScale.snapTo(displayScale) }
                            val prog = abs(cumulativeZoom - 1f) / 0.28f
                            val notch = canStep && prog >= 0.45f
                            if (notch != crossedNotch) {
                                crossedNotch = notch
                                if (notch) haptics.perform(HapticPattern.Notch, fromUser = true)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } else if (zooming) {
                        val prog = abs(cumulativeZoom - 1f) / 0.28f
                        if (pinchTargetCols != cols && prog >= 0.40f) {
                            haptics.perform(HapticPattern.Detent, fromUser = true)
                            onColsChange(pinchTargetCols)
                        }
                        scope.launch {
                            pinchScale.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f))
                        }
                        onPinchActive(false)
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

    Box(Modifier.fillMaxSize().nestedScroll(nestedPull).then(pinchModifier)) {
        if (!loaded) {
            Column(
                Modifier.fillMaxSize().padding(top = topContentPadding + 12.dp, start = horizontalPadding, end = horizontalPadding),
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
            Box(Modifier.fillMaxSize().padding(top = topContentPadding + 40.dp, start = 32.dp, end = 32.dp), contentAlignment = Alignment.TopCenter) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(emptyTitle, style = MusixTheme.text.lead.copy(color = c.text))
                    Empty(emptyBody)
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val s = pinchScale.value
                    scaleX = s
                    scaleY = s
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
                ) { _, entry ->
                    when (entry) {
                        is WallEntry.Heading -> {
                            GroupHeadingRow(
                                group = entry.group,
                                first = entry.first,
                                horizontalPadding = horizontalPadding,
                            )
                        }
                        is WallEntry.GridRow -> {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = padH),
                                horizontalArrangement = Arrangement.spacedBy(colGap),
                            ) {
                                entry.items.forEach { item ->
                                    tileContent(item, entry.cols, Modifier.weight(1f))
                                }
                                repeat(entry.cols - entry.items.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        is WallEntry.LineItem -> {
                            Box(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding)) {
                                rowContent(entry.item)
                            }
                        }
                    }
                }
            }
        }

        // Pull-to-search indicator pill
        if (pullPx > 8f) {
            val t = (pullPx / pullThresholdPx).coerceIn(0f, 1.3f)
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topContentPadding - 8.dp)
                    .graphicsLayer {
                        alpha = ((t - 0.15f) / 0.5f).coerceIn(0f, 1f)
                        translationY = (t * 24.dp.toPx()) - 14.dp.toPx()
                        val s = 0.7f + 0.3f * t.coerceAtMost(1f)
                        scaleX = s; scaleY = s
                    }
                    .liquidGlass(RoundedCornerShape(999.dp), GlassTone.Label, shadow = false)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(MusixIcons.Search, null, Modifier.size(14.dp), tint = c.text)
                Text(
                    if (pullArmed) "Отпусти — поиск" else "Потяни — поиск",
                    style = MusixTheme.text.label.copy(fontSize = 12.5.sp, color = c.text),
                )
            }
        }

        // Right-edge group scrubber pill (shown only while scrolling)
        AnimatedVisibility(
            visible = showScrubber && groups.size > 1,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(260)),
        ) {
            val g = groups.getOrNull(activeGroup)
            if (g != null) {
                Row(
                    Modifier
                        .liquidGlass(RoundedCornerShape(999.dp), GlassTone.Label, shadow = false)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val flag = countryFlag(g.countryCode)
                    if (flag.isNotEmpty()) Text(flag, fontSize = 12.sp)
                    Text(g.name, style = MusixTheme.text.label.copy(fontSize = 12.sp, color = c.text), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun <T> GroupHeadingRow(
    group: LibraryGroup<T>,
    first: Boolean,
    horizontalPadding: Dp,
) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding)) {
        if (!first) {
            HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 10.dp), color = c.border)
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

@Composable
internal fun AlbumWallRow(album: AlbumCard, sealed: Boolean, onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().pressable(role = Press.Row, onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).flightSpot(FlightKey.albumCover(album.id), radius = 8.dp)) {
            Cover(album.image, album.title, album.artist.orEmpty(), size = 52.dp, radius = 8.dp, shadow = false)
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
            )
        }
        if (cols != 4) {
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

@Composable
internal fun ArtistWallRow(artist: ArtistCard, onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().pressable(role = Press.Row, onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp).clip(CircleShape)) {
            Cover(artist.image, artist.name, "", size = 50.dp, radius = 25.dp, shadow = false)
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
