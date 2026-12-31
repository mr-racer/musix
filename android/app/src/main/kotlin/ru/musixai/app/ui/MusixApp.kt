package ru.musixai.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import ru.musixai.app.core.data.AssistantTurns
import ru.musixai.app.core.data.AuthRepository
import ru.musixai.app.core.data.Entry
import ru.musixai.app.core.designsystem.LocalBottomChromeHeight
import ru.musixai.app.core.designsystem.LocalPageCovered
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.player.PlayerController
import ru.musixai.app.feature.auth.LoginRoute
import ru.musixai.app.feature.home.HomeRoute
import ru.musixai.app.core.designsystem.motion.CoverFlight
import ru.musixai.app.core.designsystem.motion.CoverFlightLayer
import ru.musixai.app.core.designsystem.LocalStageHeight
import ru.musixai.app.core.designsystem.motion.LocalCoverFlight
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassScene
import kotlin.math.abs
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import ru.musixai.app.feature.player.PlayerRoute
import ru.musixai.app.feature.player.PlayerFold
import ru.musixai.app.feature.player.LocalPlayerFold
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import ru.musixai.app.feature.library.HistoryRoute
import ru.musixai.app.feature.library.LibraryRoute
import ru.musixai.app.feature.library.PlaylistRoute
import ru.musixai.app.feature.artist.ArtistRoute
import ru.musixai.app.feature.artist.AlbumHost
import ru.musixai.app.feature.artist.AlbumLayer
import ru.musixai.app.feature.artist.LocalAlbums
import ru.musixai.app.core.designsystem.motion.FlightKey
import androidx.compose.runtime.movableContentOf
import ru.musixai.app.feature.artist.rememberAlbumHost
import ru.musixai.app.core.designsystem.motion.FlightLayer
import ru.musixai.app.core.designsystem.motion.FlightSources
import ru.musixai.app.core.designsystem.motion.LocalFlightSources
import androidx.navigation.toRoute
import ru.musixai.app.feature.settings.SettingsRoute
import ru.musixai.app.feature.imports.ImportRoute
import ru.musixai.app.feature.upload.UploadRoute
import ru.musixai.app.feature.quiz.GameRoute
import ru.musixai.app.feature.stats.StatsRoute
import ru.musixai.app.feature.assistant.AssistantRoute
import ru.musixai.app.core.designsystem.legacy.SegmentOption
import ru.musixai.app.core.designsystem.legacy.Segmented
import androidx.compose.foundation.layout.statusBarsPadding
import javax.inject.Inject
import androidx.navigation.navDeepLink
import ru.musixai.app.core.designsystem.surface.LocalToasts
import ru.musixai.app.core.designsystem.surface.SheetHost
import ru.musixai.app.core.designsystem.surface.ToastHost
import ru.musixai.app.core.designsystem.surface.rememberToasts
import ru.musixai.app.feature.catalog.CatalogRoute
import androidx.compose.animation.AnimatedContentScope
import ru.musixai.app.core.designsystem.motion.PageDirection
import ru.musixai.app.core.designsystem.motion.PageFocus
import ru.musixai.app.core.designsystem.motion.pageFocusBlur
import ru.musixai.app.core.designsystem.motion.rememberPageFocus

// type-safe routes (Navigation 2.8+): the tabs, then the pushed screens
@Serializable data object HomeDest
@Serializable data object AssistantDest
@Serializable data object LibraryDest
@Serializable data object QuizDest
@Serializable data class ArtistDest(val id: String)
@Serializable data class PlaylistDest(val id: String)
@Serializable data object SettingsDest
@Serializable data object ImportDest
@Serializable data object UploadDest
@Serializable data object CatalogDest
@Serializable data object HistoryDest

@HiltViewModel
class AppViewModel @Inject constructor(
    auth: AuthRepository,
    val player: PlayerController,
    val updates: AppUpdates,
    val assistantTurns: AssistantTurns,
    private val prefetch: ru.musixai.app.feature.player.PlayerPrefetch,
    private val shelves: ru.musixai.app.core.data.ShelfRepository,
    private val shelfCovers: ru.musixai.app.feature.library.ShelfWarmup,
    private val home: ru.musixai.app.core.data.HomeRepository,
    private val assistant: ru.musixai.app.feature.assistant.AssistantWarmup,
) : ViewModel() {
    /** The library has a shelf the listener has not seen: a dot on its icon. */
    val newShelf = shelves.unseen.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val entry = auth.entry.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    // Distinct track presence & transitions only — never recomposes the shell on 4 Hz positionMs ticks
    val hasTrack = player.state.map { it.trackId != null }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, player.state.value.trackId != null)
    val trackActivity = player.state.map { it.trackId to it.isPlaying }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, player.state.value.trackId to player.state.value.isPlaying)

    init {
        viewModelScope.launch { auth.signedIn.collect { if (it) { runCatching { updates.check() }; prefetch.start(viewModelScope) } } }
        viewModelScope.launch { auth.signedIn.collect { if (it) runCatching { home.prime() } } }
        shelves.follow(viewModelScope)
        viewModelScope.launch { auth.signedIn.collectLatest { if (it) shelfCovers.follow() } }
    }

    /** While the app is in front: the assistant's page is at hand before its tab is opened. */
    suspend fun keepWarm() = assistant.follow()

    fun install(r: ru.musixai.app.core.data.Release) = viewModelScope.launch { runCatching { updates.install(r) }.onFailure { updates.progress.value = "Не удалось: ${it.message}" } }
}

/** The root: the login flow until a session exists, then the app shell. */
@Composable
fun MusixApp(vm: AppViewModel = hiltViewModel()) {
    val entry by vm.entry.collectAsStateWithLifecycle()
    val window = androidx.activity.compose.LocalActivity.current?.window
    if (window != null && (entry == Entry.Login || entry == Entry.FirstMusic)) {
        val dark = MusixTheme.isDark
        DisposableEffect(window, dark) {
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            val previous = bars.isAppearanceLightStatusBars
            bars.isAppearanceLightStatusBars = !dark
            onDispose { bars.isAppearanceLightStatusBars = previous }
        }
    }
    when (entry) {
        null -> Box(Modifier.fillMaxSize().background(MusixTheme.colors.bg))
        Entry.Login -> LoginRoute()
        Entry.FirstMusic -> FirstMusic()
        Entry.Home -> Shell(vm)
    }
}

/** Three bottom-dock tabs. «Игра дня» (QuizDest) is no tab: it opens over the assistant, without the bars. */
private val TAB_ROUTES = listOf(HomeDest::class, AssistantDest::class, LibraryDest::class)

/** The tab the current screen belongs to: the nearest tab root under it in the back stack
 *  (an artist opened from the library is still the library tab). */
internal fun NavHostController.currentTab(): kotlin.reflect.KClass<*>? =
    currentBackStack.value.lastOrNull { e -> TAB_ROUTES.any { e.destination.hasRoute(it) } }
        ?.let { e -> TAB_ROUTES.first { e.destination.hasRoute(it) } }

/** A tab press. The same tab again = back to its root: the save/restore pair would pop the
 *  nested screens and put them straight back, so «Главная» seemed to do nothing. Another
 *  tab = the usual switch, each tab keeping its own stack. */
internal fun NavHostController.toTab(dest: Any) {
    val here = currentBackStack.value.lastOrNull { e -> TAB_ROUTES.any { e.destination.hasRoute(it) } }
    if (here != null && here.destination.hasRoute(dest::class)) {
        popBackStack(here.destination.id, inclusive = false)
        return
    }
    navigate(dest) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        // «Главная» lands on the home root itself. Restoring its saved stack brought back
        // whatever had been pushed over it (the library opened from the home card), so the
        // button seemed dead from the library (the owner, 2026-10-02).
        restoreState = dest !is HomeDest
    }
}

@Composable
private fun Shell(vm: AppViewModel) {
    LaunchedEffect(Unit) { vm.player.connect() }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { vm.keepWarm() } }
    val nav = rememberNavController()
    val newShelf by vm.newShelf.collectAsStateWithLifecycle()
    // a link while the app is open (singleTask: it arrives as a new intent) — musix://catalog
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
    DisposableEffect(activity, nav) {
        val listener = androidx.core.util.Consumer<android.content.Intent> { if (it.data != null) nav.handleDeepLink(it) }
        activity?.addOnNewIntentListener(listener)
        onDispose { activity?.removeOnNewIntentListener(listener) }
    }
    // the player folds into the mini player and unfolds out of it (round 2 of the phone player): one value, 0 open … 1 folded
    val fold = remember { PlayerFold() }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val foldScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (playerOpen) fold.snap(false) }
    LaunchedEffect(fold) { snapshotFlow { fold.p.targetValue < 0.5f }.collect { playerOpen = it } }
    val openPlayer: () -> Unit = { foldScope.launch { fold.to(false) } }
    val entry by nav.currentBackStackEntryAsState()
    val tab = remember(entry) { nav.currentTab() }
    val isHomeRoot = remember(entry) { entry?.destination?.hasRoute(HomeDest::class) == true }
    // «Игра дня» has the whole screen: the bars step down out of it and come back after it
    val bare = remember(entry) { entry?.destination?.hasRoute(QuizDest::class) == true }
    val hasTrack by vm.hasTrack.collectAsStateWithLifecycle()
    val trackActivity by vm.trackActivity.collectAsStateWithLifecycle()
    val assistantBusy by vm.assistantTurns.busy.collectAsStateWithLifecycle()
    val completedSeq by vm.assistantTurns.completedSeq.collectAsStateWithLifecycle()
    var seenSeq by rememberSaveable { mutableIntStateOf(completedSeq) }
    LaunchedEffect(tab, completedSeq) {
        if (tab == AssistantDest::class) seenSeq = completedSeq
    }
    val assistantReady = !assistantBusy && completedSeq > seenSeq && tab != AssistantDest::class

    // a cover that starts playing flies into the mini-player's cover (r3 §5.5); before anything
    // has played there is no bar yet, so the dock is where its cover will stand inside the monolith
    val flight = remember { CoverFlight() }
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    // sheets (one at a time, over everything) and the stack of toasts (above the mini-player)
    val toasts = rememberToasts()
    // «что коснулся, то и летит»: the spots of every screen and the flyers over them; the album over the screens
    val sources = remember { FlightSources() }
    val albums = rememberAlbumHost()
    // the album out of the player folds the player away only when the listener goes on to the artist
    albums.releasePlayer = { foldScope.launch { fold.snap(true) } }

    // Scroll-driven tuck of the lower 3-icon rail (mini-player always remains active; Home never tucks)
    var navTucked by remember { mutableStateOf(false) }
    LaunchedEffect(entry?.id, albums.isOpen) { navTucked = false }
    val effectiveTucked = navTucked && !(isHomeRoot && !albums.isOpen)

    // Presence-gated DotOrb cadence: alive during interaction + 5 s after (and whenever AI thinks),
    // smoothly decelerating to 0 fps at idle rest so LTPO OLED drops to 1 Hz with zero battery waste.
    var activityEpoch by remember { mutableIntStateOf(0) }
    LaunchedEffect(entry?.id, trackActivity) { activityEpoch++ }
    var orbAwake by remember { mutableStateOf(true) }
    LaunchedEffect(activityEpoch) {
        orbAwake = true
        delay(5_000L)
        orbAwake = false
    }
    val orbSpeed by animateFloatAsState(
        targetValue = when {
            assistantBusy -> 1f
            orbAwake -> 0.62f
            else -> 0f
        },
        animationSpec = tween(900),
        label = "shellOrbSpeed",
    )
    val playerMostlyOpen by remember { derivedStateOf { fold.p.value < 0.08f } }
    val pageCovered = remember(fold, albums) { { fold.p.value < 0.08f || albums.isOpen } }
    val orbPaused = reducedMotion || playerMostlyOpen || (!assistantBusy && orbSpeed < 0.02f)

    val downThresholdPx = with(density) { 28.dp.toPx() }
    val upThresholdPx = with(density) { 10.dp.toPx() }
    val onHomeRef = androidx.compose.runtime.rememberUpdatedState(isHomeRoot && !albums.isOpen)
    val dockNestedScroll = remember(downThresholdPx, upThresholdPx) {
        object : NestedScrollConnection {
            private var accY = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (onHomeRef.value || fold.p.value < 0.99f) {
                    accY = 0f
                    return Offset.Zero
                }
                if (abs(consumed.y) > abs(consumed.x) && abs(consumed.y) > 0.5f) {
                    activityEpoch++
                    if ((consumed.y > 0f && accY < 0f) || (consumed.y < 0f && accY > 0f)) accY = 0f
                    accY += consumed.y
                    if (accY < -downThresholdPx) {
                        navTucked = true
                        accY = 0f
                    } else if (accY > upThresholdPx) {
                        navTucked = false
                        accY = 0f
                    }
                } else if (available.y > 1.5f && source == NestedScrollSource.UserInput) {
                    navTucked = false
                    accY = 0f
                }
                return Offset.Zero
            }
        }
    }

    // one album layer, in one of two places (its state goes along): over the screens under the mini player,
    // or over the open player when it came out of the player's cover — and back folds it into that cover
    val albumLayer = remember(nav) {
        movableContentOf {
            AlbumLayer(
                albums,
                currentArtist = { nav.currentBackStackEntry?.takeIf { it.destination.hasRoute(ArtistDest::class) }?.toRoute<ArtistDest>()?.id },
                onArtist = { nav.navigate(ArtistDest(it)) },
            )
        }
    }
    val navBarsBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val bottomChromeDp = navBarsBottomDp + if (bare) 0.dp else MonolithBottomMargin + 6.dp + monolithBodyHeight(hasTrack, effectiveTucked)
    val barsDown = animateFloatAsState(if (bare) 1f else 0f, if (reducedMotion) tween(0) else MusixSprings.of(.42f), label = "bars")

    CompositionLocalProvider(LocalCoverFlight provides flight, LocalToasts provides toasts, LocalPlayerFold provides fold,
        LocalFlightSources provides sources, LocalAlbums provides albums) { SheetHost { Box(
        Modifier
            .fillMaxSize()
            .background(MusixTheme.colors.bg)
            .onSizeChanged { fold.height = it.height.toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    activityEpoch++
                }
            },
    ) {
        // the page behind the player comes forward as it folds away
        var stage by remember { mutableIntStateOf(0) }
        GlassScene(
            Modifier
                .fillMaxSize()
                .onSizeChanged { stage = it.height }
                .nestedScroll(dockNestedScroll)
                .graphicsLayer {
                    val e = fold.p.value.coerceIn(0f, 1f)
                    if (e < 1f) { val k = 0.94f + 0.06f * e; scaleX = k; scaleY = k; alpha = 0.35f + 0.65f * e }
                },
            background = {
                Box(Modifier.fillMaxSize().background(MusixTheme.colors.bg)) {
                    // the page under an open album steps back and dims (the album's «drawBack»)
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        val b = albums.back.coerceIn(0f, 1f)
                        if (b > 0.001f) { val k = 1f - 0.04f * b; scaleX = k; scaleY = k; alpha = 1f - 0.5f * b }
                    }) {
                        CompositionLocalProvider(
                            LocalStageHeight provides stage,
                            LocalBottomChromeHeight provides bottomChromeDp,
                            LocalPageCovered provides pageCovered,
                        ) {
                            Routes(nav, albums, openPlayer = openPlayer, install = vm::install)
                        }
                    }
                    if (!albums.overPlayer) {
                        CompositionLocalProvider(LocalBottomChromeHeight provides bottomChromeDp) {
                            albumLayer()
                        }
                    }
                }
            },
        ) {
            ToastHost(toasts, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomChromeDp + 6.dp))
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = MonolithBottomMargin)
                    .graphicsLayer {
                        val e = fold.p.value.coerceIn(0f, 1f)
                        alpha = ((e - 0.45f) / 0.5f).coerceIn(0f, 1f)
                        translationY = (1f - e) * 22.dp.toPx() + barsDown.value * (size.height + navBarsBottomDp.toPx() + MonolithBottomMargin.toPx() + 24.dp.toPx())
                    },
            ) {
                BottomMonolith(
                    tab = tab,
                    hasTrack = hasTrack,
                    tucked = effectiveTucked,
                    assistantBusy = assistantBusy,
                    assistantReady = assistantReady,
                    orbSpeed = orbSpeed,
                    orbPaused = orbPaused,
                    onOpenPlayer = openPlayer,
                    libraryNew = newShelf,
                    onNav = {
                        albums.close()
                        nav.toTab(it)
                    },
                    onDockChanged = { flight.dock = it },
                )
            }
        }
        CoverFlightLayer(flight)
        FlightLayer(sources)
        val offer by vm.updates.offer.collectAsStateWithLifecycle()
        val progress by vm.updates.progress.collectAsStateWithLifecycle()
        offer?.let { r ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = vm.updates::dismiss,
                title = { Text("MusiX ${r.versionName}") },
                text = { Text(progress ?: r.notes.ifBlank { "Доступна новая версия приложения." }) },
                confirmButton = { androidx.compose.material3.TextButton({ vm.install(r) }) { Text("Обновить") } },
                dismissButton = { androidx.compose.material3.TextButton(vm.updates::dismiss) { Text("Позже") } },
            )
        }
        // the player: the cover flies out of the bar's cover and back into it; back (the predictive gesture too) folds it with the finger
        val playerShown by remember { derivedStateOf { fold.shown } }
        val playerHolds by remember { derivedStateOf { fold.p.value < 0.5f } }
        // while it is mostly open the player takes every touch; folding away it lets the page have them
        if (playerShown) Box(Modifier.fillMaxSize().then(if (playerHolds) Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } } else Modifier)) {
            // an album open over the player has the back first
            PredictiveBackHandler(enabled = playerOpen && !(albums.overPlayer && albums.isOpen)) { progress ->
                var committed = false
                try {
                    fold.grab()
                    progress.collect { fold.p.snapTo(it.progress * 0.35f) }
                    committed = true
                    foldScope.launch { fold.to(true) }
                } catch (x: kotlin.coroutines.cancellation.CancellationException) {
                    if (!committed) foldScope.launch { fold.to(false) }
                    throw x
                }
            }
            PlayerRoute(fold, onArtist = { foldScope.launch { fold.to(true) }; nav.navigate(ArtistDest(it)) }, onAlbum = { albums.open(it, from = FlightKey.playerCover) })
        }
        if (albums.overPlayer) {
            CompositionLocalProvider(LocalBottomChromeHeight provides 0.dp) {
                albumLayer()
            }
        }
    } } }
}

/** A page of the shell: out of focus while it changes (the web's focus change, API 31+). */
@Composable
private fun AnimatedContentScope.Page(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().pageFocusBlur(this)) { content() }

@Composable
private fun Routes(nav: NavHostController, albums: AlbumHost, openPlayer: () -> Unit, install: (ru.musixai.app.core.data.Release) -> Unit) {
    val back: () -> Unit = { nav.popBackStack() }
    // Page changes are the web's «focus» change (the owner, 2026-11-14 — it replaces the slide
    // to the right): nothing travels across the screen. What leaves goes out of focus, what
    // arrives comes into focus (fade, blur 8 dp on API 31+, a short way off, critically damped).
    // Between sections — the tabs — a column, down to a later tab and up to an earlier one;
    // a screen opened over a section comes forward (from 1.03); back steps back (from .975),
    // and the predictive back gesture scrubs that same change.
    val tab: (androidx.navigation.NavBackStackEntry) -> Int = { e -> TAB_ROUTES.indexOfFirst { e.destination.hasRoute(it) } }
    val down = rememberPageFocus(PageDirection.Column, sign = 1)
    val up = rememberPageFocus(PageDirection.Column, sign = -1)
    val forward = rememberPageFocus(PageDirection.Forward)
    val backward = rememberPageFocus(PageDirection.Back)
    // a section change: tab to tab, or a tab press away from a screen that is not kept below
    fun section(from: androidx.navigation.NavBackStackEntry, to: androidx.navigation.NavBackStackEntry, pop: Boolean): PageFocus? {
        val a = tab(from); val b = tab(to)
        if (a >= 0 && b >= 0) return if (b >= a) down else up
        if (!pop && b >= 0 && nav.currentBackStack.value.none { it.id == from.id }) return down
        return null
    }
    NavHost(
        nav, startDestination = HomeDest,
        enterTransition = { (section(initialState, targetState, false) ?: forward).enter },
        exitTransition = { (section(initialState, targetState, false) ?: forward).exit },
        popEnterTransition = { (section(initialState, targetState, true) ?: backward).enter },
        popExitTransition = { (section(initialState, targetState, true) ?: backward).exit },
        // Navigation's default shrinks the screen "into the distance": the gesture scrubs the focus change instead
        predictivePopEnterTransition = { _ -> (section(initialState, targetState, true) ?: backward).enter },
        predictivePopExitTransition = { _ -> (section(initialState, targetState, true) ?: backward).exit },
    ) {
        composable<HomeDest> { Page {
            HomeRoute(
                onSettings = { nav.navigate(SettingsDest) },
                onArtist = { nav.navigate(ArtistDest(it)) },
                onAlbum = albums::open,
            )
        } }
        composable<AssistantDest> { Page { AssistantRoute(onArtist = { nav.navigate(ArtistDest(it)) }, onAlbum = albums::open, onGame = { nav.navigate(QuizDest) }) } }
        composable<LibraryDest> { Page {
            LibraryRoute(onAlbum = albums::open, onArtist = { nav.navigate(ArtistDest(it)) }, onPlaylist = { nav.navigate(PlaylistDest(it)) },
                onHistory = { nav.navigate(HistoryDest) }, onShelfAlbum = albums::open, stats = { StatsRoute() })
        } }
        composable<QuizDest> { Page { GameRoute(onBack = back) } }
        // the album is no destination: it is the shell's layer over the screen it opened from (AlbumLayer)
        composable<ArtistDest> { Page { ArtistRoute(onBack = back, onAlbum = albums::open) } }
        composable<HistoryDest> { Page { HistoryRoute(onBack = back) } }
        composable<PlaylistDest> { Page { PlaylistRoute(onBack = back) } }
        composable<SettingsDest> { Page {
            SettingsRoute(onBack = back, onImport = { nav.navigate(ImportDest) }, onUpload = { nav.navigate(UploadDest) }, onUpdate = { install(it) }, onCatalog = { nav.navigate(CatalogDest) })
        } }
        composable<ImportDest> { Page { ImportRoute(onBack = back) } }
        composable<UploadDest> { Page { UploadRoute(onBack = back) } }
        composable<CatalogDest>(deepLinks = listOf(navDeepLink<CatalogDest>(basePath = "musix://catalog"))) { Page { CatalogRoute(onBack = back) } }
    }
}

@Composable
private fun Placeholder(title: String) {
    Box(Modifier.fillMaxSize().background(MusixTheme.colors.bg), contentAlignment = Alignment.Center) {
        Text(title, color = MusixTheme.colors.textMuted)
    }
}
