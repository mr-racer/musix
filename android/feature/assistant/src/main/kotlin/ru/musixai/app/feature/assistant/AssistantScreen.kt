package ru.musixai.app.feature.assistant

import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import ru.musixai.app.core.data.StatsRepository
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import ru.musixai.app.core.data.AsxHint
import ru.musixai.app.core.data.AsxHome
import ru.musixai.app.core.data.AsxOptions
import ru.musixai.app.core.data.AsxSampleHook
import ru.musixai.app.core.data.AsxSubject
import ru.musixai.app.core.data.AsxTrack
import ru.musixai.app.core.data.AssistantTurns
import ru.musixai.app.core.data.HomeRepository
import ru.musixai.app.core.data.LibraryRepository
import ru.musixai.app.core.data.PlayerRepository
import ru.musixai.app.core.data.PlaylistRepository
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.Eq
import ru.musixai.app.core.designsystem.content.TurnRule
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.control.PillStyle
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.TextShimmer
import ru.musixai.app.core.designsystem.surface.BorderBeamPalette
import ru.musixai.app.core.designsystem.surface.GlassScene
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.Sheet
import ru.musixai.app.core.designsystem.surface.borderBeam
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.glassSource
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.surface.rememberGlassSource
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Weather
import ru.musixai.app.core.player.PlayerController
import java.util.Calendar
import javax.inject.Inject

data class AssistantUi(
    val input: String = "",
    val modeSel: AssistantMode? = null,
    val busy: Boolean = false,
    val stage: String = "",
    val activeOrbState: DotOrbState? = null,
    val activeIntent: String? = null,
    val thread: List<ThreadTurn> = emptyList(),
    val pinnedSubject: AsxSubject? = null,
    val contextId: String? = null,
    val slots: JsonObject? = null,
    val home: AsxHome = AsxHome(),
    val samples: List<AsxSampleHook> = emptyList(),
    val deck: List<DeckCard> = emptyList(),
    val deckIndex: Int = 0,
    val deckTotal: Int = 0,
    val weather: Weather? = null,
    val statsPhrases: List<String> = emptyList(),
    val tipSeed: Int = 0,
    val topArtistFallback: String? = null,
    val activeSong: ActiveSongInfo? = null,
    val playingTrackId: String? = null,
    val isPlaying: Boolean = false,
    val queuedOrder: Map<String, Int> = emptyMap(),
    val sessionHistory: List<SessionPast> = emptyList(),
    val offline: Boolean = false,
    val asleep: Boolean = false,
) {
    val hasThread: Boolean get() = thread.isNotEmpty()
    val lastTurn: ThreadTurn? get() = thread.lastOrNull()
    val orbState: DotOrbState get() = when {
        busy -> activeOrbState ?: orbStateForIntent(activeIntent)
        lastTurn?.turn?.clarify?.isNotEmpty() == true -> DotOrbState.Shaping
        modeSel != null -> modeSel.orbState
        else -> DotOrbState.Breathing
    }
}

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val turns: AssistantTurns,
    private val player: PlayerController,
    private val playerRepo: PlayerRepository,
    private val homeRepo: HomeRepository,
    private val libraryRepo: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val statsRepo: StatsRepository,
) : ViewModel() {
    private val _ui = MutableStateFlow(AssistantUi())
    val ui: StateFlow<AssistantUi> = _ui

    private var activeJob: Job? = null
    private var nextTurnId = 1L

    init {
        refreshFront()
        observePlayer()
        observeHomeCache()
    }

    private fun observeHomeCache() {
        viewModelScope.launch {
            homeRepo.home.collect { h ->
                _ui.update { it.copy(weather = h.weather) }
            }
        }
        viewModelScope.launch {
            val top = runCatching { libraryRepo.topArtists(1).firstOrNull()?.title }.getOrNull()
            if (!top.isNullOrBlank()) _ui.update { it.copy(topArtistFallback = top) }
        }
        viewModelScope.launch {
            statsRepo.listeningPhrases.collect { list ->
                if (list.isNotEmpty()) {
                    _ui.update { u -> u.copy(statsPhrases = list.shuffled()) }
                }
            }
        }
        viewModelScope.launch {
            if (_ui.value.statsPhrases.isEmpty()) {
                runCatching { statsRepo.refresh() }
            }
        }
    }

    private fun observePlayer() {
        viewModelScope.launch {
            // Subscribe ONLY to track/play/recency transitions — never to 4 Hz positionMs ticks!
            player.state
                .map { Triple(it.trackId, it.isPlaying, it.lastActiveAtMs) }
                .distinctUntilChanged()
                .collect { (trackId, isPlaying, _) ->
                    val ps = player.state.value
                    val active = ps.hasActiveSong()
                    if (!active || trackId == null) {
                        _ui.update { it.copy(activeSong = null, playingTrackId = trackId, isPlaying = isPlaying) }
                    } else {
                        val cached = playerRepo.cached(trackId)
                        val info = ActiveSongInfo(
                            trackId = trackId,
                            title = ps.title.ifBlank { cached?.track?.title.orEmpty() },
                            artist = ps.artist.ifBlank { cached?.track?.artist.orEmpty() },
                            isPlaying = isPlaying,
                            producer = cached?.producers?.firstOrNull()?.text,
                            hasSamples = cached?.samples?.isNotEmpty() == true,
                            accentDark = cached?.image?.palette?.accentDark?.let(::parseHexColor),
                            accentLight = cached?.image?.palette?.accentLight?.let(::parseHexColor),
                        )
                        _ui.update { it.copy(activeSong = info, playingTrackId = trackId, isPlaying = isPlaying) }
                        if (cached == null) {
                            launch {
                                val ctx = runCatching { playerRepo.context(trackId) }.getOrNull() ?: return@launch
                                _ui.update { cur ->
                                    val s = cur.activeSong?.takeIf { it.trackId == trackId } ?: return@update cur
                                    cur.copy(
                                        activeSong = s.copy(
                                            title = s.title.ifBlank { ctx.track.title },
                                            artist = s.artist.ifBlank { ctx.track.artist },
                                            producer = ctx.producers.firstOrNull()?.text,
                                            hasSamples = ctx.samples.isNotEmpty(),
                                            accentDark = ctx.image?.palette?.accentDark?.let(::parseHexColor),
                                            accentLight = ctx.image?.palette?.accentLight?.let(::parseHexColor),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }

    fun refreshFront() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        viewModelScope.launch {
            val homeRes = runCatching { turns.home(hour) }
            val home = homeRes.getOrNull()
            val samples = turns.sampleHooks()
            if (home != null) {
                val deck = buildDeck(home, samples)
                _ui.update {
                    it.copy(
                        home = home,
                        samples = samples,
                        deck = deck,
                        deckIndex = 0,
                        deckTotal = deck.size,
                        offline = false,
                    )
                }
            } else {
                val deck = buildDeck(_ui.value.home, samples)
                _ui.update {
                    it.copy(
                        samples = samples,
                        deck = deck.ifEmpty { it.deck },
                        deckTotal = if (deck.isNotEmpty()) deck.size else it.deckTotal,
                        offline = it.home.cards.isEmpty() && it.home.orbit.isEmpty() && samples.isEmpty(),
                    )
                }
            }
        }
    }

    fun setInput(value: String) = _ui.update { it.copy(input = value) }

    fun selectMode(mode: AssistantMode?) = _ui.update {
        it.copy(modeSel = if (it.modeSel == mode) null else mode)
    }

    fun clearPinnedSubject() = _ui.update { it.copy(pinnedSubject = null) }

    fun rotateDeck() = _ui.update { u ->
        if (u.deck.size <= 1) u
        else u.copy(deck = u.deck.drop(1) + u.deck.first(), deckIndex = u.deckIndex + 1)
    }

    fun submit() {
        val u = _ui.value
        val text = u.input.trim()
        if (text.isEmpty() || u.busy) return
        val mode = u.modeSel
        val subj = u.pinnedSubject
        val opts = AsxOptions(
            intent = mode?.intent,
            contextId = u.contextId,
            subjectTrackId = subj?.trackId,
            subjectArtistSlug = subj?.takeIf { it.trackId == null }?.artistSlug,
        )
        _ui.update { it.copy(input = "", modeSel = null) }
        send(text, opts, preferredOrb = mode?.orbState)
    }

    fun send(text: String, opts: AsxOptions = AsxOptions(), preferredOrb: DotOrbState? = null) {
        if (_ui.value.busy) return
        val turnId = nextTurnId++
        _ui.update { it.copy(tipSeed = it.tipSeed + 1, statsPhrases = if (it.statsPhrases.size > 1) it.statsPhrases.shuffled() else it.statsPhrases) }
        val startMs = System.currentTimeMillis()
        val prev = _ui.value
        val initialOrb = preferredOrb ?: opts.intent?.let(::orbStateForIntent) ?: DotOrbState.Working
        val pending = ThreadTurn(
            id = turnId,
            query = text,
            intent = opts.intent,
            fastKind = opts.hint?.kind,
            live = true,
        )
        _ui.update {
            it.copy(
                busy = true,
                stage = "Думаю…",
                activeOrbState = initialOrb,
                activeIntent = opts.intent,
                thread = it.thread + pending,
                offline = false,
            )
        }
        val history = prev.thread.takeLast(4).flatMap { h ->
            listOf(
                "user" to h.query,
                "assistant" to (h.turn?.answer?.text ?: h.turn?.playlist?.title ?: h.turn?.search?.message ?: ""),
            )
        }.filter { it.second.isNotBlank() }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                val result = turns.send(text, opts, history, prev.slots, player.state.value.trackId) { frame ->
                    _ui.update { u ->
                        val nextIntent = frame.intent ?: u.activeIntent
                        val nextOrb = when {
                            frame.stage == "rerank" -> DotOrbState.Solving
                            frame.stage == "web" || frame.stage == "search_web" -> DotOrbState.Searching
                            opts.hint?.kind in setOf("producer", "guest") -> DotOrbState.Connecting
                            nextIntent != null -> orbStateForIntent(nextIntent)
                            else -> u.activeOrbState ?: DotOrbState.Working
                        }
                        if (frame.stage == "answer_delta") {
                            u.copy(
                                activeIntent = nextIntent,
                                activeOrbState = nextOrb,
                                thread = u.thread.map { t ->
                                    if (t.id == turnId) t.copy(stream = frame.text?.ifEmpty { null }, intent = nextIntent ?: t.intent) else t
                                },
                            )
                        } else {
                            u.copy(
                                stage = frame.human?.takeIf { it.isNotBlank() } ?: u.stage,
                                activeIntent = nextIntent,
                                activeOrbState = nextOrb,
                            )
                        }
                    }
                }
                val elapsed = System.currentTimeMillis() - startMs
                _ui.update { u ->
                    val updatedThread = u.thread.map { t ->
                        if (t.id == turnId) t.copy(
                            intent = result.intent ?: t.intent,
                            turn = result,
                            stream = null,
                            elapsedMs = elapsed,
                            failed = false,
                        ) else t
                    }
                    val keep = !result.empty && result.clarify.isEmpty() && result.disambiguate.isEmpty()
                    val past = if (keep) SessionPast(
                        id = turnId, query = text, intent = result.intent, fastKind = opts.hint?.kind,
                        turn = result, elapsedMs = elapsed, atMs = System.currentTimeMillis(),
                    ) else null
                    u.copy(
                        busy = false,
                        stage = "",
                        activeOrbState = null,
                        activeIntent = result.intent,
                        thread = updatedThread,
                        pinnedSubject = result.answer?.subject ?: u.pinnedSubject,
                        contextId = result.contextId ?: u.contextId,
                        slots = result.slots ?: u.slots,
                        sessionHistory = (listOfNotNull(past) + u.sessionHistory).take(20),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                val forbidden = e.message?.contains("403") == true
                _ui.update { u ->
                    u.copy(
                        busy = false,
                        stage = "",
                        activeOrbState = null,
                        asleep = forbidden,
                        thread = u.thread.map { t -> if (t.id == turnId) t.copy(failed = true, stream = null) else t },
                    )
                }
            }
        }
    }

    /** Cancels an active in-flight turn cleanly; removes an empty pending placeholder or keeps what streamed. */
    fun stop() {
        activeJob?.cancel()
        activeJob = null
        _ui.update { u ->
            val cleaned = u.thread.mapNotNull { t ->
                if (t.turn == null && !t.failed) {
                    if (t.stream.isNullOrBlank()) null
                    else t.copy(
                        turn = ru.musixai.app.core.data.AsxTurn(
                            intent = t.intent ?: "general",
                            playlist = null, search = null,
                            answer = ru.musixai.app.core.data.AsxAnswer(t.stream, emptyList(), null, null, null, null, true, emptyList(), emptyList()),
                            clarify = emptyList(), disambiguate = emptyList(), slots = null, contextId = null, error = null,
                        ),
                        stream = null,
                    )
                } else t
            }
            u.copy(busy = false, stage = "", activeOrbState = null, thread = cleaned)
        }
    }

    /** Back to the idle front screen: releases server context while keeping session history. */
    fun reset() {
        activeJob?.cancel()
        activeJob = null
        _ui.value.contextId?.let { id -> viewModelScope.launch { turns.release(id) } }
        _ui.update {
            it.copy(
                busy = false,
                stage = "",
                activeOrbState = null,
                activeIntent = null,
                thread = emptyList(),
                pinnedSubject = null,
                contextId = null,
                modeSel = null,
            )
        }
    }

    fun openPast(past: SessionPast) {
        activeJob?.cancel()
        activeJob = null
        val entry = ThreadTurn(
            id = past.id,
            query = past.query,
            intent = past.intent,
            fastKind = past.fastKind,
            turn = past.turn,
            elapsedMs = past.elapsedMs,
            savedPlaylistId = past.savedPlaylistId,
            live = false,
        )
        _ui.update {
            it.copy(
                busy = false,
                stage = "",
                activeOrbState = null,
                activeIntent = past.intent,
                thread = listOf(entry),
                pinnedSubject = past.turn.answer?.subject,
                contextId = null,
                slots = past.turn.slots ?: it.slots,
            )
        }
    }

    fun playTrack(track: ru.musixai.app.core.model.Track) = player.playTracks(listOf(track.id), 0, "queue")

    fun play(rows: List<AsxTrack>, index: Int, shuffle: Boolean = false) {
        val ids = rows.mapNotNull { it.id }
        if (ids.isEmpty()) return
        if (shuffle) {
            val shuffled = ids.shuffled()
            player.playTracks(shuffled, 0, "queue")
        } else {
            val targetId = rows.getOrNull(index)?.id
            val at = targetId?.let { ids.indexOf(it) }?.takeIf { it >= 0 } ?: 0
            player.playTracks(ids, at, "queue")
        }
    }

    fun toggleQueue(track: AsxTrack) {
        val id = track.id ?: return
        val cur = _ui.value.queuedOrder
        if (id in cur) {
            _ui.update { it.copy(queuedOrder = it.queuedOrder - id) }
        } else {
            player.playNext(id)
            val next = (cur.values.maxOrNull() ?: 0) + 1
            _ui.update { it.copy(queuedOrder = it.queuedOrder + (id to next)) }
        }
    }

    fun savePlaylist(turnId: Long) {
        val entry = _ui.value.thread.firstOrNull { it.id == turnId } ?: return
        val pl = entry.turn?.playlist ?: return
        if (entry.savingPlaylist || entry.savedPlaylistId != null) return
        _ui.update { u ->
            u.copy(thread = u.thread.map { if (it.id == turnId) it.copy(savingPlaylist = true) else it })
        }
        viewModelScope.launch {
            val savedId = runCatching {
                playlists.create(pl.title ?: "Подборка ИИ", entry.query.ifBlank { null }).also { pid ->
                    playlists.add(pid, pl.tracks.mapNotNull { it.id })
                }
            }.getOrNull()
            _ui.update { u ->
                u.copy(
                    thread = u.thread.map { if (it.id == turnId) it.copy(savingPlaylist = false, savedPlaylistId = savedId) else it },
                    sessionHistory = u.sessionHistory.map { if (it.id == turnId && savedId != null) it.copy(savedPlaylistId = savedId) else it },
                )
            }
        }
    }

    suspend fun artistId(slug: String): String? = turns.artistId(slug)
}

private fun parseHexColor(hex: String): Color? = runCatching { Color(AndroidColor.parseColor(hex)) }.getOrNull()

/* ======================================================================================
 * Screen Composable — «Точки»
 * ====================================================================================== */

@Composable
fun AssistantRoute(onArtist: (String) -> Unit, onAlbum: (String) -> Unit = {}, vm: AssistantViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val haptics = LocalMusixHaptics.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    var inputFocused by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    var revealing by remember { mutableStateOf(false) }
    var skipReveal by remember { mutableIntStateOf(0) }
    val working = ui.busy || revealing
    val reduced = rememberReducedMotion()
    val composerActive = !ui.hasThread && inputFocused && !working

    val openArtistSlug: (String) -> Unit = { slug ->
        scope.launch { vm.artistId(slug)?.let(onArtist) }
    }

    BackHandler(enabled = composerActive || ui.hasThread || ui.busy || historyOpen) {
        when {
            historyOpen -> historyOpen = false
            composerActive -> focusManager.clearFocus()
            ui.busy -> vm.stop()
            else -> vm.reset()
        }
    }

    // Orb rest tint: takes playing cover's accent while music is active (strictly dot colour, no halo!)
    val restTint = when {
        ui.offline || ui.asleep -> Color(0xFF8B8B98)
        ui.activeSong != null -> (if (dark) ui.activeSong!!.accentDark else ui.activeSong!!.accentLight) ?: orbColorFor(DotOrbState.Breathing)
        else -> orbColorFor(DotOrbState.Breathing)
    }
    val targetOrbColor = if (ui.orbState == DotOrbState.Breathing) restTint else orbColorFor(ui.orbState)
    val orbColor by animateColorAsState(targetOrbColor, tween(600), label = "orbColor")
    val beamPalette = beamPaletteFor(ui.orbState)

    val cal = remember { Calendar.getInstance() }
    val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val greeting = remember(dayOfWeek, hour, ui.weather, ui.home.orbit, ui.topArtistFallback) {
        buildGreeting(dayOfWeek, hour, ui.weather, ui.home, ui.topArtistFallback)
    }
    val quickTiles = remember(ui.activeSong, ui.home.orbit, hour, ui.weather, ui.topArtistFallback) {
        buildQuickTiles(ui.activeSong, ui.home, hour, ui.weather, ui.topArtistFallback)
    }

    val scroll = rememberScrollState()
    LaunchedEffect(ui.thread.size) {
        if (ui.thread.size > 1) scroll.animateScrollTo(scroll.maxValue)
        else if (ui.thread.isEmpty()) scroll.scrollTo(0)
    }

    // Subtle GlassScene background gives Kyant Liquid Glass genuine optical depth to refract
    GlassScene(
        Modifier.fillMaxSize(),
        background = {
            Box(
                Modifier.fillMaxSize().background(c.bg).drawBehind {
                    val wash = orbColor.copy(alpha = if (dark) 0.09f else 0.06f)
                    drawCircle(
                        Brush.radialGradient(
                            0f to wash,
                            0.65f to wash.copy(alpha = 0.01f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.5f, size.height * 0.22f),
                            radius = size.width * 0.9f,
                        ),
                        radius = size.width * 0.9f,
                        center = Offset(size.width * 0.5f, size.height * 0.22f),
                    )
                },
            )
        },
    ) {
        // Record the scrollable screen content as a glass source for the floating top chrome & bottom bar
        val contentGlass = rememberGlassSource()

        var rootTopYPx by remember { mutableFloatStateOf(0f) }
        var inlineInputYPx by remember { mutableFloatStateOf(0f) }
        var inlineInputMeasured by remember { mutableStateOf(false) }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { rootTopYPx = it.positionInRoot().y },
        ) {
            val compactWidth = maxWidth <= 368.dp
            val hPad = if (compactWidth) 16.dp else 20.dp
            val heroOrbSize = when {
                compactWidth -> 132.dp
                maxWidth >= 440.dp -> 164.dp
                else -> 152.dp
            }

            val singleWaiting = ui.thread.size == 1 && ui.busy && ui.thread[0].turn == null && ui.thread[0].stream.isNullOrBlank()
            val screenStage = when {
                !ui.hasThread -> 0 // Home
                singleWaiting -> 1 // Centered Working
                else -> 2 // Answer Thread
            }
            val workingOrbSize = (heroOrbSize + 24.dp).coerceAtMost(184.dp)
            val density = LocalDensity.current
            val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val maxHeightPx = with(density) { maxHeight.toPx() }
            val homeOrbTopPx = statusTopPx + with(density) { 46.dp.toPx() }
            val homeOrbSizePx = with(density) { heroOrbSize.toPx() }
            val workingOrbSizePx = with(density) { workingOrbSize.toPx() }
            // True center between top chrome (statusTop + 72.dp) and bottom tip card + docked input (~208.dp)
            val workAreaTopPx = statusTopPx + with(density) { 72.dp.toPx() }
            val workAreaBottomPx = (maxHeightPx - with(density) { 206.dp.toPx() }).coerceAtLeast(workAreaTopPx + workingOrbSizePx)
            val workingOrbCenterY = (workAreaTopPx + workAreaBottomPx) * 0.5f - with(density) { 10.dp.toPx() }
            val homeOrbCenterY = homeOrbTopPx + homeOrbSizePx * 0.5f

            val orbSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 230f)
            val workProgress by animateFloatAsState(if (screenStage == 1) 1f else 0f, orbSpring, label = "orbWork")
            val orbVisible by animateFloatAsState(if (screenStage == 2) 0f else 1f, tween(240, easing = CubicBezierEasing(0.22f, 0.9f, 0.3f, 1f)), label = "orbVis")
            val orbScaleTarget = when (screenStage) {
                0 -> (heroOrbSize.value / workingOrbSize.value).coerceIn(0.6f, 1f)
                1 -> 1f
                else -> 0.84f
            }
            val orbScale by animateFloatAsState(orbScaleTarget, orbSpring, label = "orbScale")
            val composerProgress by animateFloatAsState(
                targetValue = if (composerActive) 1f else 0f,
                animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.88f, stiffness = 320f),
                label = "composerFocus",
            )
            val focusedTopYPx = statusTopPx + with(density) { 56.dp.toPx() }

            // Automatically exit composer focus if the user dismisses the soft keyboard manually
            val imeBottomPx = WindowInsets.ime.getBottom(density)
            var hadIme by remember { mutableStateOf(false) }
            LaunchedEffect(imeBottomPx, composerActive) {
                if (composerActive && imeBottomPx > 0) {
                    hadIme = true
                } else if (hadIme && imeBottomPx == 0) {
                    hadIme = false
                    if (composerActive) focusManager.clearFocus()
                } else if (!composerActive) {
                    hadIme = false
                }
            }

            // 1 · Scrollable body (recorded into contentGlass so floating glass buttons & docked input refract it)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(c.bg)
                    .glassSource(contentGlass),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (composerProgress > 0.005f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                val r = 18.dp.toPx() * composerProgress
                                if (r > 0.5f) renderEffect = BlurEffect(r, r, TileMode.Clamp)
                            }
                        },
                ) {
                AnimatedContent(
                    targetState = screenStage,
                    transitionSpec = {
                        when (targetState) {
                            1 -> (fadeIn(tween(340, delayMillis = 90)) + slideInVertically(tween(360, delayMillis = 90)) { 22 })
                                .togetherWith(fadeOut(tween(210)))
                            2 -> fadeIn(tween(300, delayMillis = 40))
                                .togetherWith(fadeOut(tween(180)))
                            else -> fadeIn(tween(320, delayMillis = 70))
                                .togetherWith(fadeOut(tween(190)))
                        }
                    },
                    label = "asxStage",
                ) { stage ->
                    if (stage == 0) {
                        // ==================== IDLE FRONT PAGE ====================
                        // Flow: Hero DotOrb placeholder → Greeting phrases → 3 Adaptive Quick Tiles →
                        // Liquid Glass Input Bar (closer to assistant!) → 5-Card Deck
                        val bottomChrome = ru.musixai.app.core.designsystem.LocalBottomChromeHeight.current
                        val dockClearance = maxOf(with(density) { WindowInsets.ime.getBottom(density).toDp() }, bottomChrome)
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(scroll)
                                .statusBarsPadding()
                                .padding(start = hPad, end = hPad, top = 46.dp, bottom = 28.dp + dockClearance),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Hit target & layout spacer for the shared persistent DotOrb above
                            Spacer(
                                Modifier
                                    .size(heroOrbSize)
                                    .pressable(role = Press.Icon, haptic = HapticCue.Press) {
                                        runCatching { focusRequester.requestFocus() }
                                    },
                            )

                            Spacer(Modifier.height(14.dp))

                            // Greeting with inline tappable quick actions (or offline/asleep notice)
                            if (ui.asleep) {
                                Text(
                                    "Ассистент сейчас недоступен",
                                    textAlign = TextAlign.Center,
                                    style = MusixTheme.text.heading.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium, color = c.textMuted),
                                )
                            } else if (ui.offline) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        "Нет связи с сервером. Ответы вернутся, когда появится сеть",
                                        textAlign = TextAlign.Center,
                                        style = MusixTheme.text.heading.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, lineHeight = 1.38.em, color = c.textMuted),
                                    )
                                    Pill(
                                        text = "Повторить",
                                        onClick = { haptics.perform(HapticPattern.Press, fromUser = true); vm.refreshFront() },
                                        style = PillStyle.Soft,
                                        leading = { Icon(MusixIcons.Refresh, null, Modifier.size(16.dp), tint = c.text) },
                                    )
                                }
                            } else {
                                GreetingBlock(
                                    greeting = greeting,
                                    onPick = { phrase ->
                                        haptics.perform(HapticPattern.Absorb, fromUser = true)
                                        vm.send(phrase.action.query, phrase.action.opts, phrase.action.orbState)
                                    },
                                )
                            }

                            Spacer(Modifier.height(20.dp))

                            // 3 Adaptive Quick Tiles (contextual to active/recent song OR quiet quick-start)
                            QuickTilesSection(
                                activeSong = ui.activeSong,
                                tiles = quickTiles,
                                enabled = !ui.offline && !ui.asleep,
                                onTile = { tile ->
                                    when (val act = tile.action) {
                                        is QuickAction.Ask -> {
                                            haptics.perform(HapticPattern.Absorb, fromUser = true)
                                            vm.send(act.query, act.opts, act.orbState)
                                        }
                                        is QuickAction.FocusMode -> {
                                            haptics.perform(HapticPattern.Press, fromUser = true)
                                            vm.selectMode(act.mode)
                                            runCatching { focusRequester.requestFocus() }
                                        }
                                    }
                                },
                            )

                            Spacer(Modifier.height(18.dp))

                            // Measured slot for the Home GlassInputBar (rendered in the unblurred overlay so it
                            // glides smoothly upward on focus without unmounting or losing keyboard focus)
                            Spacer(
                                Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .onGloballyPositioned { coords ->
                                        inlineInputYPx = coords.positionInRoot().y - rootTopYPx
                                        inlineInputMeasured = true
                                    },
                            )

                            // 5-Card Swipeable Deck below the input bar
                            if (ui.deck.isNotEmpty() && !ui.asleep) {
                                Spacer(Modifier.height(20.dp))
                                AssistantDeck(
                                    cards = ui.deck,
                                    cardIndex = ui.deckIndex,
                                    totalCount = ui.deckTotal,
                                    enabled = !ui.offline && !ui.busy,
                                    onAsk = { card ->
                                        haptics.perform(HapticPattern.Absorb, fromUser = true)
                                        vm.send(card.ask, card.opts, card.orbState)
                                    },
                                    onSwipeNext = vm::rotateDeck,
                                )
                            }
                        }
                    } else if (stage == 1) {
                        // ==================== CENTERED WORKING STAGE ====================
                        // The persistent DotOrb hovers smoothly into the spacer below without ever unmounting!
                        WorkingStage(
                            orbColor = orbColor,
                            orbSpacerSize = workingOrbSize,
                            orbCenterY = workingOrbCenterY,
                            stageText = ui.stage.ifBlank { "Думаю…" },
                            tips = ui.statsPhrases,
                            seed = ui.tipSeed,
                            hPad = hPad,
                        )
                    } else {
                        // ==================== ANSWER THREAD ====================
                        val singleTurn = ui.thread.size == 1
                        val bottomChrome = ru.musixai.app.core.designsystem.LocalBottomChromeHeight.current
                        val dockClearance = maxOf(with(density) { WindowInsets.ime.getBottom(density).toDp() }, bottomChrome)
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(scroll)
                                .statusBarsPadding()
                                .padding(start = hPad, end = hPad, top = 74.dp, bottom = 104.dp + dockClearance),
                        ) {
                            ui.thread.forEachIndexed { idx, entry ->
                                key(entry.id) {
                                    if (idx > 0) {
                                        TurnRule(orbColorFor(orbStateForIntent(entry.intent)), Modifier.padding(vertical = 22.dp))
                                    }
                                    val isLast = idx == ui.thread.lastIndex
                                    AssistantTurnView(
                                        entry = entry,
                                        playingTrackId = ui.playingTrackId,
                                        isPlaying = ui.isPlaying,
                                        queuedOrder = ui.queuedOrder,
                                        skipReveal = if (isLast) skipReveal else 0,
                                        glassSource = null, // inside contentGlass: uses GlassScene layer
                                        waitingOrbState = if (isLast && ui.busy) ui.orbState else null,
                                        waitingOrbColor = orbColor,
                                        waitingStage = ui.stage,
                                        hidePromptHeading = singleTurn && entry.query.length <= 36,
                                        onSettled = { settled -> if (isLast) revealing = !settled },
                                        onPlay = vm::play,
                                        onToggleQueue = vm::toggleQueue,
                                        onSavePlaylist = vm::savePlaylist,
                                        onAsk = { q, opts ->
                                            haptics.perform(HapticPattern.Absorb, fromUser = true)
                                            vm.send(q, opts)
                                        },
                                        onArtistId = onArtist,
                                        onArtistSlug = openArtistSlug,
                                        onAlbumId = onAlbum,
                                        onPlayTrack = vm::playTrack,
                                    )
                                }
                            }
                        }
                    }
                }

                // Single persistent DotOrb across Home <-> Working (GPU translationY + scale, zero unmount, continuous morph!)
                if (orbVisible > 0.005f) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .size(workingOrbSize)
                            .graphicsLayer {
                                val scrolledHomeY = homeOrbCenterY - scroll.value
                                val centerY = scrolledHomeY + (workingOrbCenterY - scrolledHomeY) * workProgress
                                translationY = centerY - workingOrbSizePx * 0.5f
                                scaleX = orbScale
                                scaleY = orbScale
                                alpha = orbVisible
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        DotOrb(
                            state = ui.orbState,
                            color = orbColor,
                            size = workingOrbSize,
                            hero = true,
                            speed = if (ui.offline || ui.asleep) 0.35f else 1f,
                            paused = historyOpen || screenStage == 2,
                        )
                    }
                }
                }
            }

            // 2 · Floating Top Chrome (outside contentGlass so Kyant Liquid Glass genuinely refracts!)
            if (ui.hasThread) {
                // Opaque-to-transparent top veil sized past statusBarsPadding + header height so scrolled text never bleeds through
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(0f to c.bg, 0.72f to c.bg.copy(alpha = 0.96f), 1f to Color.Transparent))
                        .statusBarsPadding()
                        .height(74.dp),
                )
            }

            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = hPad, vertical = 8.dp)
                    .graphicsLayer { alpha = (1f - composerProgress).coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ui.hasThread) {
                    val last = ui.lastTurn
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    ) {
                        Text(
                            last?.query.orEmpty(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MusixTheme.text.heading.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.015).em,
                                color = c.text,
                            ),
                        )
                        if (!ui.busy && last != null) {
                            val sec = last.elapsedMs / 1000f
                            val secStr = if (sec > 0.05f) " · " + (if (sec < 10f) "%.1f".format(sec) else "%.0f".format(sec)).replace('.', ',') + " с" else ""
                            Text(
                                "${intentLabel(last.intent, last.fastKind)}$secStr",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MusixTheme.text.caption.copy(fontSize = 11.5.sp, color = c.textSubtle),
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                // Subtle Liquid Glass top buttons (matching LibraryScreen's clean glass tools, no harsh edges)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = ui.hasThread,
                        enter = fadeIn(tween(220)) + scaleIn(tween(240), initialScale = 0.78f),
                        exit = fadeOut(tween(150)) + scaleOut(tween(160), targetScale = 0.78f),
                    ) {
                        GlassCircleTool(
                            icon = MusixIcons.Close,
                            contentDescription = "Новый вопрос",
                            source = contentGlass,
                            onClick = {
                                haptics.perform(HapticPattern.Press, fromUser = true)
                                vm.reset()
                            },
                        )
                    }
                    GlassCircleTool(
                        icon = MusixIcons.Clock,
                        contentDescription = "Недавние вопросы",
                        source = contentGlass,
                        onClick = {
                            haptics.perform(HapticPattern.Press, fromUser = true)
                            focusManager.clearFocus()
                            historyOpen = true
                        },
                    )
                }
            }

            // 2.5 · Focus scrim over the blurred Home background (tap anywhere outside to close)
            if (!ui.hasThread && composerProgress > 0.005f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(c.bg.copy(alpha = (if (dark) 0.46f else 0.34f) * composerProgress))
                        .then(
                            if (composerActive) {
                                Modifier.pointerInput(Unit) {
                                    detectTapGestures { focusManager.clearFocus() }
                                }
                            } else Modifier,
                        ),
                )
            }

            // 2.75 · Home Liquid Glass Input Bar + unblurred Mode Chips
            // Rests 1:1 inside its measured inline slot; on focus glides smoothly upward above the keyboard.
            if (!ui.hasThread && inlineInputMeasured) {
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .offset {
                            val yPx = inlineInputYPx + (focusedTopYPx - inlineInputYPx) * composerProgress
                            IntOffset(0, yPx.roundToInt())
                        }
                        .padding(horizontal = hPad),
                ) {
                    GlassInputBar(
                        value = ui.input,
                        onValueChange = vm::setInput,
                        placeholder = when {
                            ui.offline -> "Нет сети"
                            ui.modeSel != null -> ui.modeSel?.placeholder ?: "Строчка, настроение или вопрос"
                            else -> "Строчка, настроение или вопрос"
                        },
                        enabled = !ui.offline && !ui.asleep,
                        working = working,
                        stageText = ui.stage.ifBlank { "Думаю…" },
                        beamActive = inputFocused || working,
                        beamPalette = beamPalette,
                        pinnedSubject = null,
                        glassSource = contentGlass,
                        focusRequester = focusRequester,
                        onFocusChanged = { inputFocused = it },
                        onClearSubject = {},
                        onSend = {
                            focusManager.clearFocus()
                            haptics.perform(HapticPattern.Absorb, fromUser = true)
                            vm.submit()
                        },
                        onStop = {
                            haptics.perform(HapticPattern.Press, fromUser = true)
                            if (ui.busy) vm.stop() else skipReveal++
                        },
                    )
                    ModeChipsRow(
                        visible = composerActive,
                        selected = ui.modeSel,
                        glassSource = contentGlass,
                        modifier = Modifier.padding(top = 10.dp),
                        onSelect = { m ->
                            haptics.perform(HapticPattern.Press, fromUser = true)
                            vm.selectMode(m)
                        },
                    )
                }
            }

            // 3 · Docked Liquid Glass Input Bar at bottom ONLY in Answer / Working mode
            AnimatedVisibility(
                visible = ui.hasThread,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                enter = fadeIn(tween(260)) + expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut(tween(180)) + shrinkVertically(shrinkTowards = Alignment.Bottom),
            ) {
                val bottomChrome = ru.musixai.app.core.designsystem.LocalBottomChromeHeight.current
                val imeBottomDp = with(density) { WindowInsets.ime.getBottom(density).toDp() }
                val dockClearance by animateDpAsState(
                    targetValue = maxOf(imeBottomDp, bottomChrome),
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                    label = "asxDockClearance",
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to c.bg.copy(alpha = 0.85f), 1f to c.bg))
                        .padding(start = hPad, end = hPad, top = 10.dp, bottom = 12.dp + dockClearance),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        ModeChipsRow(
                            visible = inputFocused && !working,
                            selected = ui.modeSel,
                            glassSource = contentGlass,
                            onSelect = { m ->
                                haptics.perform(HapticPattern.Press, fromUser = true)
                                vm.selectMode(m)
                            },
                        )
                        GlassInputBar(
                            value = ui.input,
                            onValueChange = vm::setInput,
                            placeholder = ui.modeSel?.placeholder ?: "Спросить ещё…",
                            enabled = !ui.offline && !ui.asleep,
                            working = working,
                            stageText = if (ui.busy) "Выполняю запрос…" else "Думаю…",
                            beamActive = inputFocused || working,
                            beamPalette = beamPalette,
                            pinnedSubject = ui.pinnedSubject,
                            glassSource = contentGlass,
                            focusRequester = focusRequester,
                            onFocusChanged = { inputFocused = it },
                            onClearSubject = vm::clearPinnedSubject,
                            onSend = {
                                focusManager.clearFocus()
                                haptics.perform(HapticPattern.Absorb, fromUser = true)
                                vm.submit()
                            },
                            onStop = {
                                haptics.perform(HapticPattern.Press, fromUser = true)
                                if (ui.busy) vm.stop() else skipReveal++
                            },
                        )
                    }
                }
            }
        }
    }

    // 4 · History Sheet («Недавние вопросы») — real liquid glass Sheet from core/designsystem
    Sheet(open = historyOpen, onClose = { historyOpen = false }, glass = GlassTone.Deep, scrim = 0.38f) {
        HistorySheetContent(
            session = ui.sessionHistory,
            sky = ui.home.sky,
            onClose = { historyOpen = false },
            onOpenSession = { past ->
                historyOpen = false
                vm.openPast(past)
            },
            onReaskSky = { sky ->
                historyOpen = false
                haptics.perform(HapticPattern.Absorb, fromUser = true)
                vm.send(sky.q, AsxOptions(intent = sky.intent))
            },
        )
    }
}

/* ==================== Sub-components ==================== */

/** Clean 40 dp Liquid Glass icon button (matches LibraryScreen's top glass tools, zero harsh rings). */
@Composable
private fun GlassCircleTool(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    source: LayerBackdrop?,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .pressable(role = Press.Icon, onClick = onClick)
            .liquidGlass(CircleShape, GlassTone.Chip, shadow = false, source = source, onArt = false),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(19.dp), tint = glassInk(onArt = false))
    }
}

/** Greeting header + sleek dark-adapted floating prompt pills with mini DotOrb and subtle radial aura. */
@Composable
private fun GreetingBlock(greeting: GreetingData, onPick: (QuickPhrase) -> Unit) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val pillShape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = greeting.prefix,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MusixTheme.text.heading.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.01).em,
                color = c.textMuted,
            ),
        )
        if (greeting.phrases.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                for (p in greeting.phrases) {
                    val tint = orbColorFor(p.orbState)
                    val wash = tint.copy(alpha = if (dark) 0.16f else 0.10f)
                    val rimBrush = remember(tint, c.border, dark) {
                        Brush.horizontalGradient(
                            0f to tint.copy(alpha = if (dark) 0.28f else 0.22f),
                            0.42f to c.border,
                            1f to c.border,
                        )
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(pillShape)
                            .background(c.plate)
                            .drawBehind {
                                val center = Offset(24.dp.toPx(), size.height * 0.5f)
                                val radius = size.width * 0.48f
                                drawCircle(
                                    Brush.radialGradient(
                                        0f to wash,
                                        0.65f to wash.copy(alpha = 0.02f),
                                        1f to Color.Transparent,
                                        center = center,
                                        radius = radius,
                                    ),
                                    radius = radius,
                                    center = center,
                                )
                            }
                            .border(0.75.dp, rimBrush, pillShape)
                            .pressable(role = Press.Chip) { onPick(p) }
                            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DotOrb(p.orbState, tint, size = 18.dp, paused = true)
                        Text(
                            text = p.label,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MusixTheme.text.body.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = (-0.005).em,
                                color = c.text,
                            ),
                        )
                        Icon(
                            MusixIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = c.textSubtle,
                        )
                    }
                }
            }
        }
    }
}

/** Three adaptive quick-action tiles: song-contextual when music is active, general quick-start when quiet. */
@Composable
private fun QuickTilesSection(
    activeSong: ActiveSongInfo?,
    tiles: List<QuickTile>,
    enabled: Boolean,
    onTile: (QuickTile) -> Unit,
) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (activeSong != null) {
                Eq(activeSong.isPlaying, c.accent, height = 11.dp)
                val prefix = if (activeSong.isPlaying) "Сейчас играет" else "Недавно играла"
                Text(
                    "$prefix «${activeSong.title}»",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textMuted),
                )
            } else {
                Text(
                    "Быстрый старт",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textSubtle),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (tile in tiles) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.plate)
                        .pressable(enabled = enabled, role = Press.Chip) { onTile(tile) }
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                ) {
                    DotOrb(tile.orbState, orbColorFor(tile.orbState), size = 20.dp, paused = true)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tile.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.text),
                    )
                    Text(
                        tile.subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.caption.copy(fontSize = 11.5.sp, color = c.textSubtle),
                    )
                }
            }
        }
    }
}

/** Collapsible liquid glass mode pills shown while the input bar is focused. */
@Composable
private fun ModeChipsRow(
    visible: Boolean,
    selected: AssistantMode?,
    glassSource: LayerBackdrop?,
    modifier: Modifier = Modifier.padding(bottom = 8.dp),
    onSelect: (AssistantMode) -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(tween(200)),
        exit = shrinkVertically() + fadeOut(tween(150)),
    ) {
        Row(
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (m in AssistantMode.entries) {
                val on = selected == m
                val col = orbColorFor(m.orbState)
                val shape = RoundedCornerShape(999.dp)
                Row(
                    Modifier
                        .height(34.dp)
                        .pressable(role = Press.Chip) { onSelect(m) }
                        .liquidGlass(shape, GlassTone.Chip, shadow = false, source = glassSource, onArt = false)
                        .then(if (on) Modifier.background(col.copy(alpha = 0.22f), shape) else Modifier)
                        .padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DotOrb(m.orbState, col, size = 15.dp, paused = !on)
                    Text(
                        m.label,
                        maxLines = 1,
                        style = MusixTheme.text.label.copy(
                            fontSize = 12.5.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                            color = glassInk(onArt = false),
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Unified Liquid Glass search/composer bar with [borderBeam] and inline Send/Stop morph inside its
 * right slot (never a detached floating stop circle above the bar).
 */
@Composable
private fun GlassInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    working: Boolean,
    stageText: String,
    beamActive: Boolean,
    beamPalette: BorderBeamPalette,
    pinnedSubject: AsxSubject?,
    glassSource: LayerBackdrop?,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onClearSubject: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val c = MusixTheme.colors
    val shape = RoundedCornerShape(26.dp)
    val ink = glassInk(onArt = false)
    val inkSoft = glassInk(onArt = false, soft = true)
    val canSend = enabled && !working && value.isNotBlank()

    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .liquidGlass(shape, GlassTone.Deep, shadow = false, source = glassSource, onArt = false)
            .borderBeam(active = beamActive, cornerRadius = 26.dp, palette = beamPalette)
            .padding(start = if (pinnedSubject != null && !working) 6.dp else 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (working) {
            // While working/streaming: sleek shimmering stage caption inside the pill + inline Stop on right
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                TextShimmer(
                    text = stageText,
                    style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    base = inkSoft,
                    light = ink,
                )
            }
            Box(
                Modifier
                    .size(38.dp)
                    .pressable(role = Press.Icon) { onStop() }
                    .liquidGlass(CircleShape, GlassTone.Chip, shadow = false, source = glassSource, onArt = false),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(ink))
            }
        } else {
            // Optional removable subject chip in answer thread
            val subjTitle = pinnedSubject?.title
            if (pinnedSubject != null && !subjTitle.isNullOrBlank()) {
                Row(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.text.copy(alpha = 0.09f))
                        .padding(start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Cover(pinnedSubject.image, subjTitle, "", size = 26.dp, radius = 13.dp, shadow = false)
                    Text(
                        subjTitle,
                        Modifier.widthIn(max = 124.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = ink),
                    )
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).pressable(role = Press.Icon) { onClearSubject() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MusixIcons.Close, "Убрать тему", Modifier.size(13.dp), tint = inkSoft)
                    }
                }
            }

            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.body.copy(fontSize = 15.sp, color = inkSoft),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { onFocusChanged(it.isFocused) },
                    enabled = enabled,
                    singleLine = true,
                    textStyle = MusixTheme.text.body.copy(fontSize = 15.sp, color = ink),
                    cursorBrush = SolidColor(ink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                )
            }

            AnimatedVisibility(
                visible = canSend,
                enter = scaleIn(tween(220), initialScale = 0.5f) + fadeIn(tween(180)),
                exit = scaleOut(tween(150), targetScale = 0.5f) + fadeOut(tween(140)),
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ink)
                        .pressable(role = Press.Icon) { onSend() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MusixIcons.ArrowUp, "Отправить", Modifier.size(18.dp), tint = c.bg)
                }
            }
        }
    }
}

/** History bottom sheet content: instant session reopens + server `sky` questions. */
@Composable
private fun HistorySheetContent(
    session: List<SessionPast>,
    sky: List<ru.musixai.app.core.data.AsxSkyItem>,
    onClose: () -> Unit,
    onOpenSession: (SessionPast) -> Unit,
    onReaskSky: (ru.musixai.app.core.data.AsxSkyItem) -> Unit,
) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Недавние вопросы",
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MusixTheme.text.heading.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em, color = c.text),
        )
        RoundButton(MusixIcons.Close, "Закрыть", onClose, filled = false)
    }

    val seen = remember(session) { session.map { it.query.lowercase() }.toSet() }
    val remote = remember(sky, seen) { sky.filter { it.q.lowercase() !in seen }.take(14) }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 24.dp),
    ) {
        if (session.isEmpty() && remote.isEmpty()) {
            Text(
                "Здесь появятся твои вопросы — можно будет вернуться к любому ответу.",
                Modifier.padding(vertical = 20.dp),
                style = MusixTheme.text.reading.copy(fontSize = 15.sp, color = c.textMuted),
            )
            return@Column
        }
        if (session.isNotEmpty()) {
            Text("В этой сессии", Modifier.padding(top = 6.dp, bottom = 6.dp), style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSubtle))
            for (p in session) {
                val st = orbStateForIntent(p.intent)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .pressable(role = Press.Row, haptic = HapticCue.Press) { onOpenSession(p) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DotOrb(st, orbColorFor(st), size = 20.dp, paused = true)
                    Text(p.query, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.sp, color = c.text))
                    Text(formatClock(p.atMs), style = MusixTheme.text.number.copy(fontSize = 12.sp, color = c.textSubtle))
                }
            }
        }
        if (remote.isNotEmpty()) {
            Text("Ранее", Modifier.padding(top = 14.dp, bottom = 6.dp), style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.textSubtle))
            for (s in remote) {
                val st = orbStateForIntent(s.intent)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .pressable(role = Press.Row, haptic = HapticCue.Press) { onReaskSky(s) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DotOrb(st, orbColorFor(st), size = 20.dp, paused = true)
                    Text(s.q, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.sp, color = c.text))
                    Icon(MusixIcons.ChevronRight, null, Modifier.size(15.dp), tint = c.textSubtle)
                }
            }
        }
    }
}

private fun formatClock(ms: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = ms }
    return "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
}


/**
 * Centered loading stage overlay (the persistent [DotOrb] glides directly into [orbCenterY] above it):
 * live stage shimmer anchored right beneath the orb + a dark-theme-native stats comparison card at the bottom.
 */
@Composable
private fun WorkingStage(
    orbColor: Color,
    orbSpacerSize: Dp,
    orbCenterY: Float,
    stageText: String,
    tips: List<String>,
    seed: Int,
    hPad: Dp,
) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val haptics = LocalMusixHaptics.current
    val density = LocalDensity.current
    var tipIdx by remember(seed, tips) { mutableIntStateOf(0) }
    var spinCount by remember { mutableIntStateOf(0) }
    val refreshAngle by animateFloatAsState(
        targetValue = spinCount * 360f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "tipRefreshSpin",
    )

    LaunchedEffect(seed, tips) {
        if (tips.size <= 1) return@LaunchedEffect
        while (true) {
            delay(5600L)
            tipIdx = (tipIdx + 1) % tips.size
        }
    }

    val labelTopDp = with(density) { (orbCenterY + orbSpacerSize.toPx() * 0.5f).toDp() } + 18.dp
    val cardShape = RoundedCornerShape(18.dp)
    val wash = orbColor.copy(alpha = if (dark) 0.09f else 0.06f)

    Box(Modifier.fillMaxSize()) {
        // Live stage shimmer positioned cleanly right under the shared DotOrb
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = labelTopDp, start = hPad + 12.dp, end = hPad + 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = stageText,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 3 })
                        .togetherWith(fadeOut(tween(180)))
                },
                label = "workingStage",
            ) { line ->
                TextShimmer(
                    text = line,
                    style = MusixTheme.text.body.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    base = c.textMuted,
                    light = c.text,
                )
            }
        }

        // Bottom: dark-native stats comparison card (uses `c.float`, NEVER `c.plate.copy(alpha=...)`!)
        if (tips.isNotEmpty()) {
            val currentTip = tips[tipIdx % tips.size]
            val styledTip = remember(currentTip, c.text, c.textMuted) {
                parseBoldHighlights(currentTip, c.text, c.textMuted)
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .padding(start = hPad, end = hPad, bottom = 92.dp)
                    .clip(cardShape)
                    .background(c.float)
                    .drawBehind {
                        drawCircle(
                            Brush.radialGradient(
                                0f to wash,
                                0.72f to wash.copy(alpha = 0.01f),
                                1f to Color.Transparent,
                                center = Offset(size.width * 0.14f, size.height * 0.12f),
                                radius = size.width * 0.85f,
                            ),
                            radius = size.width * 0.85f,
                            center = Offset(size.width * 0.14f, size.height * 0.12f),
                        )
                    }
                    .border(0.75.dp, c.border, cardShape)
                    .pressable(enabled = tips.size > 1, role = Press.Chip) {
                        haptics.perform(HapticPattern.Press, fromUser = true)
                        tipIdx = (tipIdx + 1) % tips.size
                        spinCount++
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(orbColor.copy(alpha = 0.9f)),
                    )
                    Text(
                        "Твоя статистика",
                        style = MusixTheme.text.caption.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.02.em,
                            color = c.textSubtle,
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                    if (tips.size > 1) {
                        Icon(
                            MusixIcons.Refresh,
                            contentDescription = "Другой факт",
                            modifier = Modifier
                                .size(13.dp)
                                .graphicsLayer { rotationZ = refreshAngle },
                            tint = c.textSubtle,
                        )
                    }
                }
                AnimatedContent(
                    targetState = styledTip,
                    transitionSpec = {
                        (fadeIn(tween(340)) + slideInVertically(tween(340)) { it / 4 })
                            .togetherWith(fadeOut(tween(200)))
                    },
                    label = "loadingTip",
                ) { tip ->
                    Text(
                        tip,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.body.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 1.44.em,
                        ),
                    )
                }
            }
        }
    }
}

private fun parseBoldHighlights(raw: String, strong: Color, normal: Color) = buildAnnotatedString {
    var i = 0
    var bold = false
    while (i < raw.length) {
        val next = raw.indexOf("**", i)
        if (next < 0) {
            withStyle(SpanStyle(color = if (bold) strong else normal, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)) {
                append(raw.substring(i))
            }
            break
        }
        if (next > i) {
            withStyle(SpanStyle(color = if (bold) strong else normal, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)) {
                append(raw.substring(i, next))
            }
        }
        bold = !bold
        i = next + 2
    }
}
