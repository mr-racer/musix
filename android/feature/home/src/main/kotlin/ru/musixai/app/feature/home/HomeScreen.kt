package ru.musixai.app.feature.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import ru.musixai.app.core.designsystem.LocalBottomChromeHeight
import ru.musixai.app.core.designsystem.LocalStageHeight
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.bleed
import ru.musixai.app.core.designsystem.content.CatalogSearchInput
import ru.musixai.app.core.designsystem.content.CatalogSearchResultsList
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.SearchSweepLine
import ru.musixai.app.core.designsystem.content.Skel
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.hexColor
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.Leave
import ru.musixai.app.core.designsystem.motion.LocalCoverFlight
import ru.musixai.app.core.designsystem.motion.Swap
import ru.musixai.app.core.designsystem.motion.coverSource
import ru.musixai.app.core.designsystem.motion.rememberCoverSource
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.oklch
import ru.musixai.app.core.designsystem.stageTall
import ru.musixai.app.core.designsystem.surface.GlassScene
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.MorphMenu
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.surface.rememberMorph
import ru.musixai.app.core.model.CatalogSearchResults
import ru.musixai.app.core.model.Home
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.model.Vibe
import ru.musixai.app.core.model.Weather
import ru.musixai.app.core.player.QueueMode
import kotlin.math.roundToInt

@Composable
fun HomeRoute(
    onSettings: () -> Unit,
    onArtist: (String) -> Unit = {},
    onAlbum: (String) -> Unit = {},
    vm: HomeViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    HomeScreen(ui, HomeActions(
        orb = vm::orb,
        vibe = vm::playVibe,
        settings = onSettings,
        artist = onArtist,
        album = onAlbum,
        searchQuery = vm::setSearchQuery,
        clearSearch = vm::clearSearch,
        playTrack = vm::playSearchTrack,
        listen = vm::albumDay,
        tune = vm::toggleTune,
        closeTune = vm::closeTune,
        wave = vm::setWave,
    ))
}

/** What the home's controls do (the route wires them to the view model and the navigation). */
@Immutable
class HomeActions(
    val orb: () -> Unit = {},
    val vibe: (Vibe) -> Unit = {},
    val settings: () -> Unit = {},
    val artist: (String) -> Unit = {},
    val album: (String) -> Unit = {},
    val searchQuery: (String) -> Unit = {},
    val clearSearch: () -> Unit = {},
    val playTrack: (Track) -> Unit = {},
    val listen: () -> Unit = {},
    val tune: () -> Unit = {},
    val closeTune: () -> Unit = {},
    val wave: (String, String?) -> Unit = { _, _ -> },
)

private val BRAND_BLOBS = listOf(Color(0xFF7C5BFF), Color(0xFFFF78C8), Color(0xFFE0B341), Color(0xFFB06BFF))

/**
 * The phone's home, r3 «Сцена» (2026-11-13): one screen, no scrolling — the header, the
 * vibe phrase, the hero (the membrane orb, «Поток», the «Моя волна» capsule), the вайбики
 * and the album of the day as a ticket. The hero is the only flexible block: the free height
 * flows into it, so the ticket always sits 12 dp above the mini-player. The page height picks
 * the hero's form (a compact row / a row / a centred column, [heroSpec]).
 * The search opens as a morphing panel from its button ([MorphMenu]); the wave is set by a ring that opens around the orb
 * while the page stays ([WaveRingLayer], the owner's choice of 2026-12-31).
 */
@Composable
fun HomeScreen(ui: HomeUi, a: HomeActions) {
    val home = ui.home
    val reduced = rememberReducedMotion()
    val blobs = remember(home) {
        val pals = home?.vibes?.mapNotNull { v -> v.tracks.firstOrNull()?.coverImageId?.let { home.images[it]?.palette } }.orEmpty()
        val cs = pals.flatMap { listOfNotNull(hexColor(it.vibrant), hexColor(it.dominant)) }.map { dusty(it, 58f) }
        if (cs.size >= 2) (cs + BRAND_BLOBS).take(4) else BRAND_BLOBS
    }
    val wave = remember { SkyWave() }
    val density = LocalDensity.current
    val viewHeightPx = LocalView.current.height
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var sceneBounds by remember { mutableStateOf(Rect.Zero) }
    val origin = sceneBounds.topLeft
    var heroAt by remember { mutableStateOf(Rect.Zero) }
    var pageAt by remember { mutableStateOf(Rect.Zero) }
    var searchAt by remember { mutableStateOf<Rect?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val searchFieldState = rememberTextFieldState()
    val ring = rememberWaveRing(ui.tune, a.wave, a.closeTune)
    val spot = remember(heroAt, pageAt, origin, density) { ringSpot(heroAt.translate(-origin), pageAt.translate(-origin), density.density) }
    // the neighbours step back while the ring is open; on a phone too low for it they give it their room
    val back = { mix(1f, if (spot.spills) 0f else .5f, ring.progress.coerceIn(0f, 1f)) }
    val searchMorph = rememberMorph(searchOpen, reduced)

    LaunchedEffect(searchFieldState, searchOpen) {
        if (!searchOpen) return@LaunchedEffect
        snapshotFlow { searchFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { a.searchQuery(it) }
    }
    // Reset query only after the morph panel has melted all the way back into the button
    LaunchedEffect(searchOpen, searchMorph.progress <= 0.005f) {
        if (!searchOpen && searchMorph.progress <= 0.005f) {
            if (searchFieldState.text.isNotEmpty()) searchFieldState.clearText()
            a.clearSearch()
        }
    }

    // the bars grow when a song is there to show: the page gives them the room, it does not jump
    val bottomChrome by animateDpAsState(LocalBottomChromeHeight.current, if (reduced) snap() else spring(dampingRatio = 1f, stiffness = 260f), label = "chrome")

    GlassScene(
        Modifier.fillMaxSize().onGloballyPositioned { sceneBounds = it.boundsInRoot() },
        background = { Sky(blobs, wave, reduced, Modifier.stageTall(LocalStageHeight.current)) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottomChrome)) {
            val spec = heroSpec(maxHeight.value)
            val gap = when (spec.form) { HeroForm.Compact -> 6.dp; HeroForm.Row -> 10.dp; HeroForm.Column -> 12.dp }
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 12.dp).onGloballyPositioned { val b = it.boundsInRoot(); pageAt = Rect(b.left, b.top + with(density) { 48.dp.toPx() }, b.right, b.bottom) }) {
                Header(home, searchAlpha = { searchMorph.anchorAlpha }, onSearchAt = { searchAt = it }, onSearch = { searchOpen = true }, a)
                VibePhrase(home, spec.form, Modifier.graphicsLayer { alpha = back() }.padding(top = gap))
                Hero(ui, spec, blobs, reduced, wave, ring, spot, origin, a, Modifier.weight(1f).padding(top = gap).onGloballyPositioned { heroAt = it.boundsInRoot() }.testTag("home-hero"))
                Arriving(home == null, home?.takeIf { it.vibes.isNotEmpty() }, { h -> h.vibes.take(6).map { it.id } }, 70, Modifier.bleed(16.dp).graphicsLayer { alpha = back() }, ghost = { VibesGhost(Modifier.padding(top = gap)) }) { h ->
                    Vibes(h, a.vibe, Modifier.padding(top = gap))
                }
                Arriving(home == null, home?.dayAlbum, { it.albumId to it.day }, 140, Modifier.graphicsLayer { alpha = back() }, ghost = { TicketGhost(spec.form == HeroForm.Compact, Modifier.padding(top = gap)) }) { d ->
                    val p = ui.player
                    val ids = remember(d) { d.tracks.map { it.id }.toSet() }
                    val playingAlbum = p.mode == QueueMode.LIST && p.trackId in ids
                    AlbumTicket(
                        d, d.coverImageId?.let { home?.images?.get(it) }, dense = spec.form == HeroForm.Compact, extraHeard = ui.heard,
                        albumPlaying = playingAlbum, isPlaying = p.isPlaying, currentTrackId = p.trackId, reduced = reduced,
                        onListen = a.listen, onOpen = { a.album(d.albumId) }, modifier = Modifier.padding(top = gap).testTag("home-ticket"),
                    )
                }
            }
        }
        WaveRingLayer(ring, spot, blobs[0], ui.tune.error, a.closeTune)
        val anchorRootTop = searchAt?.top ?: origin.y
        val anchorLocalTop = (anchorRootTop - origin.y).coerceAtLeast(0f)
        val marginPx = with(density) { 18.dp.toPx() }
        val bottomChromePx = with(density) { bottomChrome.toPx() }
        val maxInScenePx = if (sceneBounds.height > 0f) (sceneBounds.height - anchorLocalTop - marginPx - bottomChromePx) else Float.MAX_VALUE
        val maxAboveImePx = if (viewHeightPx > 0 && imeBottomPx > 0) {
            (viewHeightPx - imeBottomPx - anchorRootTop - with(density) { 12.dp.toPx() })
        } else {
            Float.MAX_VALUE
        }
        val maxPanelDp = with(density) { minOf(maxInScenePx, maxAboveImePx).toDp() }
        val maxResultsHeight = (maxPanelDp - 60.dp).coerceIn(148.dp, 400.dp)

        MorphMenu(
            morph = searchMorph,
            anchor = searchAt?.translate(-origin),
            onClose = { searchOpen = false },
            radiusFrom = 20.dp,
            radiusTo = 24.dp,
            scrim = 0.38f,
            glass = GlassTone.Deep,
        ) {
            HomeSearchPanel(
                open = searchOpen,
                fieldState = searchFieldState,
                results = ui.searchResults,
                maxResultsHeight = maxResultsHeight,
                reduced = reduced,
                onArtist = { id -> searchOpen = false; a.artist(id) },
                onAlbum = { id -> searchOpen = false; a.album(id) },
                onTrack = a.playTrack,
            )
        }
    }
}

/** «MusiX  +4° · ясно      (⌕) (⚙)»: the search and the settings, 48 each (the library is a tab). */
@Composable
private fun Header(home: Home?, searchAlpha: () -> Float, onSearchAt: (Rect) -> Unit, onSearch: () -> Unit, a: HomeActions) {
    val c = MusixTheme.colors
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(buildAnnotatedString {
            append("Musi")
            withStyle(SpanStyle(color = oklch(62f, 0.2f, 275f))) { append("X") }
        }, style = MusixTheme.type.body.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em, color = c.text))
        // the weather takes what the buttons leave and ellipsizes on a narrow phone
        Box(Modifier.weight(1f).padding(start = 10.dp)) {
            Arriving(home == null, home?.weather?.let(::weatherLine)?.takeIf { it.isNotEmpty() }, { it }, 0, contentAlignment = Alignment.CenterStart, ghost = { Skel(Modifier.size(86.dp, 13.dp), radius = 5.dp) }) {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.type.body.copy(fontSize = 13.sp, color = c.textMuted))
            }
        }
        Box(Modifier.size(48.dp).pressable(onClick = onSearch).semantics { contentDescription = "Поиск" }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(40.dp).onGloballyPositioned { onSearchAt(it.boundsInRoot()) }.graphicsLayer { alpha = searchAlpha() },
                contentAlignment = Alignment.Center) { Icon(MusixIcons.Search, null, Modifier.size(18.dp), tint = c.textMuted) }
        }
        Box(Modifier.size(48.dp).pressable(onClick = a.settings).semantics { contentDescription = "Настройки" }, contentAlignment = Alignment.Center) {
            Icon(MusixIcons.Settings, null, Modifier.size(19.dp), tint = c.textMuted)
        }
    }
}

internal fun weatherLine(w: Weather): String {
    val kind = when (w.kind) { "clear" -> "ясно"; "cloudy" -> "облачно"; "rain" -> "дождь"; "snow" -> "снег"; else -> null }
    val t = w.temperatureC?.roundToInt()?.let { if (it > 0) "+$it°" else if (it < 0) "−${-it}°" else "0°" }
    return listOfNotNull(t, kind).joinToString(" · ")
}

/**
 * A block of the page whose words and pictures come with the home. While they are on the way ([waiting])
 * its place is held by [ghost], so nothing under or over it moves when they land; then the ghost gives way
 * and the block comes in, each [delayMs] after the ones above it: one arrival, top to bottom, not four
 * pops. A home kept from the last time is there before the ghost would show (it waits a moment itself).
 * A fresh answer with other words ([key]) changes places with the old one the same way.
 */
@Composable
private fun <T : Any> Arriving(
    waiting: Boolean, value: T?, key: (T) -> Any?, delayMs: Int, modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart, ghost: @Composable () -> Unit, content: @Composable (T) -> Unit,
) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        value, modifier,
        transitionSpec = {
            if (reduced) fadeIn(tween(120)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) { _, _ -> snap() }
            else (fadeIn(tween(460, delayMs, Arrive)) + slideInVertically(tween(560, delayMs, Arrive)) { minOf(it / 6, 40) }) togetherWith
                fadeOut(tween(200, easing = Leave)) using SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 1f, stiffness = 260f) }
        },
        contentAlignment = contentAlignment, contentKey = { v -> v?.let(key) }, label = "arriving",
    ) { v ->
        if (v != null) content(v)
        else if (waiting) {
            val shown = remember { Animatable(0f) }
            LaunchedEffect(Unit) { delay(GHOST_AFTER_MS); shown.animateTo(1f, tween(260)) }
            Box(Modifier.graphicsLayer { alpha = shown.value }) { ghost() }
        }
    }
}

/** A kept home is read well within this: its placeholders would only flash. */
private const val GHOST_AFTER_MS = 180L

/** Where the chips will stand. */
@Composable
private fun VibesGhost(modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp).height(48.dp).clipToBounds().horizontalScroll(rememberScrollState(), enabled = false), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (w in listOf(172, 148, 160)) Skel(Modifier.size(w.dp, 48.dp), radius = 24.dp)
    }
}

/** Where the album of the day will stand: the ticket's own height and its inner lines. */
@Composable
private fun TicketGhost(dense: Boolean, modifier: Modifier) {
    val cover = if (dense) 56.dp else 72.dp
    val text = with(LocalDensity.current) { (if (dense) 14.sp else 15.sp).toDp() * 1.3f * 2 }
    Box(modifier.fillMaxWidth()) {
        Skel(Modifier.matchParentSize(), radius = 22.dp)
        Column(Modifier.padding(start = if (dense) 12.dp else 14.dp, end = 14.dp, top = if (dense) 12.dp else 14.dp, bottom = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Skel(Modifier.size(cover), radius = 12.dp)
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Skel(Modifier.size(96.dp, 10.dp), radius = 4.dp)
                    Skel(Modifier.size(150.dp, 14.dp), radius = 5.dp)
                    if (!dense) Skel(Modifier.size(118.dp, 10.dp), radius = 4.dp)
                }
            }
            Spacer(Modifier.height((if (dense) 6.dp else 8.dp) + text + 48.dp))
        }
    }
}

@Composable
private fun VibePhrase(home: Home?, form: HeroForm, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    Column(modifier) {
        if (form != HeroForm.Compact) Text("Твой вайб", style = MusixTheme.type.body.copy(fontSize = 13.sp, color = c.textMuted))
        // the phrase shows whole: a size steps down before an ellipsis cuts it (a tall page
        // also has a third line); only a phrase too long for the smallest size is cut
        val sizes = when (form) { HeroForm.Compact -> listOf(22.sp, 20.sp); HeroForm.Row -> listOf(24.sp, 22.sp); HeroForm.Column -> listOf(27.sp, 24.sp, 22.sp) }
        val lines = if (form == HeroForm.Column) 3 else 2
        val base = MusixTheme.type.body.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.18.em, letterSpacing = (-0.01).em, color = c.text)
        Arriving(home == null, home?.let { it.wavePhrase ?: "Начнём с разведки" }, { it }, 0, Modifier.fillMaxWidth(), ghost = {
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Skel(Modifier.fillMaxWidth(0.78f).height(24.dp)); Spacer(Modifier.height(8.dp)); Skel(Modifier.fillMaxWidth(0.5f).height(24.dp))
            }
        }) { text ->
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val measurer = rememberTextMeasurer()
                val width = constraints.maxWidth
                val size = remember(text, width, form, base) {
                    sizes.firstOrNull { s ->
                        !measurer.measure(text, base.copy(fontSize = s), maxLines = lines, constraints = Constraints(maxWidth = width)).hasVisualOverflow
                    } ?: sizes.last()
                }
                Text(text, Modifier.testTag("home-phrase"), maxLines = lines, overflow = TextOverflow.Ellipsis, style = base.copy(fontSize = size))
            }
        }
    }
}

/** The orb, «Поток» and the capsule — a row, or a centred column on a tall page. As the ring opens, the orb goes to its
 *  middle and the title and the capsule leave their place to it. */
@Composable
private fun Hero(ui: HomeUi, spec: HeroSpec, blobs: List<Color>, reduced: Boolean, wave: SkyWave, ring: WaveRingState, spot: RingSpot, origin: Offset, a: HomeActions, modifier: Modifier) {
    val c = MusixTheme.colors
    val p = ui.player
    val live = p.mode == QueueMode.STREAM && p.trackId != null
    // the tap landed, the wave is still being built: a spinner until it plays (12 s at most)
    var launching by remember { mutableStateOf(false) }
    LaunchedEffect(launching, live && p.isPlaying) {
        if (launching) { if (live && p.isPlaying) launching = false else { delay(12_000); launching = false } }
    }
    val loading = launching || (live && p.buffering && !p.isPlaying)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val l = heroLayout(spec, maxHeight.value)
        val orb = l.orb.dp
        val title = ui.tune.error?.takeIf { !ui.tune.open } ?: when { live && p.isPlaying -> "Поток играет"; live -> "Поток на паузе"; else -> "Включить Поток" }
        val orbView = @Composable {
            var rest by remember { mutableStateOf(Offset.Zero) }
            Box(
                Modifier.size(orb).testTag("home-orb").onGloballyPositioned { rest = it.boundsInRoot().center }.graphicsLayer {
                    val g = ring.progress
                    if (g == 0f) return@graphicsLayer
                    translationX = (spot.center.x + origin.x - rest.x) * g
                    translationY = (spot.center.y + origin.y - rest.y) * g
                    scaleX = mix(1f, RING_ORB * spot.unit / size.width, g); scaleY = scaleX
                },
                contentAlignment = Alignment.Center,
            ) {
                MembraneOrb(orb, blobs, playing = live && p.isPlaying, loading = loading,
                    progress = if (p.durationMs > 0) p.positionMs.toFloat() / p.durationMs else 0f, reduced = reduced,
                    onTap = { if (!live) launching = true; a.orb() }, onLaunch = { wave.fire(it) })
            }
        }
        val titleView = @Composable {
            Swap(title, Modifier.graphicsLayer { alpha = (1f - ring.progress * 3f).coerceIn(0f, 1f) }, contentAlignment = if (l.column) Alignment.TopCenter else Alignment.TopStart) {
                Text(it, maxLines = 1, style = MusixTheme.type.body.copy(fontSize = if (spec.form == HeroForm.Compact) 18.sp else 20.sp, fontWeight = FontWeight.Medium, color = c.text))
            }
        }
        val capsuleView = @Composable {
            // it names a choice: until the phone has read it, it does not claim «Микс»
            val known by animateFloatAsState(if (ui.ready) 1f else 0f, tween(320), label = "known")
            WaveCapsule(ui.tune, enabled = ui.ready && !ui.tune.open, onOpen = a.tune, Modifier.graphicsLayer {
                alpha = (1f - ring.progress * 2.6f).coerceIn(0f, 1f) * known
                translationY = 30.dp.toPx() * ring.progress.coerceIn(0f, 1f)
            }.testTag("home-capsule"))
        }
        if (l.column) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                orbView()
                Spacer(Modifier.height(14.dp))
                titleView()
                Spacer(Modifier.height(12.dp))  // 16 to the capsule's glass: its target adds 4
                capsuleView()
            }
        } else {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                orbView()
                Spacer(Modifier.width(18.dp))
                Column {
                    titleView()
                    Spacer(Modifier.height(6.dp))  // 10 to the glass
                    capsuleView()
                }
            }
        }
    }
}

/** One row of chips, 48 high: a stack of two or three covers and the name. The only
 *  sideways scroll on the screen. */
@Composable
private fun Vibes(home: Home, play: (Vibe) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().testTag("home-vibes")) {
        Row(Modifier.fillMaxWidth().testTag("home-vibes-scroll").horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (v in home.vibes.take(6)) VibeChip(v, home, play)
        }
    }
}

@Composable
private fun VibeChip(v: Vibe, home: Home, play: (Vibe) -> Unit) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val shape = RoundedCornerShape(999.dp)
    val covers = v.tracks.distinctBy { it.albumId ?: it.id }.take(3)
    val flight = LocalCoverFlight.current
    val firstSrc = rememberCoverSource()
    Row(
        // clear glass (the owner, 2026-11-15): a button, nothing to read but its name
        Modifier.height(48.dp)
            .liquidGlass(shape, GlassTone.Chip)
            .clip(shape)
            .pressable {
                // the first song's cover flies to the mini-player: it is the one the bar will show
                if (covers.isNotEmpty()) flight?.launch(firstSrc, 8.dp)
                play(v)
            }.padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width((32 + (covers.size - 1).coerceAtLeast(0) * 12).dp).height(32.dp)) {
            covers.forEachIndexed { i, t ->
                val src = if (i == 0) Modifier.coverSource(firstSrc).testTag("vibe-cover-${v.id}") else Modifier
                Cover(t.coverImageId?.let { home.images[it] }, t.title, t.artist, Modifier.offset(x = (i * 12).dp).then(src), size = 32.dp, radius = 8.dp, develop = true)
            }
        }
        Text(v.name ?: covers.firstOrNull()?.genre ?: "Вайб", Modifier.padding(start = 10.dp).widthIn(max = 170.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MusixTheme.type.body.copy(fontSize = 14.sp, color = c.text))
    }
}

/**
 * The library search panel the round button morphs into: synchronous [TextFieldState] input on top,
 * a luminous optical sweep hairline, and progressive results smoothly unfolding below without AI
 * clutter or navigation to a legacy search page.
 */
@Composable
private fun HomeSearchPanel(
    open: Boolean,
    fieldState: androidx.compose.foundation.text.input.TextFieldState,
    results: CatalogSearchResults,
    maxResultsHeight: Dp,
    reduced: Boolean,
    onArtist: (String) -> Unit,
    onAlbum: (String) -> Unit,
    onTrack: (Track) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val haptics = LocalMusixHaptics.current
    LaunchedEffect(open) {
        if (open) {
            delay(130)
            runCatching { focus.requestFocus() }
        }
    }
    // nothing typed and nothing to offer (a new account has no favourites yet): the field stands alone
    val hasDrawerContent = results.query.isNotEmpty() || results.artists.isNotEmpty() || results.albums.isNotEmpty() || results.tracks.isNotEmpty()

    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (open && !reduced) {
                    Modifier.animateContentSize(spring(dampingRatio = 0.96f, stiffness = 360f))
                } else {
                    Modifier
                }
            )
            .padding(top = 4.dp, bottom = if (hasDrawerContent) 6.dp else 4.dp),
    ) {
        CatalogSearchInput(
            state = fieldState,
            loading = results.loading,
            focusRequester = focus,
            modifier = Modifier.padding(start = 16.dp, end = 10.dp),
            onSubmit = {
                results.artists.firstOrNull()?.let { onArtist(it.id); return@CatalogSearchInput }
                results.albums.firstOrNull()?.let { onAlbum(it.id); return@CatalogSearchInput }
                results.tracks.firstOrNull()?.let {
                    haptics.perform(HapticCue.Press, fromUser = true)
                    onTrack(it.track)
                }
            },
        )
        if (hasDrawerContent) {
            SearchSweepLine(
                loading = results.loading,
                visible = true,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            CatalogSearchResultsList(
                results = results,
                onArtist = onArtist,
                onAlbum = onAlbum,
                onTrack = onTrack,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxResultsHeight),
                bottomAligned = false,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

private fun dusty(c: Color, lightness: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
    return Color.hsl(hsv[0], hsv[1].coerceIn(0.36f, 0.6f), lightness / 100f)
}


