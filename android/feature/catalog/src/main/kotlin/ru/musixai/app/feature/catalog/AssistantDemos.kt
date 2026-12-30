package ru.musixai.app.feature.catalog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.DayMeter
import ru.musixai.app.core.designsystem.content.MeterDay
import ru.musixai.app.core.designsystem.control.GlassAction
import ru.musixai.app.core.designsystem.control.GlassAskField
import ru.musixai.app.core.designsystem.control.GlassPlayButton
import ru.musixai.app.core.designsystem.gesture.CardDeck
import ru.musixai.app.core.designsystem.gesture.DeckPips
import ru.musixai.app.core.designsystem.gesture.Ruler
import ru.musixai.app.core.designsystem.gesture.rememberCardDeckState
import ru.musixai.app.core.designsystem.gesture.rememberPagePull
import ru.musixai.app.core.designsystem.gesture.weatherFinger
import ru.musixai.app.core.designsystem.motion.DotArc
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.DotRing
import ru.musixai.app.core.designsystem.motion.Falling
import ru.musixai.app.core.designsystem.motion.WeatherBar
import ru.musixai.app.core.designsystem.motion.WeatherCap
import ru.musixai.app.core.designsystem.motion.WeatherLayer
import ru.musixai.app.core.designsystem.motion.rememberWeather
import ru.musixai.app.core.designsystem.plate
import ru.musixai.app.core.designsystem.surface.DayPart
import ru.musixai.app.core.designsystem.surface.GlassScene
import ru.musixai.app.core.designsystem.surface.MattePlate
import ru.musixai.app.core.designsystem.surface.Sky
import ru.musixai.app.core.designsystem.surface.SkyLight
import ru.musixai.app.core.designsystem.text

/* The demos of what the assistant's page brought in (2026-12-30): its weather, plates, deck, streak and game. */

@Composable
internal fun WeatherDemo(state: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(20.dp)).background(MusixTheme.colors.bg)) {
        val w = maxWidth.value
        val kind = when (state) { "Дождь" -> Falling.Rain; "Ясно" -> Falling.None; else -> Falling.Snow }
        val weather = rememberWeather(kind) { e ->
            e.width = w; e.height = 230f
            e.bar = WeatherBar(20f, 150f, w - 40f, 52f)
        }
        SkyLight(DayPart.Evening, if (kind == Falling.Rain) Sky.Rain else if (kind == Falling.Snow) Sky.Snow else Sky.Clear, Modifier.fillMaxSize())
        WeatherLayer(weather, Modifier.fillMaxSize().weatherFinger(weather))
        Box(Modifier.offset(20.dp, 150.dp).fillMaxWidth().padding(end = 40.dp).height(52.dp)) {
            Box(Modifier.fillMaxSize().plate(26.dp), contentAlignment = Alignment.CenterStart) {
                Text("Проведите по снегу", Modifier.padding(start = 20.dp), style = MusixTheme.text.body.copy(color = MusixTheme.colors.textMuted))
            }
            WeatherCap(weather, Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun DotRingDemo() {
    val left = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(Modifier.size(150.dp).clickable { scope.launch { left.snapTo(1f); left.animateTo(0f, tween(5000, easing = LinearEasing)) } }, contentAlignment = Alignment.Center) {
            DotRing({ left.value }, Modifier.fillMaxSize())
            DotOrb(DotOrbState.Listening, MusixTheme.colors.accent, size = 104.dp, hero = true, paused = !left.isRunning)
        }
        DotArc(Modifier.size(110.dp, 56.dp))
    }
}

@Composable
internal fun PagePullDemo() {
    val pull = rememberPagePull()
    Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(20.dp)).plate(20.dp).onSizeChanged { pull.height = it.height.toFloat() }.nestedScroll(pull)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), overscrollEffect = null).graphicsLayer { translationY = pull.over }.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(9) { Text("Строка ${it + 1}", style = MusixTheme.text.body.copy(color = MusixTheme.colors.text)) }
        }
        DotOrb(DotOrbState.Breathing, MusixTheme.colors.accent, size = 56.dp, paused = true, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).graphicsLayer { translationY = pull.over })
    }
}

@Composable
internal fun AskFieldDemo() {
    var text by remember { mutableStateOf("") }
    GlassScene(Modifier.fillMaxWidth().height(84.dp), background = { Box(Modifier.fillMaxSize().background(MusixTheme.colors.bg)) { SkyLight(DayPart.Evening, Sky.Snow, Modifier.fillMaxSize()) } }) {
        GlassAskField(text, { text = it }, { text = "" }, "Что включить?", source = null, Modifier.align(Alignment.Center).padding(horizontal = 14.dp),
            idleIcon = MusixIcons.Clock, idleDescription = "Недавнее")
    }
}

private val FACTS = listOf("Первая" to "Тяните влево", "Вторая" to "Она вышла вперёд вместе с пальцем", "Третья" to "За краем только поддаётся")

@Composable
internal fun CardDeckDemo() {
    val deck = rememberCardDeckState()
    var taps by remember { mutableIntStateOf(0) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CardDeck(FACTS.size, deck, onTap = { taps++ }, Modifier.fillMaxWidth().height(150.dp)) { i ->
            MattePlate(onClick = null, Modifier.fillMaxSize(), radius = 28.dp, tint = TINTS[i]) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(FACTS[i].first, style = MusixTheme.text.heading.copy(color = MusixTheme.colors.text))
                    Text(FACTS[i].second, style = MusixTheme.text.body.copy(color = MusixTheme.colors.textMuted))
                }
            }
        }
        DeckPips(FACTS.size, deck)
    }
}

private val TINTS = listOf(Color(0xFFA99BFF), Color(0xFFFFB35C), Color(0xFF3EC9D6))

@Composable
internal fun RulerDemo() {
    var year by remember { mutableIntStateOf(1996) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$year", style = MusixTheme.text.title.copy(color = MusixTheme.colors.text))
        Ruler(year, { year = it }, 1970..2026)
    }
}

@Composable
internal fun MattePlateDemo() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MattePlate(onClick = {}, Modifier.weight(1f).height(130.dp), under = { Cover(null, "Озеро", "Тёплый шум", Modifier.fillMaxSize(), size = null, radius = 0.dp, shadow = false) }) {
            Text("Над обложкой", Modifier.align(Alignment.BottomStart).padding(16.dp), style = MusixTheme.text.lead.copy(color = MusixTheme.colors.text))
        }
        MattePlate(onClick = {}, Modifier.weight(1f).height(130.dp), tint = Color(0xFFC3A2FF),
            under = { DotOrb(DotOrbState.Listening, Color(0xFFC3A2FF), size = 190.dp, modifier = Modifier.align(Alignment.TopEnd).offset(40.dp, (-50).dp), hero = true, paused = true) }) {
            Text("Над шаром", Modifier.align(Alignment.BottomStart).padding(16.dp), style = MusixTheme.text.lead.copy(color = MusixTheme.colors.text))
        }
    }
}

@Composable
internal fun SkyLightDemo(state: String) {
    val part = when (state) { "Утро" -> DayPart.Morning; "День" -> DayPart.Day; "Ночь" -> DayPart.Night; else -> DayPart.Evening }
    var sky by remember { mutableStateOf(Sky.Clear) }
    Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)).background(MusixTheme.colors.bg)
        .clickable { sky = Sky.entries[(sky.ordinal + 1) % Sky.entries.size] }) {
        SkyLight(part, sky, Modifier.fillMaxSize())
        Text(when (sky) { Sky.Clear -> "Ясно"; Sky.Cloudy -> "Облачно"; Sky.Rain -> "Дождь"; Sky.Snow -> "Снег" }, Modifier.align(Alignment.Center),
            style = MusixTheme.text.lead.copy(color = MusixTheme.colors.text))
    }
}

@Composable
internal fun GlassActionDemo() {
    var turns by remember { mutableIntStateOf(0) }
    var kept by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    GlassScene(Modifier.fillMaxWidth().height(76.dp), background = { Box(Modifier.fillMaxSize().background(MusixTheme.colors.bg)) { SkyLight(DayPart.Evening, Sky.Clear, Modifier.fillMaxSize()) } }) {
        Row(Modifier.align(Alignment.CenterStart).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPlayButton(playing, { playing = !playing }, source = null, size = 44.dp, label = if (playing) "Пауза" else "Слушать", onArt = false)
            GlassAction(MusixIcons.Refresh, { turns++ }, source = null, label = "Другие", turns = turns)
            GlassAction(if (kept) MusixIcons.Check else MusixIcons.Plus, { kept = !kept }, source = null, description = "Сохранить")
        }
    }
}

private val WEEK = listOf(MeterDay("чт", 6), MeterDay("пт", null), MeterDay("сб", 4), MeterDay("вс", 7), MeterDay("пн", 5), MeterDay("вт", 8), MeterDay("ср", null))

@Composable
internal fun DayMeterDemo() {
    var today by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.fillMaxWidth().clickable { today = ((today ?: 0) + 1).takeIf { it <= 10 } }, horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        DayMeter(WEEK, today = today, reached = today == 10)
        Text(today?.let { "$it из 10" } ?: "Касание — верный ответ", style = MusixTheme.text.body.copy(color = MusixTheme.colors.textMuted))
    }
}
