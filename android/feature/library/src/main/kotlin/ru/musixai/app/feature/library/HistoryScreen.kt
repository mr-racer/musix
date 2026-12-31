package ru.musixai.app.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.HistoryRepository
import ru.musixai.app.core.designsystem.LocalBottomChromeHeight
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.ScreenState
import ru.musixai.app.core.designsystem.content.Skel
import ru.musixai.app.core.designsystem.content.StateHost
import ru.musixai.app.core.designsystem.content.TrackRow
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.coverAccent
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.HeadButton
import ru.musixai.app.core.designsystem.surface.HeadHeight
import ru.musixai.app.core.designsystem.surface.LocalToasts
import ru.musixai.app.core.designsystem.surface.Morph
import ru.musixai.app.core.designsystem.surface.MorphFrom
import ru.musixai.app.core.designsystem.surface.MorphMenu
import ru.musixai.app.core.designsystem.surface.ProvideGlassSource
import ru.musixai.app.core.designsystem.surface.ScrollHead
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.glassSource
import ru.musixai.app.core.designsystem.surface.rememberGlassSource
import ru.musixai.app.core.designsystem.surface.rememberMorph
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.HistoryDay
import ru.musixai.app.core.model.HistoryPage
import ru.musixai.app.core.model.Sitting
import ru.musixai.app.core.player.PlayerController
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@Immutable
internal data class HistoryUi(
    val page: HistoryPage? = null,
    val failed: Boolean = false,
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false,
    val playingId: String? = null,
    val playing: Boolean = false,
)

private data class HistoryLocal(
    val older: List<HistoryPage> = emptyList(),
    val failed: Boolean = false,
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(private val history: HistoryRepository, private val player: PlayerController) : ViewModel() {
    private val local = MutableStateFlow(HistoryLocal())
    private val now = player.state.map { it.trackId to it.isPlaying }.distinctUntilChanged()

    internal val ui: StateFlow<HistoryUi> = combine(history.newest, local, now) { newest, l, (id, playing) ->
        HistoryUi(joinPages(newest, l.older), l.failed, l.loadingMore, l.moreFailed, id, playing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUi())

    init { refresh() }

    fun refresh() {
        local.update { it.copy(failed = false) }
        viewModelScope.launch { attempt({ history.refresh() }) { local.update { it.copy(failed = true) } } }
    }

    /** The next page, as the list comes near its end. */
    fun more() {
        val next = ui.value.page?.next ?: return
        if (local.value.loadingMore) return
        local.update { it.copy(loadingMore = true, moreFailed = false) }
        viewModelScope.launch {
            attempt({ val p = history.before(next); local.update { it.copy(older = it.older + p, loadingMore = false) } }) {
                local.update { it.copy(loadingMore = false, moreFailed = true) }
            }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit, failed: () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { failed() }
    }

    /** The same sitting once more, from [trackId] or from its first song. */
    fun play(sitting: Sitting, trackId: String? = null) {
        val ids = sitting.playOrder()
        player.playTracks(ids, trackId?.let(ids::indexOf)?.coerceAtLeast(0) ?: 0, "queue")
    }
}

@Composable
fun HistoryRoute(onBack: () -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    HistoryScreen(ui, onBack, vm::refresh, vm::more, vm::play)
}

private val DayNameSize = 34.sp

/**
 * «История» (the library, 2026-12-26): days, in them sittings — from the first song to half an hour of
 * quiet — and in each the last five songs, the rest on demand. Air instead of lines and frames. Scrolled,
 * the day goes into a glass capsule beside the back button; a tap on it lists the days.
 */
@Composable
internal fun HistoryScreen(
    ui: HistoryUi,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onMore: () -> Unit,
    onPlay: (Sitting, String?) -> Unit,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    list: LazyListState = rememberLazyListState(),
) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val src = rememberGlassSource()
    val page = ui.page
    var open by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val lines = remember(page?.days, open) { historyLines(page?.days.orEmpty(), open.toSet()) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp + HeadHeight
    val headPx = with(density) { top.toPx() }
    val shownPx = with(density) { 40.dp.toPx() }

    // the day under the head
    val day by remember(lines, headPx) {
        derivedStateOf {
            val info = list.layoutInfo
            val at = info.visibleItemsInfo.lastOrNull { it.offset - info.viewportStartOffset <= headPx }?.index ?: list.firstVisibleItemIndex
            lines.getOrNull(at)?.day ?: 0
        }
    }
    val scrolled by remember(shownPx) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > shownPx } }
    LaunchedEffect(list, lines.size) {
        snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= lines.size - 12 }.distinctUntilChanged().collect { if (it && lines.isNotEmpty()) onMore() }
    }

    var daysOpen by remember { mutableStateOf(false) }
    val capsule = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val morph = rememberMorph(daysOpen, reduced)

    val current = page?.days?.getOrNull(day)
    val last = current?.sittings?.firstOrNull()?.tracks?.lastOrNull()
    val light by animateColorAsState(
        remember(last?.id, dark) { coverAccent(last?.let { page.cover(it) }?.palette, dark, c.accentLight) }, tween(700), label = "day_light",
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg)) {
        val pad = if (maxWidth < 380.dp) 16.dp else if (maxWidth > 436.dp) 24.dp else 20.dp
        Box(Modifier.fillMaxSize().glassSource(src).background(c.bg).drawBehind { glow(light.copy(alpha = if (dark) 0.26f else 0.14f), 0.32f, 0f, 1.05f, 420.dp.toPx()) }) {
            val state: ScreenState<HistoryPage> = when {
                page != null && page.days.isNotEmpty() -> ScreenState.Ready(page)
                page != null -> ScreenState.Empty("Здесь будет всё, что ты слушал")
                ui.failed -> ScreenState.Failed("История не загрузилась")
                else -> ScreenState.Loading
            }
            // a word instead of the days stands in the page, clear of the title (the list and its skeleton pad themselves)
            val words = state is ScreenState.Empty || state is ScreenState.Failed
            StateHost(state, Modifier.fillMaxSize().padding(top = if (words) top + 120.dp else 0.dp), onRetry = onRetry, loading = { HistorySkeleton(top, pad) }) { p ->
                LazyColumn(
                    Modifier.fillMaxSize(), state = list,
                    contentPadding = PaddingValues(top = top + 22.dp, bottom = maxOf(160.dp, LocalBottomChromeHeight.current + 36.dp)),
                ) {
                    items(lines, key = { it.key }, contentType = { it::class }) { line ->
                        val move = if (reduced) Modifier else Modifier.animateItem()
                        when (line) {
                            is HistoryLine.Day -> DayHeading(line, today, pad, move.graphicsLayer {
                                // the big name goes out as it comes under the capsule, which takes it over
                                val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == line.key }
                                val y = if (at == null) Float.MAX_VALUE else at.offset - list.layoutInfo.viewportStartOffset + (if (line.day > 0) 76.dp.toPx() else 0f)
                                alpha = ((y - headPx + 26.dp.toPx()) / 30.dp.toPx()).coerceIn(0f, 1f)
                            })
                            is HistoryLine.Head -> SittingHead(line, zone, pad, move) { onPlay(line.sitting, null) }
                            is HistoryLine.Song -> {
                                val t = line.song.track
                                TrackRow(
                                    title = t.title, number = "", duration = line.song.at?.let { clock(it, zone) }.orEmpty(),
                                    onClick = { onPlay(line.sitting, t.id) }, modifier = move.padding(horizontal = pad), sub = line.song.sub(),
                                    now = ui.playingId == t.id, playing = ui.playing, divider = false, roomy = true,
                                    art = { Cover(p.cover(t), t.album ?: t.title, t.artist, size = 52.dp, radius = 8.dp, shadow = false, develop = true) },
                                )
                            }
                            is HistoryLine.More -> MoreRow(line, p, pad, move) {
                                open = if (line.open) open - line.sitting.from else open + line.sitting.from
                            }
                        }
                    }
                    if (ui.moreFailed) item(key = "again") {
                        Text(
                            "Дальше не загрузилось. Повторить",
                            Modifier.padding(top = 32.dp).padding(horizontal = pad).heightIn(min = 48.dp).pressable(role = Press.Row, onClick = onMore),
                            style = MusixTheme.text.label.copy(fontSize = 14.5.sp, color = c.textMuted),
                        )
                    }
                }
            }
        }

        // «История» beside the button while the page stands at its top
        val titleAlpha by animateFloatAsState(if (scrolled) 0f else 1f, tween(if (reduced) 0 else 160), label = "history_title")
        Box(Modifier.statusBarsPadding().padding(start = 8.dp + HeadHeight + 10.dp, top = 8.dp).height(HeadHeight).graphicsLayer { alpha = titleAlpha }, contentAlignment = Alignment.CenterStart) {
            Text("История", style = MusixTheme.text.lead.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.026).em, color = c.text))
        }
        ScrollHead(scrolled && current != null, src, veil = c.bg, fill = false) {
            if (current != null) Row(
                Modifier.height(HeadHeight).onGloballyPositioned { capsule[0] = it }
                    .semantics { contentDescription = "${dayName(current.day, today)}, ${listenedRu(current.listenedMin)}. Выбрать день" }
                    .pressable(role = Press.Chip) { anchor = capsule[0]?.takeIf { it.isAttached }?.boundsInRoot(); daysOpen = true }
                    .padding(start = 10.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { DayFace(current, day, today, roll = !reduced, Modifier.graphicsLayer { alpha = morph.anchorAlpha }) }
        }
        HeadButton(MusixIcons.ChevronLeft, "Назад", onBack, source = src, onArt = false)

        ProvideGlassSource(src) {
            if (page != null && current != null) DayMenu(morph, anchor, page.days, day, today, { i ->
                scope.launch {
                    val at = lines.indexOfFirst { it is HistoryLine.Day && it.day == i }
                    // the capsule already has the day's name: the page stops at its first sitting
                    if (at >= 0) list.scrollToDay(if (i == 0) 0 else at + 1, reduced)
                }
            }) { daysOpen = false }
        }
    }
}

private suspend fun LazyListState.scrollToDay(item: Int, reduced: Boolean) {
    val near = kotlin.math.abs(item - firstVisibleItemIndex) <= 24
    if (reduced) { scrollToItem(item); return }
    // a far day: from a few rows before it, the last stretch is run
    if (!near) scrollToItem((item + if (item > firstVisibleItemIndex) -6 else 6).coerceAtLeast(0))
    animateScrollToItem(item)
}

@Composable
private fun DayHeading(line: HistoryLine.Day, today: LocalDate, pad: Dp, modifier: Modifier) {
    val c = MusixTheme.colors
    Column(modifier.fillMaxWidth().padding(start = pad, end = pad, top = if (line.day > 0) 76.dp else 0.dp)) {
        Text(dayName(line.date, today), maxLines = 1, style = MusixTheme.text.title.copy(fontSize = DayNameSize, color = c.text))
        Text(daySub(line.date, line.songs), Modifier.padding(top = 4.dp), maxLines = 1, style = MusixTheme.text.caption.copy(fontSize = 14.5.sp, color = c.textMuted))
    }
}

@Composable
private fun SittingHead(line: HistoryLine.Head, zone: ZoneId, pad: Dp, modifier: Modifier, onPlay: () -> Unit) {
    val c = MusixTheme.colors
    val toasts = LocalToasts.current
    val haptics = LocalMusixHaptics.current
    Row(
        modifier.fillMaxWidth().padding(start = pad, end = pad - 4.dp, top = if (line.first) 32.dp else 44.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(line.sitting.time(zone), maxLines = 1, style = MusixTheme.text.lead.copy(fontSize = 20.sp, letterSpacing = (-0.02).em, lineHeight = 1.2.em, fontFeatureSettings = "tnum", color = c.text))
            Text(line.sitting.sub(), Modifier.padding(top = 2.dp), maxLines = 1, style = MusixTheme.text.caption.copy(fontSize = 13.5.sp, color = c.textMuted))
        }
        RoundButton(MusixIcons.Play, "Играть этот заход с первой песни", onClick = {
            haptics.perform(HapticPattern.Press, fromUser = true)
            onPlay()
            toasts?.show("Играет тот же заход, с первой песни")
        })
    }
}

/** The songs folded away: how many, with the first of their covers. */
@Composable
private fun MoreRow(line: HistoryLine.More, page: HistoryPage, pad: Dp, modifier: Modifier, onToggle: () -> Unit) {
    val c = MusixTheme.colors
    val n = line.rest.size
    val turn by animateFloatAsState(if (line.open) 180f else 0f, tween(if (rememberReducedMotion()) 0 else 260), label = "more_turn")
    Row(
        modifier.fillMaxWidth().padding(horizontal = pad).heightIn(min = 60.dp).pressable(role = Press.Row, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!line.open) Box(Modifier.size(52.dp), contentAlignment = Alignment.CenterStart) {
            line.rest.take(3).asReversed().forEachIndexed { i, s ->
                val back = minOf(n, 3) - 1 - i
                Box(Modifier.zIndex(i.toFloat()).graphicsLayer { translationX = back * 8.dp.toPx(); rotationZ = back * 5f; val k = 1f - back * 0.08f; scaleX = k; scaleY = k }.border(1.5.dp, c.bg, RoundedCornerShape(7.dp)).padding(1.5.dp)) {
                    Cover(page.cover(s.track), s.track.album ?: s.track.title, s.track.artist, size = 33.dp, radius = 5.5.dp, shadow = false)
                }
            }
        }
        Text(if (line.open) "Свернуть" else "Ещё ${songsRu(n)}", Modifier.weight(1f), style = MusixTheme.text.label.copy(fontSize = 14.5.sp, color = c.textMuted))
        Icon(MusixIcons.ChevronDown, null, Modifier.size(18.dp).graphicsLayer { rotationZ = turn }, tint = c.textSubtle)
    }
}

/** The day in the capsule; a new one rolls in the way the page goes. */
@Composable
private fun DayFace(day: HistoryDay, index: Int, today: LocalDate, roll: Boolean, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val face: @Composable (HistoryDay) -> Unit = { d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(dayName(d.day, today), maxLines = 1, style = MusixTheme.text.lead.copy(fontSize = 16.sp, letterSpacing = (-0.016).em, color = c.text))
                Text(listenedRu(d.listenedMin), maxLines = 1, style = MusixTheme.text.number.copy(fontSize = 13.sp, color = glassInk(soft = true)))
            }
        }
        if (!roll) face(day)
        else AnimatedContent(
            index to day, contentKey = { it.second.day },
            transitionSpec = {
                val up = if (targetState.first >= initialState.first) 1 else -1
                (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 3 * up }) togetherWith fadeOut(tween(90))
            },
            contentAlignment = Alignment.CenterStart, label = "history_day",
        ) { face(it.second) }
        Icon(MusixIcons.ChevronDown, null, Modifier.size(16.dp), tint = glassInk(soft = true))
    }
}

@Composable
private fun DayMenu(morph: Morph, anchor: Rect?, days: List<HistoryDay>, active: Int, today: LocalDate, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val haptics = LocalMusixHaptics.current
    val shown = days.getOrNull(active) ?: return
    MorphMenu(
        morph, anchor, onClose, radiusFrom = 24.dp, scrim = 0.24f, glass = GlassTone.Deep, maxWidth = 268.dp,
        from = MorphFrom {
            Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) { DayFace(shown, active, today, roll = false) }
        },
    ) {
        val scroll = rememberScrollState()
        LaunchedEffect(Unit) { snapScroll(scroll, active, days.size) }
        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(scroll).padding(6.dp)) {
            days.forEachIndexed { i, d ->
                MenuLine(dayName(d.day, today), null, listenedRu(d.listenedMin), i == active) {
                    haptics.perform(HapticPattern.Group, fromUser = true); onClose(); onPick(i)
                }
            }
        }
    }
}

@Composable
private fun HistorySkeleton(top: Dp, pad: Dp) {
    Column(Modifier.fillMaxSize().padding(start = pad, end = pad, top = top + 22.dp)) {
        Skel(Modifier.size(170.dp, 36.dp), 10.dp)
        Skel(Modifier.padding(top = 10.dp).size(120.dp, 14.dp), 6.dp)
        Skel(Modifier.padding(top = 36.dp, bottom = 12.dp).size(130.dp, 22.dp), 7.dp)
        repeat(5) {
            Row(Modifier.height(66.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Skel(Modifier.size(52.dp), 8.dp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Skel(Modifier.size(150.dp, 14.dp), 6.dp)
                    Skel(Modifier.size(96.dp, 11.dp), 5.dp)
                }
            }
        }
    }
}
