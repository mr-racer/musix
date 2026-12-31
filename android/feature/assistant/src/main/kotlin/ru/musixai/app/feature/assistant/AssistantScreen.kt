package ru.musixai.app.feature.assistant

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.FrontFact
import ru.musixai.app.core.data.FrontRequest
import ru.musixai.app.core.designsystem.LocalBottomChromeHeight
import ru.musixai.app.core.designsystem.LocalPageCovered
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.control.AskFieldHeight
import ru.musixai.app.core.designsystem.control.GlassAction
import ru.musixai.app.core.designsystem.control.GlassAskField
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.gesture.weatherFinger
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.Falling
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.Reveal
import ru.musixai.app.core.designsystem.motion.RevealStyle
import ru.musixai.app.core.designsystem.motion.WeatherBall
import ru.musixai.app.core.designsystem.motion.WeatherBar
import ru.musixai.app.core.designsystem.motion.WeatherCap
import ru.musixai.app.core.designsystem.motion.WeatherLayer
import ru.musixai.app.core.designsystem.motion.rememberEntry
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.motion.rememberWeather
import ru.musixai.app.core.designsystem.motion.rise
import ru.musixai.app.core.designsystem.surface.HeadHeight
import ru.musixai.app.core.designsystem.surface.LocalToasts
import ru.musixai.app.core.designsystem.surface.MorphFrom
import ru.musixai.app.core.designsystem.surface.MorphMenu
import ru.musixai.app.core.designsystem.surface.ProvideGlassSource
import ru.musixai.app.core.designsystem.surface.ScrollHead
import ru.musixai.app.core.designsystem.surface.Sheet
import ru.musixai.app.core.designsystem.surface.Sky
import ru.musixai.app.core.designsystem.surface.SkyLight
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.glassSource
import ru.musixai.app.core.designsystem.surface.rememberGlassSource
import ru.musixai.app.core.designsystem.surface.rememberMorph
import ru.musixai.app.core.designsystem.text
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The assistant (the approved mock of 2026-12-30, variant «А. Матовая линза»): a page made for the moment —
 * its light, its weather, requests ready to be asked — and, in the same room, the answer. What moves between
 * the two is in [Room]; what is asked and kept, in [AssistantViewModel].
 */
@Composable
fun AssistantRoute(onArtist: (String) -> Unit, onAlbum: (String) -> Unit = {}, onGame: () -> Unit = {}, vm: AssistantViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val room = rememberRoom(ui.thread.isNotEmpty(), ui.last?.let { it.thinking && it.live } == true)
    val scope = rememberCoroutineScope()
    val haptics = LocalMusixHaptics.current
    val focus = LocalFocusManager.current
    val toasts = LocalToasts.current
    val reduced = rememberReducedMotion()
    val covered = LocalPageCovered.current
    val open = ui.thread.isNotEmpty()

    LifecycleResumeEffect(vm) { vm.refresh(); onPauseOrDispose { } }
    LaunchedEffect(vm) { vm.notes.collect { toasts?.show(it) } }

    // ── the way there and back ──────────────────────────────────────────
    var leaving by remember { mutableStateOf(false) }
    var typing by rememberSaveable { mutableStateOf(false) }
    // typing brings the field up; done with it, the page goes back to where it was
    var typedFrom by rememberSaveable { mutableIntStateOf(0) }
    var past by remember { mutableStateOf(false) }
    var allPast by remember { mutableStateOf(false) }
    var skip by remember { mutableIntStateOf(0) }
    var written by remember { mutableStateOf(true) }

    suspend fun leave() {
        leaving = true
        focus.clearFocus()
        if (room.keep == null) room.hold()
        if (reduced) room.t.snapTo(0f) else room.t.animateTo(0f, MusixSprings.of(.5f))
        vm.close()
        room.keep = null; room.word = null
        leaving = false
    }

    fun enter(word: Word?, ask: () -> Unit) {
        if (leaving) return
        haptics.perform(HapticPattern.Press, fromUser = true)
        val first = ui.thread.isEmpty()
        if (first) { room.word = word; room.keep = null }
        scope.launch {
            if (first) room.d.snapTo(0f)
            room.answerScroll.scrollTo(0)
        }
        ask()
    }

    LaunchedEffect(open) {
        if (open && !leaving) { if (reduced) room.t.snapTo(1f) else room.t.animateTo(1f, MusixSprings.of(.54f)) }
        else if (!open && !leaving && room.t.value > 0f) room.t.snapTo(0f)
        // the page is hidden now: what was open for typing closes unseen; a page only scrolled stays where it was
        if (open && typing) { typing = false; room.scroll.scrollTo(typedFrom) }
    }
    val last = ui.last
    val thinking = last?.thinking == true && !last.isPast
    LaunchedEffect(last?.id, thinking) {
        val seated = !thinking || ui.thread.size > 1
        if (seated && room.d.value < 1f) { if (reduced || last?.isPast == true) room.d.snapTo(1f) else room.d.animateTo(1f, MusixSprings.of(.52f)) }
    }

    PredictiveBackHandler(enabled = open && !leaving) { progress ->
        val whole = ui.thread.size == 1
        try {
            if (whole) room.hold()
            progress.collect { e -> if (whole && !reduced) room.t.snapTo(1f - .5f * e.progress) }
            haptics.perform(HapticPattern.Press, fromUser = true)
            if (whole) scope.launch { leave() } else { room.answerScroll.scrollTo(0); vm.stepBack() }
        } catch (e: CancellationException) {
            if (whole) scope.launch { room.t.animateTo(1f, MusixSprings.of(.4f)); if (!leaving) room.keep = null }
            throw e
        }
    }
    fun startTyping() {
        if (typing || ui.asleep) return
        typing = true
        typedFrom = room.scroll.value
        scope.launch { room.scroll.animateScrollTo(room.way.roundToInt(), if (reduced) tween(0) else MusixSprings.of(.42f)) }
    }
    fun stopTyping() {
        if (!typing || open) return
        typing = false
        focus.clearFocus()
        scope.launch { room.scroll.animateScrollTo(typedFrom, if (reduced) tween(0) else MusixSprings.of(.42f)) }
    }
    BackHandler(enabled = typing && !open, onBack = ::stopTyping)
    // «back» is taken by the keyboard first: with nothing typed, it closes both at once
    val ime = WindowInsets.ime
    val screen = LocalDensity.current
    val empty by rememberUpdatedState(ui.input.isBlank())
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        snapshotFlow { ime.getBottom(screen) > 0 }.dropWhile { !it }.first { !it }
        if (empty) stopTyping()
    }

    // ── the orb, its colour and what it is busy with ────────────────────
    val part = ui.moment.dayPart
    val sky = ui.moment.light
    val rest = if (ui.offline || ui.asleep) Color(0xFF8B8B98) else restTint(part, sky)
    val orb = ui.orb ?: if (ui.last?.turn?.clarify?.isNotEmpty() == true) DotOrbState.Shaping else DotOrbState.Breathing
    val tint by animateColorAsState(if (orb == DotOrbState.Breathing) rest else orbColorFor(orb), tween(600), label = "orb")

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val hero = if (maxWidth <= 368.dp) 132.dp else if (maxWidth >= 440.dp) 164.dp else 152.dp
        val pad = if (maxWidth <= 368.dp) 16.dp else 20.dp
        val top = maxOf(with(density) { WindowInsets.statusBars.getTop(density).toDp() }, 24.dp)
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        SideEffect {
            room.density = density.density; room.width = w; room.height = h
            room.top = with(density) { top.toPx() }; room.pad = with(density) { pad.toPx() }; room.hero = with(density) { hero.toPx() }
            room.pull.height = h; room.answerPull.height = h
        }

        // ── the weather: the page only tells it where the field and the orb are now ─────────────
        val falling = when (sky) { Sky.Rain -> Falling.Rain; Sky.Snow -> Falling.Snow; else -> Falling.None }
        var felt by remember { mutableStateOf(0f) }
        val weather = rememberWeather(falling, onStep = { e ->
            if (e.pushed > 1.5f) { felt += e.pushed; if (felt > 60f) { felt = 0f; haptics.perform(HapticCue.Tick, fromUser = true) } }
        }) { e ->
            val u = room.density
            val k = unit((room.scroll.value - room.way * .72f) / (room.way * .28f))
            e.width = room.width / u
            e.height = (room.fieldAt / u + 56f + 110f)
            e.bar = if (room.fieldAt <= 0f) null else WeatherBar(room.pad / u, room.fieldTop() / u, (room.width - room.pad * 2) / u, 56f)
            val s = room.home()
            e.ball = if (s.z / u > 60f) WeatherBall(s.x / u, s.y / u, s.z / u * .41f) else null
            e.on = 1f - k
            e.deep = 9f - 3f * k
        }
        val awayNow = rememberUpdatedState(covered)
        LaunchedEffect(weather) { snapshotFlow { room.away || awayNow.value() }.collect { weather.away = it } }
        LaunchedEffect(weather) { snapshotFlow { room.scroll.value }.collect { weather.wake() } }

        val light = rememberGlassSource()
        val ground = rememberGlassSource()
        val focusField = remember { FocusRequester() }
        val pageHidden by remember { derivedStateOf { room.away } }
        val typed by animateFloatAsState(if (typing) 1f else 0f, if (reduced) tween(0) else MusixSprings.of(.32f), label = "typing")
        var brushed by remember { mutableStateOf(0L) }

        Box(Modifier.fillMaxSize().weatherFinger(weather, enabled = !open && !typing) { focus.clearFocus() }) {
            // 1 · what the glass above it sees: the light, the page, the answer
            Box(Modifier.fillMaxSize().glassSource(ground)) {
                Box(Modifier.fillMaxSize().glassSource(light).background(MusixTheme.colors.bg)) {
                    SkyLight(part, sky, Modifier.fillMaxWidth().height(640.dp).graphicsLayer { translationY = -minOf(room.scroll.value.toFloat(), 400f * density.density) * .22f + room.pull.over * .3f })
                }
                ProvideGlassSource(light) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - room.out }) {
                        WeatherLayer(weather, Modifier.fillMaxWidth().height(with(density) { (room.fieldAt).toDp() } + 170.dp))
                        Page(
                            ui, room, still = pageHidden || typing, typed = { typed }, pad = pad, hero = hero, top = top, enabled = !typing && !open,
                            onOrb = { runCatching { focusField.requestFocus() } },
                            onAsk = { r, at -> enter(at?.let { Word(r.key, it, TILE_SP) }) { vm.ask(r) } },
                            onDeal = vm::nextDeal, onGame = onGame, onRetry = { vm.refresh(force = true) },
                            onFact = { f -> f.ask()?.let { (q, opts) -> enter(null) { vm.ask(q, opts, anew = true) } } },
                        )
                        Veil(Modifier.align(Alignment.TopCenter), top + 70.dp) { unit((room.scroll.value - room.way * .7f) / (room.way * .3f)) }
                        if (typing || typed > .01f) Hints(ui, pad, top + 4.dp + AskFieldHeight + 14.dp, { typed }, onMode = vm::setMode, onAsk = { q -> focus.clearFocus(); enter(null) { vm.submit(q) } }, onClose = ::stopTyping)
                    }
                    if (open && last != null) Answer(
                        ui, last, room, pad = pad, top = top, thinking = thinking, skip = skip, onSettled = { written = it },
                        onScreen = { if (!written) skip++ },
                    ) {
                        AnswerBody(
                            entry = last, playingTrackId = ui.playingTrackId, isPlaying = ui.isPlaying, skipReveal = skip, onSettled = { written = it },
                            onPlay = vm::play, onPlayAll = vm::playOrPause, onOthers = { vm.others(last.id) }, onSave = { vm.save(last.id) },
                            onAsk = { q, o -> enter(null) { vm.ask(q, o, anew = false) } },
                            onArtistId = onArtist, onArtistSlug = { slug -> scope.launch { vm.artistId(slug)?.let(onArtist) } }, onAlbumId = onAlbum, onPlayTrack = vm::play,
                        )
                    }
                }
            }

            // 2 · the field: it stands in the page, then stops under the status bar; what fell on it lies on it
            var clock by remember { mutableStateOf<Rect?>(null) }
            val morph = rememberMorph(past, reduced)
            if (!pageHidden) Box(Modifier.offset { IntOffset(0, room.fieldTop().roundToInt()) }.padding(horizontal = pad).fillMaxWidth().height(AskFieldHeight).graphicsLayer { alpha = if (room.fieldAt <= 0f) 0f else 1f - room.out }) {
                GlassAskField(
                    ui.input, vm::setInput, onSend = { focus.clearFocus(); enter(null) { vm.submit() } },
                    placeholder = if (ui.offline) "Нет сети" else ui.front?.placeholder ?: "Песня, настроение или вопрос", source = ground,
                    idleIcon = MusixIcons.Clock, idleDescription = "Недавние вопросы", onIdle = { focus.clearFocus(); vm.loadPast(); past = true },
                    lead = { room.dock() * 33f }, enabled = !ui.asleep && !open, focus = focusField,
                    onFocus = { if (it && System.currentTimeMillis() - brushed > 350) startTyping() },
                )
                WeatherCap(weather, Modifier.fillMaxSize())
                // the button of the past questions, where the panel grows out of it
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).size(44.dp).onGloballyPositioned { clock = it.boundsInRoot() })
            }

            // 3 · the orb
            RoomOrb(room, orb, tint, hero, resting = covered)

            // 4 · over the answer: back, its name once the header is gone, «Спросить ещё»
            if (open && last != null) AnswerChrome(ui, last, room, ground, pad, top, onBack = { haptics.perform(HapticPattern.Press, fromUser = true); if (ui.thread.size > 1) scope.launch { room.answerScroll.scrollTo(0); vm.stepBack() } else if (!leaving) scope.launch { leave() } },
                onInput = vm::setInput, onSend = { focus.clearFocus(); enter(null) { vm.follow(ui.input) } })

            // 5 · the past answers
            val base = remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.fillMaxSize().onGloballyPositioned { base.value = it.positionInRoot() }) {
                ProvideGlassSource(ground) {
                    MorphMenu(morph, clock?.translate(-base.value), { past = false }, radiusFrom = 22.dp, scrim = .3f, radiusTo = 26.dp, maxWidth = 340.dp,
                        from = MorphFrom { Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(MusixIcons.Clock, null, Modifier.size(21.dp), tint = glassInk()) } }) {
                        RecentAnswers(ui.past, ui.pastMore != null, onOpen = { past = false; enter(null) { vm.open(it) } }, onAll = { past = false; allPast = true })
                    }
                }
            }
        }
    }

    Sheet(allPast, { allPast = false }) {
        AllAnswers(ui.past, ui.pastMore != null, onMore = { vm.loadPast(more = true) }) { allPast = false; enter(null) { vm.open(it) } }
    }
}

/** An answer out of the history is only being fetched: nobody thinks about it again. */
private val ThreadTurn.isPast: Boolean get() = !live

/** The page's colour under the status bar, over what scrolls beneath the docked field. */
@Composable
private fun Veil(modifier: Modifier, height: Dp, shown: () -> Float) {
    val bg = MusixTheme.colors.bg
    Box(modifier.fillMaxWidth().height(height).graphicsLayer { alpha = shown() }.drawBehind { drawRect(Brush.verticalGradient(0f to bg.copy(alpha = .94f), .55f to bg.copy(alpha = .78f), 1f to Color.Transparent)) })
}

/** One orb in two makings — the large one and a small one of few dots — changing into each other on the way. */
@Composable
private fun BoxScope.RoomOrb(room: Room, state: DotOrbState, tint: Color, hero: Dp, resting: () -> Boolean) {
    fun big(z: Float) = unit((z / room.density - 44f) / 26f)
    val rest by remember(room, resting) { derivedStateOf { resting() || room.spot().let { it.y < -it.z } } }
    val large by remember(room) { derivedStateOf { big(room.spot().z) > 0f } }
    val small by remember(room) { derivedStateOf { big(room.spot().z) < 1f } }
    fun Modifier.at(share: (Float) -> Float) = graphicsLayer {
        val s = room.spot()
        val k = s.z / size.width
        translationX = s.x - size.width / 2f; translationY = s.y - size.height / 2f
        scaleX = k; scaleY = k
        alpha = if (room.width <= 0f) 0f else share(big(s.z))
    }
    Box(Modifier.align(Alignment.TopStart).size(hero).at { it }) { DotOrb(state, tint, size = hero, hero = true, paused = rest || !large) }
    Box(Modifier.align(Alignment.TopStart).size(42.dp).at { 1f - it }) { DotOrb(state, tint, size = 42.dp, paused = rest || !small) }
}

// ── the page ────────────────────────────────────────────────────────────────

@Composable
private fun Page(
    ui: AssistantUi, room: Room, still: Boolean, typed: () -> Float, pad: Dp, hero: Dp, top: Dp, enabled: Boolean,
    onOrb: () -> Unit, onAsk: (FrontRequest, LayoutCoordinates?) -> Unit, onDeal: () -> Unit, onGame: () -> Unit, onRetry: () -> Unit, onFact: (FrontFact) -> Unit,
) {
    val entry = rememberEntry(ui.front != null)
    Column(
        Modifier.fillMaxSize().nestedScroll(room.pull).graphicsLayer { translationY = room.pull.over }
            .verticalScroll(room.scroll, overscrollEffect = null, enabled = enabled),
    ) {
        Box(Modifier.fillMaxWidth().height(top + 12.dp + hero + 8.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(bottom = 8.dp).size(hero).pressable(enabled = enabled && !ui.asleep, role = Press.Icon, haptic = HapticCue.Press, onClick = onOrb))
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = pad).graphicsLayer { alpha = 1f - unit((room.scroll.value - 16f * density) / (room.way * .4f)) }) {
            when {
                ui.asleep -> Greeting("Ассистент сейчас недоступен", null, {})
                ui.offline -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Greeting(ui.moment.title(), null, {}, Modifier.heightIn(min = 0.dp))
                    Text("Нет связи с сервером", style = MusixTheme.text.reading.copy(color = MusixTheme.colors.textMuted))
                    Pill("Повторить", onRetry, leading = { Icon(MusixIcons.Refresh, null, Modifier.size(16.dp), tint = MusixTheme.colors.text) })
                }
                else -> AnimatedContent(ui.front?.hello to ui.moment.title(), transitionSpec = { (fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 10 }) togetherWith fadeOut(tween(160)) }, label = "hello") { (hello, title) ->
                    Greeting(hello?.title ?: title, hello, { onAsk(it, null) })
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.fillMaxWidth().height(AskFieldHeight).onPlaced { room.fieldAt = it.positionInParent().y })
        Column(Modifier.fillMaxWidth().padding(horizontal = pad).graphicsLayer { alpha = 1f - typed() }) {
            val ghost by animateFloatAsState(if (ui.waiting) 1f else 0f, tween(300), label = "ghost")
            if (ui.tiles.isNotEmpty() || ghost > 0f) Column(Modifier.padding(top = 18.dp)) {
                SectionHead("Готовые запросы") { if ((ui.front?.deals?.size ?: 0) > 1) OthersLink(ui.deal, onDeal) }
                Spacer(Modifier.height(4.dp))
                Box {
                    if (ghost > 0f) WaitingTiles(Modifier.graphicsLayer { alpha = ghost })
                    if (ui.tiles.isNotEmpty()) Box(Modifier.rise(distance = 18.dp, durationMs = 420, entry = entry)) { RequestTiles(ui.tiles, still, flying = { room.word?.key == it && room.titleAt != null && room.t.value > 0f }) { r, at -> if (enabled) onAsk(r, at) } }
                }
            }
            // a status that comes after the page opens its own place: the cards under it slide, they do not jump
            val game = ui.day?.takeIf { it.available || it.finished || it.answered > 0 }
            Reveal(game != null, style = RevealStyle.Collapse) {
                game?.let { d -> Box(Modifier.padding(top = 26.dp)) { GameCard(d, onGame) } }
            }
            ui.front?.cards?.takeIf { it.isNotEmpty() }?.let { cards ->
                Column(Modifier.padding(top = 26.dp).rise(delayMs = 140, distance = 18.dp, durationMs = 420, entry = entry)) { FactDeck(cards, onFact) }
            }
        }
        Spacer(Modifier.height(LocalBottomChromeHeight.current + 28.dp))
    }
}

/** Under the field while one types: what kind of a line it is, and a few to start from. */
@Composable
private fun Hints(ui: AssistantUi, pad: Dp, top: Dp, shown: () -> Float, onMode: (AssistantMode) -> Unit, onAsk: (String) -> Unit, onClose: () -> Unit) {
    val c = MusixTheme.colors
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown() }.pointerTap(onClose)) {
        Column(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = top)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistantMode.entries.forEach { m ->
                    val on = m == ui.mode
                    Box(Modifier.height(44.dp).pressable(role = Press.Chip, haptic = HapticCue.Press) { onMode(m) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.height(40.dp).background(if (on) c.text else c.text.copy(alpha = .07f), RoundedCornerShape(20.dp)).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
                            Text(m.label, style = MusixTheme.text.label.copy(fontSize = 14.sp, color = if (on) c.bg else c.textMuted))
                        }
                    }
                }
            }
            val examples = ui.front?.examples?.get(ui.mode.key).orEmpty()
            val entry = rememberEntry(ui.mode)
            Spacer(Modifier.height(10.dp))
            examples.take(4).forEachIndexed { i, x ->
                Row(
                    Modifier.rise(delayMs = 60 + i * 30, distance = 12.dp, durationMs = 320, entry = entry).fillMaxWidth().heightIn(min = 54.dp)
                        .pressable(role = Press.Row) { onAsk(x) }
                        .drawBehind { drawLine(c.border, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(x, Modifier.weight(1f).padding(vertical = 8.dp), style = MusixTheme.text.reading.copy(fontSize = 16.sp, lineHeight = 1.3.em, color = c.text))
                    Icon(MusixIcons.ChevronRight, null, Modifier.size(17.dp), tint = c.textSubtle)
                }
            }
        }
    }
}

// ── the answer ──────────────────────────────────────────────────────────────

private fun titleSize(text: String): Float = when { text.length <= 44 -> 24f; text.length <= 90 -> 20f; else -> 17f }

@Composable
private fun Answer(
    ui: AssistantUi, turn: ThreadTurn, room: Room, pad: Dp, top: Dp, thinking: Boolean, skip: Int,
    onSettled: (Boolean) -> Unit, onScreen: () -> Unit, body: @Composable () -> Unit,
) {
    val c = MusixTheme.colors
    val chrome = LocalBottomChromeHeight.current
    val density = LocalDensity.current
    val centred = thinking && ui.thread.size == 1
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().pointerTap(onScreen).nestedScroll(room.answerPull).graphicsLayer { translationY = room.answerPull.over }
                .verticalScroll(room.answerScroll, overscrollEffect = null),
        ) {
            // one row on one axis: back (over the page), the name, the orb
            val size = titleSize(turn.query)
            Row(Modifier.fillMaxWidth().padding(start = pad + 52.dp, end = pad - 4.dp, top = top + 2.dp).onPlaced { room.rowAt = it.positionInParent().y + it.size.height / 2f }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    turn.query,
                    Modifier.weight(1f).semantics { heading() }.onPlaced { room.titleAt = it }.graphicsLayer {
                        val f = room.flight(size)
                        if (f != null) { transformOrigin = TransformOrigin(0f, 0f); translationX = f.first; translationY = f.second; scaleX = f.third; scaleY = f.third }
                        alpha = if (room.word != null) 1f else unit((room.t.value - .3f) / .5f)
                    },
                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.heading.copy(fontSize = size.sp, lineHeight = 1.14.em, letterSpacing = (-.032).em, lineBreak = LineBreak.Heading, color = c.text),
                )
                Spacer(Modifier.size(Room.SEAT.dp).onPlaced { s -> s.parentLayoutCoordinates?.let { row -> room.seat = Offset(row.positionInParent().x + s.positionInParent().x + s.size.width / 2f, row.positionInParent().y + s.positionInParent().y + s.size.height / 2f) } })
            }
            Box(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 10.dp).graphicsLayer { alpha = room.come }) {
                // an answer to «Спросить ещё» takes the place of the one before it
                AnimatedContent(turn.id, transitionSpec = { fadeIn(tween(220, 80)) togetherWith fadeOut(tween(140)) }, label = "answer") { id ->
                    if (id == turn.id && !thinking) body() else if (id == turn.id && !centred) StageLine(ui.stage, Modifier.padding(top = 34.dp)) else Spacer(Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(chrome + if (turn.follows) 96.dp else 34.dp))
        }
        if (centred) StageLine(ui.stage, Modifier.align(Alignment.TopCenter).padding(horizontal = pad).offset { val s = room.work(); IntOffset(0, (s.y + s.z / 2f + 24.dp.toPx()).roundToInt()) }.graphicsLayer { alpha = room.come })
        val bottom = max(with(density) { WindowInsets.ime.getBottom(density).toDp() }.value, chrome.value).dp
        WorkingTip(thinking, ui.statsPhrases, ui.tipSeed, orbColorFor(ui.orb ?: DotOrbState.Working), Modifier.align(Alignment.BottomCenter).padding(start = pad, end = pad, bottom = bottom + 16.dp))
    }
}

/** What stands over the answer: it reads the answer through its glass, so it is drawn outside it. */
@Composable
private fun BoxScope.AnswerChrome(ui: AssistantUi, turn: ThreadTurn, room: Room, ground: com.kyant.backdrop.backdrops.LayerBackdrop, pad: Dp, top: Dp, onBack: () -> Unit, onInput: (String) -> Unit, onSend: () -> Unit) {
    val scrolled by remember(room) { derivedStateOf { room.answerScroll.value > 40f * room.density && room.t.value > .8f } }
    ScrollHead(scrolled, ground, veil = MusixTheme.colors.bg.copy(alpha = .9f)) {
        Text(turn.query, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.015).em, color = glassInk()))
    }
    GlassAction(
        MusixIcons.ChevronLeft, onBack, source = ground, size = HeadHeight, description = "Назад",
        modifier = Modifier.align(Alignment.TopStart).offset {
            // on the header's axis; scrolled, it takes the place every screen's «back» has
            val k = unit(room.answerScroll.value / 26.dp.toPx())
            val half = HeadHeight.toPx() / 2f
            IntOffset(androidx.compose.ui.util.lerp((pad - 6.dp).toPx(), 8.dp.toPx(), k).roundToInt(),
                (androidx.compose.ui.util.lerp(room.rowAt + room.answerPull.over, room.top + 8.dp.toPx() + half, k) - half).roundToInt())
        }.graphicsLayer { alpha = room.come },
    )
    val density = LocalDensity.current
    val chrome = LocalBottomChromeHeight.current
    val ime = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    AnimatedVisibility(turn.follows && !turn.changing, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 3 }, exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 3 }) {
        GlassAskField(ui.input, onInput, onSend, "Спросить ещё", source = ground, modifier = Modifier.padding(start = pad - 8.dp, end = pad - 8.dp, bottom = maxOf(ime, chrome) + 10.dp).graphicsLayer { alpha = room.come }, enabled = !ui.asleep)
    }
}
