package ru.musixai.app.feature.stats

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.musix.api.models.DayCount
import app.musix.api.models.ImageData
import app.musix.api.models.Share
import app.musix.api.models.StatsOut
import app.musix.api.models.YearCount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.StatsRepository
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.Empty
import ru.musixai.app.core.designsystem.content.Skel
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Palette
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

data class StatsUi(val stats: StatsOut? = null, val failed: Boolean = false)

@HiltViewModel
class StatsViewModel @Inject constructor(private val repo: StatsRepository) : ViewModel() {
    private val failed = MutableStateFlow(false)
    val ui: StateFlow<StatsUi> = combine(
        repo.stats.onStart<StatsOut?> { emit(null) },
        failed,
    ) { s, err -> StatsUi(stats = s, failed = err && s == null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUi())

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            failed.value = false
            runCatching { repo.refresh() }.onFailure { failed.value = true }
        }
    }
}

/**
 * Redesigned Statistics tab (2026-11-26 library-review / variant «А · Разворот»):
 * single-column layout without achievements, accented by the favourite song's cover colour,
 * with tactile scrubbing across calendar, hours, years landscape, and genres/countries bars.
 */
@Composable
fun StatsRoute(vm: StatsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val s = ui.stats
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark

    if (s == null) {
        if (ui.failed) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Не получилось загрузить статистику", style = MusixTheme.text.lead.copy(color = c.text))
                Empty("Проверь подключение к серверу и попробуй снова.")
                Pill("Повторить", onClick = vm::refresh)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Skel(Modifier.fillMaxWidth(0.55f).height(56.dp), 12.dp)
                Skel(Modifier.fillMaxWidth(0.4f).height(18.dp), 6.dp)
                Skel(Modifier.fillMaxWidth(0.92f).height(64.dp), 10.dp)
                Skel(Modifier.fillMaxWidth().height(130.dp), 14.dp)
                Skel(Modifier.fillMaxWidth().height(96.dp), 14.dp)
            }
        }
        return
    }

    if (s.listening.playedMs <= 0) {
        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Статистика появится после первых прослушиваний", style = MusixTheme.text.lead.copy(color = c.text))
            Empty("Включи что-нибудь — здесь соберётся время, дни, любимые и твой портрет слушателя.")
        }
        return
    }

    val imgOf: (String?) -> Image? = { id -> id?.let { s.images[it]?.toModel() } }
    val favColor = remember(s, dark) {
        val topCoverId = s.extra?.tracks?.firstOrNull()?.track?.coverImageId ?: s.listening.topTrack?.track?.coverImageId
        val pal = topCoverId?.let { s.images[it]?.palette }
        val hex = if (dark) pal?.accent?.dark ?: pal?.vibrant else pal?.accent?.light ?: pal?.vibrant
        val raw = hex?.let { runCatching { Color(AndroidColor.parseColor(it)) }.getOrNull() } ?: Color(0xFFE0B070)
        if (dark) raw else lerpColor(raw, Color.Black, 0.25f)
    }

    val hours = s.listening.playedMs / 3_600_000.0
    val totalPlays = s.rhythm.days.sumOf { it.count }.coerceAtLeast(1)
    val topArtistName = s.extra?.artists?.firstOrNull()?.artist?.name ?: s.listening.topArtist?.artist?.name ?: "любимый артист"
    val extra = s.extra

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        // 1. Hero: total listening hours + rotatable comparison phrase
        HeroSection(
            since = s.listening.since?.toLocalDate(),
            hours = hours,
            plays = totalPlays,
            topArtist = topArtistName,
            accent = favColor,
        )

        // 2. Listener portrait
        val portraitText = remember(s) { buildPortrait(s) }
        if (portraitText.isNotEmpty()) {
            SectionDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ПОРТРЕТ СЛУШАТЕЛЯ", style = MusixTheme.text.cap.copy(color = c.textSubtle))
                Text(portraitText, style = MusixTheme.text.reading.copy(color = c.text))
                Text(
                    "Собран из твоих прослушиваний.",
                    style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = c.textSubtle),
                )
            }
        }

        // 3. Calendar + Streaks
        if (s.rhythm.days.isNotEmpty()) {
            SectionDivider()
            CalendarSection(
                days = s.rhythm.days,
                streakCurrent = s.rhythm.streakCurrent,
                streakBest = s.rhythm.streakBest,
                accent = favColor,
            )
        }

        // 4. Average day & completion + 24-hour rhythm chart
        SectionDivider()
        HoursSection(
            byHour = s.rhythm.byHour,
            avgDayMs = extra?.avgDayMs ?: 0,
            finishedPct = extra?.finishedPct ?: (s.engagement.overallCompletion.toDouble() * 100).roundToInt(),
            accent = favColor,
        )

        // 5. Favourite Artists stack
        val favArtists = extra?.artists.orEmpty().take(5)
        if (favArtists.isNotEmpty()) {
            SectionDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ЛЮБИМЫЕ АРТИСТЫ", style = MusixTheme.text.cap.copy(color = c.textSubtle))
                FavCardStack(
                    items = favArtists.map { a ->
                        FavCardItem(
                            image = imgOf(a.artist.imageId),
                            title = a.artist.name,
                            sub = "${dec1(a.hours.toDouble())} ч · ${dec1(a.share.toDouble())} % всей музыки",
                            round = true,
                        )
                    },
                    accent = favColor,
                )
            }
        }

        // 6. Favourite Tracks stack
        val favTracks = extra?.tracks.orEmpty().take(5)
        if (favTracks.isNotEmpty()) {
            SectionDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ЛЮБИМЫЕ ПЕСНИ", style = MusixTheme.text.cap.copy(color = c.textSubtle))
                FavCardStack(
                    items = favTracks.map { t ->
                        FavCardItem(
                            image = imgOf(t.track.coverImageId),
                            title = t.track.titleDisplay ?: t.track.title,
                            sub = "${t.track.artistDisplay} · ${t.plays} ${plural(t.plays, "раз", "раза", "раз")}",
                            round = false,
                        )
                    },
                    accent = favColor,
                )
            }
        }

        // 7. Library by Year smooth landscape
        val years = extra?.years.orEmpty().filter { it.year >= 1970 }.sortedBy { it.year }
        if (years.size >= 3) {
            SectionDivider()
            YearsLandscapeSection(years = years, accent = favColor)
        }

        // 8. Top Genres bars
        val genres = extra?.genres.orEmpty().take(6)
        if (genres.isNotEmpty()) {
            SectionDivider()
            ShareBarsSection(
                label = "ЖАНРЫ",
                rows = genres.map { ShareRow(it.key, it.pct.toFloat()) },
                accent = favColor,
            )
        }

        // 9. Top Countries bars
        val countries = extra?.countries.orEmpty().filter { it.key != "—" && it.key.isNotBlank() }.take(6)
        if (countries.isNotEmpty()) {
            SectionDivider()
            ShareBarsSection(
                label = "СТРАНЫ",
                rows = countries.map { ShareRow("${flagOf(it.key)} ${countryRu(it.key)}".trim(), it.pct.toFloat()) },
                accent = favColor,
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(color = MusixTheme.colors.border.copy(alpha = 0.6f))
}

@Composable
private fun HeroSection(
    since: LocalDate?,
    hours: Double,
    plays: Int,
    topArtist: String,
    accent: Color,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val phrases = remember(hours, plays, topArtist) { buildPhrases(hours, plays, topArtist) }
    var phraseIdx by remember { mutableIntStateOf(0) }
    var spinCount by remember { mutableIntStateOf(0) }
    val rotation by animateFloatAsState(spinCount * 360f, spring(dampingRatio = 0.78f, stiffness = 260f), label = "cmpSpin")

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val sinceLabel = since?.let { "ТЫ СЛУШАЛ МУЗЫКУ С ${ruDay(it).uppercase()}" } ?: "СУММАРНО ПРОСЛУШАНО"
        Text(sinceLabel, style = MusixTheme.text.cap.copy(color = c.textSubtle))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                formatNum(hours),
                style = MusixTheme.text.title.copy(fontSize = 48.sp, lineHeight = 1.em, fontFeatureSettings = "tnum", color = c.text),
            )
            Text(
                plural(hours.roundToInt(), "час", "часа", "часов"),
                Modifier.padding(bottom = 7.dp),
                style = MusixTheme.text.lead.copy(fontSize = 20.sp, color = accent),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    haptics.perform(HapticPattern.Press, fromUser = true)
                    phraseIdx = (phraseIdx + 1) % phrases.size
                    spinCount++
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                MusixIcons.Refresh,
                "Другое сравнение",
                Modifier.padding(top = 3.dp).size(16.dp).graphicsLayer { rotationZ = rotation },
                tint = accent,
            )
            AnimatedContent(
                targetState = phrases[phraseIdx],
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { 12 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -8 })
                },
                label = "phrase",
            ) { text ->
                Text(text, style = MusixTheme.text.reading.copy(color = c.textMuted))
            }
        }
    }
}

@Composable
private fun CalendarSection(
    days: List<DayCount>,
    streakCurrent: Int,
    streakBest: Int,
    accent: Color,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val maxCount = remember(days) { days.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1 }
    val activeDays = remember(days) { days.count { it.count > 0 } }
    val peakIdx = remember(days) { days.indices.maxByOrNull { days[it].count } ?: -1 }
    val startOffset = remember(days) { (days.first().date.dayOfWeek.value - 1).coerceIn(0, 6) }
    val totalCells = startOffset + days.size
    val cols = (totalCells + 6) / 7

    var hotIdx by remember { mutableIntStateOf(-1) }
    var gridW by remember { mutableFloatStateOf(1f) }
    var gridH by remember { mutableFloatStateOf(1f) }

    fun indexAt(pos: Offset): Int {
        if (cols <= 0 || gridW <= 0f || gridH <= 0f) return -1
        val col = ((pos.x / gridW) * cols).toInt().coerceIn(0, cols - 1)
        val row = ((pos.y / gridH) * 7).toInt().coerceIn(0, 6)
        val idx = col * 7 + row - startOffset
        return if (idx in days.indices) idx else -1
    }

    val headTitle = if (hotIdx in days.indices) ruDay(days[hotIdx].date) else "Ритм по дням"
    val headSub = if (hotIdx in days.indices) {
        val n = days[hotIdx].count
        if (n == 0) "без музыки" else "$n ${plural(n, "песня", "песни", "песен")}"
    } else "$activeDays из ${days.size} дн"

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(headTitle, style = MusixTheme.text.body.copy(fontWeight = FontWeight.SemiBold, color = c.text))
            Text(headSub, style = MusixTheme.text.number.copy(color = if (hotIdx >= 0) accent else c.textSubtle))
        }

        val emptyFill = if (MusixTheme.isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.07f)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(106.dp)
                .onSizeChanged { gridW = it.width.toFloat(); gridH = it.height.toFloat() }
                .pointerInput(days) {
                    detectHorizontalDragGestures(
                        onDragStart = { pos ->
                            val i = indexAt(pos)
                            if (i != hotIdx && i >= 0) {
                                hotIdx = i
                                haptics.perform(if (i == peakIdx) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                            }
                        },
                        onDragEnd = { hotIdx = -1 },
                        onDragCancel = { hotIdx = -1 },
                    ) { change, _ ->
                        val i = indexAt(change.position)
                        if (i != hotIdx && i >= 0) {
                            hotIdx = i
                            haptics.perform(if (i == peakIdx) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                        }
                    }
                }
                .pointerInput(days) {
                    detectTapGestures { pos ->
                        val i = indexAt(pos)
                        if (i >= 0) {
                            hotIdx = if (hotIdx == i) -1 else i
                            haptics.perform(if (i == peakIdx) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                        }
                    }
                }
        ) {
            val gap = 3.dp.toPx()
            val cellW = ((size.width - gap * (cols - 1)) / cols.coerceAtLeast(1)).coerceAtLeast(2f)
            val cellH = ((size.height - gap * 6) / 7f).coerceAtLeast(2f)
            val r = CornerRadius(3.dp.toPx())
            for (i in days.indices) {
                val cell = i + startOffset
                val col = cell / 7
                val row = cell % 7
                val x = col * (cellW + gap)
                val y = row * (cellH + gap)
                val count = days[i].count
                val fill = if (count <= 0) emptyFill else lerpColor(emptyFill, accent, (0.28f + 0.72f * count / maxCount).coerceIn(0f, 1f))
                val isHot = i == hotIdx
                drawRoundRect(
                    color = if (isHot) accent else fill,
                    topLeft = Offset(x, y),
                    size = Size(cellW, cellH),
                    cornerRadius = r,
                )
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            StreakStat("$streakCurrent", "${plural(streakCurrent, "день", "дня", "дней")} подряд")
            StreakStat("$streakBest", "лучшая серия")
            StreakStat("$activeDays", "дней с музыкой")
        }
    }
}

@Composable
private fun StreakStat(value: String, label: String) {
    val c = MusixTheme.colors
    Column {
        Text(value, style = MusixTheme.text.heading.copy(fontSize = 24.sp, fontFeatureSettings = "tnum", color = c.text))
        Text(label, style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = c.textSubtle))
    }
}

@Composable
private fun HoursSection(
    byHour: List<Int>,
    avgDayMs: Int,
    finishedPct: Int,
    accent: Color,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val hours = remember(byHour) { List(24) { byHour.getOrElse(it) { 0 } } }
    val maxH = remember(hours) { hours.maxOrNull()?.coerceAtLeast(1) ?: 1 }
    val peakHour = remember(hours) { hours.indices.maxByOrNull { hours[it] } ?: 0 }

    var hotHour by remember { mutableIntStateOf(-1) }
    var chartW by remember { mutableFloatStateOf(1f) }

    val avgMin = (avgDayMs / 60_000).coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${avgMin / 60} ч ${avgMin % 60} мин", style = MusixTheme.text.heading.copy(fontSize = 24.sp, fontFeatureSettings = "tnum", color = c.text))
                Text("в среднем за день", style = MusixTheme.text.caption.copy(color = c.textSubtle))
            }
            Column(Modifier.weight(1f)) {
                Text("$finishedPct %", style = MusixTheme.text.heading.copy(fontSize = 24.sp, fontFeatureSettings = "tnum", color = c.text))
                Text("песен дослушиваешь", style = MusixTheme.text.caption.copy(color = c.textSubtle))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val hLabel = if (hotHour in 0..23) "%02d:00–%02d:00".format(hotHour, (hotHour + 1) % 24) else "Чаще всего около %02d:00".format(peakHour)
            val hVal = if (hotHour in 0..23) "${hours[hotHour]} ${plural(hours[hotHour], "песня", "песни", "песен")}" else "${hours[peakHour]} в пик"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(hLabel, style = MusixTheme.text.body.copy(fontWeight = FontWeight.SemiBold, color = c.text))
                Text(hVal, style = MusixTheme.text.number.copy(color = if (hotHour >= 0) accent else c.textSubtle))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .onSizeChanged { chartW = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(hours) {
                        detectHorizontalDragGestures(
                            onDragStart = { pos ->
                                val i = ((pos.x / chartW) * 24).toInt().coerceIn(0, 23)
                                hotHour = i
                                haptics.perform(if (i == peakHour) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                            },
                            onDragEnd = { hotHour = -1 },
                            onDragCancel = { hotHour = -1 },
                        ) { change, _ ->
                            val i = ((change.position.x / chartW) * 24).toInt().coerceIn(0, 23)
                            if (i != hotHour) {
                                hotHour = i
                                haptics.perform(if (i == peakHour) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                            }
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                hours.forEachIndexed { i, v ->
                    val frac = (v.toFloat() / maxH).coerceIn(0.04f, 1f)
                    val hot = i == hotHour
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp, bottomStart = 1.dp, bottomEnd = 1.dp))
                            .background(if (hot) accent else accent.copy(alpha = 0.65f))
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("00", "06", "12", "18", "23").forEach { lbl ->
                    Text(lbl, style = MusixTheme.text.number.copy(fontSize = 11.sp, color = c.textSubtle))
                }
            }
        }
    }
}

private data class FavCardItem(val image: Image?, val title: String, val sub: String, val round: Boolean)

@Composable
private fun FavCardStack(items: List<FavCardItem>, accent: Color) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    var cur by remember { mutableIntStateOf(0) }
    var dragX by remember { mutableFloatStateOf(0f) }

    fun turn(dir: Int) {
        if (items.size <= 1) return
        cur = (cur + dir + items.size) % items.size
        haptics.perform(HapticPattern.Turn, fromUser = true)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(176.dp)
            .pointerInput(items.size) {
                detectHorizontalDragGestures(
                    onDragStart = { dragX = 0f },
                    onDragEnd = {
                        if (abs(dragX) > 48f) turn(if (dragX < 0f) 1 else -1)
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f },
                ) { _, dragAmount ->
                    dragX += dragAmount
                }
            }
            .pointerInput(items.size) {
                detectTapGestures { turn(1) }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Card stack on the left
        Box(Modifier.size(width = 166.dp, height = 166.dp), contentAlignment = Alignment.CenterStart) {
            val visible = minOf(3, items.size)
            for (depth in (visible - 1) downTo 0) {
                val idx = (cur + depth) % items.size
                val item = items[idx]
                val scale by animateFloatAsState(1f - depth * 0.08f, spring(dampingRatio = 0.82f, stiffness = 360f), label = "sc")
                val offX by animateFloatAsState(depth * 16f, spring(dampingRatio = 0.82f, stiffness = 360f), label = "ox")
                val offY by animateFloatAsState(-depth * 8f, spring(dampingRatio = 0.82f, stiffness = 360f), label = "oy")
                val alpha by animateFloatAsState(1f - depth * 0.28f, tween(220), label = "al")
                Box(
                    Modifier
                        .zIndex((5 - depth).toFloat())
                        .offset { IntOffset(offX.dp.roundToPx(), offY.dp.roundToPx()) }
                        .size(136.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        }
                        .clip(if (item.round) CircleShape else RoundedCornerShape(14.dp)),
                ) {
                    Cover(
                        image = item.image,
                        title = item.title,
                        artist = "",
                        size = 136.dp,
                        radius = if (item.round) 68.dp else 14.dp,
                        shadow = depth == 0,
                    )
                }
            }
        }

        // Info + dots on the right
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceBetween) {
            val item = items[cur]
            AnimatedContent(
                targetState = cur to item,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { 10 }) togetherWith
                        (fadeOut(tween(130)) + slideOutVertically(tween(130)) { -8 })
                },
                label = "favTx",
            ) { (idx, it) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("№${idx + 1}", style = MusixTheme.text.number.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = accent))
                    Text(it.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.lead.copy(fontSize = 20.sp, lineHeight = 1.12.em, color = c.text))
                    Text(it.sub, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(color = c.textSubtle))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                items.indices.forEach { i ->
                    val on = i == cur
                    Box(
                        Modifier
                            .height(6.dp)
                            .width(if (on) 18.dp else 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (on) accent else c.textSubtle.copy(alpha = 0.25f))
                    )
                }
            }
        }
    }
}

@Composable
private fun YearsLandscapeSection(years: List<YearCount>, accent: Color) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current

    val allYears = remember(years) {
        val lo = years.first().year
        val hi = years.last().year
        val by = years.associate { it.year to it.tracks }
        (lo..hi).map { y -> y to (by[y] ?: 0) }
    }
    val smooth = remember(allYears) {
        allYears.indices.map { i ->
            val prev = allYears[(i - 1).coerceAtLeast(0)].second
            val cur = allYears[i].second
            val next = allYears[(i + 1).coerceAtMost(allYears.lastIndex)].second
            (prev + 2f * cur + next) / 4f
        }
    }
    val sMax = remember(smooth) { smooth.maxOrNull()?.coerceAtLeast(1f) ?: 1f }
    val peakIdx = remember(allYears) { allYears.indices.maxByOrNull { allYears[it].second } ?: 0 }

    var hotIdx by remember { mutableIntStateOf(-1) }
    var chartW by remember { mutableFloatStateOf(1f) }
    val shownIdx = if (hotIdx in allYears.indices) hotIdx else peakIdx

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val (yr, cnt) = allYears[shownIdx]
        val title = if (hotIdx >= 0) "$yr" else "Больше всего песен — $yr"
        val sub = "$cnt ${plural(cnt, "песня", "песни", "песен")} в библиотеке"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MusixTheme.text.body.copy(fontWeight = FontWeight.SemiBold, color = c.text))
            Text(sub, style = MusixTheme.text.number.copy(color = if (hotIdx >= 0) accent else c.textSubtle))
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .onSizeChanged { chartW = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(allYears) {
                    detectHorizontalDragGestures(
                        onDragStart = { pos ->
                            val i = ((pos.x / chartW) * (allYears.size - 1)).roundToInt().coerceIn(0, allYears.lastIndex)
                            hotIdx = i
                            haptics.perform(if (i == peakIdx) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                        },
                        onDragEnd = { hotIdx = -1 },
                        onDragCancel = { hotIdx = -1 },
                    ) { change, _ ->
                        val i = ((change.position.x / chartW) * (allYears.size - 1)).roundToInt().coerceIn(0, allYears.lastIndex)
                        if (i != hotIdx) {
                            hotIdx = i
                            haptics.perform(if (i == peakIdx) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                        }
                    }
                }
        ) {
            val top = 16.dp.toPx()
            val bot = 12.dp.toPx()
            val n = smooth.size
            if (n < 2) return@Canvas
            fun xOf(i: Int) = (i.toFloat() / (n - 1)) * size.width
            fun yOf(i: Int) = top + (1f - smooth[i] / sMax) * (size.height - top - bot)

            val linePath = Path().apply {
                moveTo(xOf(0), yOf(0))
                for (i in 1 until n) {
                    val x0 = xOf(i - 1); val y0 = yOf(i - 1)
                    val x1 = xOf(i); val y1 = yOf(i)
                    val mx = (x0 + x1) / 2f
                    cubicTo(mx, y0, mx, y1, x1, y1)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(size.width, size.height - bot)
                lineTo(0f, size.height - bot)
                close()
            }
            drawPath(
                fillPath,
                Brush.verticalGradient(
                    0f to accent.copy(alpha = 0.42f),
                    1f to Color.Transparent,
                    startY = top,
                    endY = size.height - bot,
                )
            )
            drawPath(linePath, accent, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))

            if (hotIdx in allYears.indices) {
                val x = xOf(hotIdx)
                val y = yOf(hotIdx)
                drawLine(c.text.copy(alpha = 0.3f), Offset(x, top), Offset(x, size.height - bot), strokeWidth = 1.dp.toPx())
                drawCircle(c.bg, radius = 7.dp.toPx(), center = Offset(x, y))
                drawCircle(accent, radius = 4.5.dp.toPx(), center = Offset(x, y))
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val y0 = allYears.first().first
            val y1 = allYears.last().first
            listOf(y0, (y0 + y1) / 2, y1).forEach { y ->
                Text("$y", style = MusixTheme.text.number.copy(fontSize = 11.sp, color = c.textSubtle))
            }
        }
    }
}

private data class ShareRow(val label: String, val pct: Float)

@Composable
private fun ShareBarsSection(label: String, rows: List<ShareRow>, accent: Color) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val maxV = remember(rows) { rows.maxOfOrNull { it.pct }?.coerceAtLeast(1f) ?: 1f }
    var hotIdx by remember { mutableIntStateOf(-1) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = MusixTheme.text.cap.copy(color = c.textSubtle))
        rows.forEachIndexed { i, row ->
            val hot = i == hotIdx
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        hotIdx = if (hotIdx == i) -1 else i
                        haptics.perform(if (i == 0) HapticPattern.Peak else HapticPattern.Scrub, fromUser = true)
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.text), modifier = Modifier.weight(1f))
                    Text(
                        if (hot) "${row.pct.roundToInt()} % времени" else "${row.pct.roundToInt()} %",
                        style = MusixTheme.text.number.copy(fontSize = 13.sp, color = if (hot) accent else c.textSubtle),
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (MusixTheme.isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.07f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((row.pct / maxV).coerceIn(0.04f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (hot) accent else accent.copy(alpha = 0.72f))
                    )
                }
            }
        }
    }
}

private fun buildPortrait(s: StatsOut): String {
    val parts = mutableListOf<String>()
    val extra = s.extra
    val gs = extra?.genres.orEmpty().take(2).map { it.key.lowercase(Locale("ru")) }
    if (gs.size >= 2) {
        parts.add("Твоя музыка — это прежде всего ${gs[0]} и ${gs[1]}.")
    }
    val topAr = extra?.artists?.firstOrNull()
    if (topAr != null) {
        val sh = topAr.share.toDouble()
        parts.add("Чаще всех звучит ${topAr.artist.name} — ${dec1(sh)} % времени.")
    }
    val peak = s.listening.peakHour ?: s.rhythm.byHour.indices.maxByOrNull { s.rhythm.byHour[it] }
    if (peak != null) {
        val part = when {
            peak <= 4 -> "глубокой ночью"
            peak <= 10 -> "утром"
            peak <= 16 -> "днём"
            peak <= 21 -> "вечером"
            else -> "поздно вечером"
        }
        parts.add("Слушаешь чаще всего $part, около %02d:00.".format(peak))
    }
    return parts.joinToString(" ")
}

private fun buildPhrases(h: Double, plays: Int, top: String): List<String> {
    fun tms(x: Double): String {
        val r = (x * 2).roundToInt() / 2.0
        if (r < 1.0) return "почти целиком"
        return if (r % 1.0 != 0.0) "${r.toInt()},5 раза" else "${r.toInt()} ${plural(r.toInt(), "раз", "раза", "раз")}"
    }
    fun nx(n: Double, a: String, b: String, c: String) = "${formatNum(n)} ${plural(n.roundToInt(), a, b, c)}"
    val km = h * 5
    return listOf(
        "«Bohemian Rhapsody» ${nx((h * 60) / 5.92, "раз", "раза", "раз")} подряд. Is this the real life? Да, это твоя статистика",
        "Это как долететь до Луны ${tms(h / 76.0)}",
        "Можно было бы сварить ${nx((h * 60) / 8.0, "кастрюлю", "кастрюли", "кастрюль")} пельменей. По восемь минут, с лавровым листом",
        "«Never Gonna Give You Up» ${nx((h * 60) / 3.55, "раз", "раза", "раз")} подряд. Тебя бы зарикроллили на всю жизнь вперёд",
        "«4′33″» Джона Кейджа ${nx((h * 60) / 4.55, "раз", "раза", "раз")} подряд — и ни одной ноты",
        "Ленивец за это время прополз бы ${formatNum(h * 0.24)} км. Медленно, но под хороший бит",
        "«Сапсан» успел бы сгонять из Москвы в Петербург ${tms(h / 3.75)}",
        "Хватило бы на «Игру престолов» целиком ${tms(h / 70.0)} — и на то, чтобы ещё раз разочароваться в финале",
        if (h < 350) "Ещё ${formatNum(350 - h)} ч — и это был бы испанский до B1. Но $top, видимо, важнее" else "За это время можно было выучить испанский до B1. Но $top, видимо, важнее",
        "«Stayin' Alive» ${nx((h * 60) / 4.75, "раз", "раза", "раз")} подряд. Под неё делают массаж сердца — так что ты, считай, спас целый город",
        "«You only get one shot» — у тебя их было $plays. Эминем бы не одобрил",
        "МКС облетела бы Землю ${nx((h * 60) / 92.0, "раз", "раза", "раз")}",
        "Пешком ты прошёл бы ${formatNum(km)} км",
    )
}

private val MON_GEN = arrayOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
private fun ruDay(d: LocalDate): String = "${d.dayOfMonth} ${MON_GEN[(d.monthValue - 1).coerceIn(0, 11)]}"
private fun dec1(x: Double): String = String.format(Locale("ru"), "%.1f", x)
private fun formatNum(x: Double): String = if (x >= 10) x.roundToInt().toString() else dec1(x)

internal fun plural(n: Int, one: String, few: String, many: String): String {
    val abs = abs(n)
    val d10 = abs % 10
    val d100 = abs % 100
    return if (d10 == 1 && d100 != 11) one else if (d10 in 2..4 && d100 !in 12..14) few else many
}

private fun flagOf(cc: String): String {
    if (cc.length != 2) return ""
    val u = cc.uppercase(Locale.ROOT)
    val a = Character.codePointAt(u, 0) - 0x41 + 0x1F1E6
    val b = Character.codePointAt(u, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(a)) + String(Character.toChars(b))
}

private fun countryRu(cc: String): String {
    val code = cc.uppercase(Locale.ROOT)
    return runCatching { Locale("", code).getDisplayCountry(Locale("ru")) }.getOrNull()?.takeIf { it.isNotBlank() } ?: code
}

private fun ImageData.toModel(): Image {
    val mapped = urls.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }.toMap()
    val pal = palette?.let { Palette(it.dominant, it.vibrant, it.muted, it.accent.dark, it.accent.light) }
    return Image(id = id, blurhash = blurhash, width = width, height = height, palette = pal, urls = mapped, bg = urls["bg"])
}
