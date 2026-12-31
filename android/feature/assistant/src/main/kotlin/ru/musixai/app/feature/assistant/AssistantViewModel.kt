package ru.musixai.app.feature.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ru.musixai.app.core.common.ApiError
import ru.musixai.app.core.data.AssistantFrontRepository
import ru.musixai.app.core.data.AssistantTurns
import ru.musixai.app.core.data.AsxAnswer
import ru.musixai.app.core.data.AsxFrame
import ru.musixai.app.core.data.AsxHint
import ru.musixai.app.core.data.AsxOptions
import ru.musixai.app.core.data.AsxTrack
import ru.musixai.app.core.data.AsxTurn
import ru.musixai.app.core.data.FrontMoment
import ru.musixai.app.core.data.FrontRequest
import ru.musixai.app.core.data.HomeRepository
import ru.musixai.app.core.data.PastAnswer
import ru.musixai.app.core.data.PlaylistRepository
import ru.musixai.app.core.data.QuizRepository
import ru.musixai.app.core.data.StatsRepository
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.player.PlayerController
import java.time.LocalDateTime
import java.time.OffsetDateTime
import javax.inject.Inject

/** An answer never flashes past: the orb gets at least this long to come out, work and say what it does. */
internal const val THINK_MS = 1_000L

/** A stage line stands long enough to be read before the next one takes its place. */
private const val LINE_MS = 560L

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val turns: AssistantTurns,
    private val fronts: AssistantFrontRepository,
    private val quiz: QuizRepository,
    private val player: PlayerController,
    private val playlists: PlaylistRepository,
    private val stats: StatsRepository,
    home: HomeRepository,
) : ViewModel() {
    // the shell has fetched the page ahead (AssistantWarmup): the first frame is drawn with it
    private val _ui = MutableStateFlow(now(home.sky).let { m -> AssistantUi(moment = m, front = fronts.ready(m), day = quiz.known(m.day)) })
    val ui: StateFlow<AssistantUi> = _ui

    private val _notes = Channel<String>(Channel.BUFFERED)
    /** One line for a toast. */
    val notes: Flow<String> = _notes.receiveAsFlow()

    private var asking: Job? = null
    private var loading: Job? = null
    private var nextId = 1L
    private var sky = home.sky
    /** Answers opened from the history in this visit: the second time there is nothing to wait for. */
    private val opened = LinkedHashMap<String, AsxTurn>()

    init {
        viewModelScope.launch { home.home.map { it.weather?.kind.orEmpty() }.distinctUntilChanged().collect { sky = it; refresh() } }
        viewModelScope.launch { stats.listeningPhrases.collect { l -> if (l.isNotEmpty()) _ui.update { it.copy(statsPhrases = l.shuffled()) } } }
        // kept ones are read at once; only a phone that has none asks, and not while the page itself is on its way
        viewModelScope.launch { delay(4_000); if (_ui.value.statsPhrases.isEmpty()) runCatching { stats.refresh() } }
        viewModelScope.launch {
            // only the song and play/pause: never the 4 Hz position
            player.state.map { it.trackId to it.isPlaying }.distinctUntilChanged().collect { (id, on) -> _ui.update { it.copy(playingTrackId = id, isPlaying = on) } }
        }
    }

    private fun now(sky: String) = FrontMoment.at(LocalDateTime.now(), sky)

    /** The page for this moment. Called when the page comes back too: the hour and the day move on by themselves. */
    fun refresh(force: Boolean = false) {
        val m = now(sky)
        val old = _ui.value
        viewModelScope.launch { runCatching { quiz.dayStatus(m.day) }.onSuccess { d -> _ui.update { it.copy(day = d) } } }
        val same = old.front != null && old.moment.day == m.day && old.moment.part == m.part && old.moment.sky == m.sky
        if (same && !force && fronts.fresh(m)) return
        if (!same) _ui.update { it.copy(moment = m, front = fronts.ready(m) ?: it.front, deal = 0) }
        loading?.cancel()
        loading = viewModelScope.launch {
            if (!same) fronts.kept(m)?.let { f -> _ui.update { it.copy(front = f) } }
            try {
                val f = if (force) fronts.load(m) else fronts.warm(m)
                _ui.update { it.copy(front = f, offline = false, asleep = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiError && e.status == 403) _ui.update { it.copy(asleep = true) }
                else _ui.update { it.copy(offline = it.front == null) }
            }
        }
    }

    fun setInput(v: String) = _ui.update { it.copy(input = v) }
    fun setMode(m: AssistantMode) = _ui.update { it.copy(mode = m) }
    fun nextDeal() = _ui.update { it.copy(deal = it.deal + 1) }

    /** A ready request: chosen by rules on the server, no model on the way. */
    fun ask(r: FrontRequest) = start(r.name, AsxOptions(hint = AsxHint("ready", name = r.key)), orbNamed(r.orb))

    /** What was typed on the page: the chosen mode says what kind of a line it is. */
    fun submit(text: String = _ui.value.input) {
        val line = text.trim()
        if (line.isEmpty()) return
        val m = _ui.value.mode
        _ui.update { it.copy(input = "") }
        start(line.replaceFirstChar { it.uppercase() }, AsxOptions(intent = m.intent), m.orb)
    }

    /** «Спросить ещё»: the same talk goes on, so the planner is free to understand it anew. */
    fun follow(text: String) {
        val line = text.trim()
        val prev = _ui.value.last ?: return
        if (line.isEmpty()) return
        _ui.update { it.copy(input = "") }
        val about = prev.turn?.answer?.subject
        go(line.replaceFirstChar { it.uppercase() }, AsxOptions(contextId = prev.turn?.contextId, subjectTrackId = about?.trackId,
            subjectArtistSlug = about?.takeIf { it.trackId == null }?.artistSlug), DotOrbState.Working)
    }

    /** A question written beforehand (a card of the deck, «Копнуть глубже»). [anew]: not a part of the talk on the screen. */
    fun ask(text: String, opts: AsxOptions, anew: Boolean) = if (anew) start(text, opts, orbStateForIntent(opts.intent)) else go(text, opts, orbStateForIntent(opts.intent))

    private fun start(title: String, opts: AsxOptions, orb: DotOrbState) {
        halt()
        _ui.update { it.copy(thread = emptyList()) }
        go(title, opts, orb)
    }

    private fun go(title: String, opts: AsxOptions, orb: DotOrbState) {
        val before = _ui.value.thread
        val t = ThreadTurn(id = nextId++, query = title, opts = opts)
        _ui.update { u -> u.copy(thread = before + t, stage = "", orb = orb, offline = false, tipSeed = u.tipSeed + 1, statsPhrases = u.statsPhrases.shuffled()) }
        val slots = before.lastOrNull()?.turn?.slots
        run(t, slots, before, THINK_MS) { got -> copy(turn = got, intent = got.intent ?: intent, stream = null, shown = got.songIds()) }
    }

    /** «Другие»: the same request, other songs. The ones on the screen leave only when the others are here. */
    fun others(id: Long) {
        val t = _ui.value.thread.firstOrNull { it.id == id } ?: return
        if (t.turn == null || _ui.value.busy) return
        change(id) { copy(changing = true) }
        _ui.update { it.copy(orb = DotOrbState.Solving, stage = "") }
        val seen = (t.shown + t.turn.songIds()).distinct().takeLast(KEEP_SHOWN)
        val slots = JsonObject(t.turn.slots.orEmpty() + ("last_playlist_ids" to JsonArray(seen.map(::JsonPrimitive))))
        run(t, slots, _ui.value.thread.takeWhile { it.id != id }, 420L) { got ->
            if (got.empty || got.songIds().isEmpty()) { _notes.trySend("Других песен для этого больше нет"); copy(changing = false) }
            else copy(turn = got, changing = false, edition = edition + 1, shown = (seen + got.songIds()).distinct(), savedPlaylistId = null)
        }
    }

    private fun run(t: ThreadTurn, slots: JsonObject?, before: List<ThreadTurn>, atLeast: Long, land: ThreadTurn.(AsxTurn) -> ThreadTurn) {
        val history = before.takeLast(4).flatMap { h ->
            listOf("user" to h.query, "assistant" to (h.turn?.answer?.text ?: h.turn?.playlist?.title ?: "")).filter { it.second.isNotBlank() }
        }
        val lines = MutableStateFlow("")
        asking?.cancel()
        asking = viewModelScope.launch {
            val began = System.currentTimeMillis()
            // the lines come from the server as it works; the last one waits until the one before has been read
            val reader = launch { lines.filter { it.isNotBlank() }.collect { l -> _ui.update { it.copy(stage = l) }; delay(LINE_MS) } }
            val silence = launch { delay(380); lines.compareAndSet("", if (t.ready) "Смотрю в библиотеку" else "Разбираю запрос") }
            try {
                val got = turns.send(t.query, t.opts, history, slots, if (t.ready) null else player.state.value.trackId) { f -> onFrame(t, f, lines) }
                delay((atLeast - (System.currentTimeMillis() - began)).coerceAtLeast(0L))
                change(t.id) { land(got) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiError && e.status == 403) _ui.update { it.copy(asleep = true) }
                if (_ui.value.thread.any { it.id == t.id && it.changing }) { _notes.trySend("Не получилось. Проверьте связь"); change(t.id) { copy(changing = false) } }
                else change(t.id) { copy(failed = true, stream = null) }
            } finally {
                reader.cancel(); silence.cancel()
                if (asking === coroutineContext[Job]) _ui.update { it.copy(stage = "", orb = null) }
            }
        }
    }

    private fun onFrame(t: ThreadTurn, f: AsxFrame, lines: MutableStateFlow<String>) {
        if (f.stage == "answer_delta") { change(t.id) { copy(stream = f.text?.ifEmpty { null }, intent = f.intent ?: intent) }; return }
        f.human?.takeIf { it.isNotBlank() }?.let { lines.value = it }
        val orb = when {
            f.stage == "rerank" -> DotOrbState.Solving
            f.stage == "web" || f.stage == "search_web" -> DotOrbState.Searching
            t.ready -> return
            f.intent != null -> orbStateForIntent(f.intent)
            else -> return
        }
        _ui.update { it.copy(orb = orb) }
        if (f.intent != null) change(t.id) { copy(intent = f.intent) }
    }

    private fun change(id: Long, by: ThreadTurn.() -> ThreadTurn) = _ui.update { u -> u.copy(thread = u.thread.map { if (it.id == id) it.by() else it }) }

    /** Stops what is being asked; what has been written of an answer stays as the answer. */
    fun halt() {
        asking?.cancel()
        asking = null
        _ui.update { u ->
            u.copy(stage = "", orb = null, thread = u.thread.map { t ->
                when {
                    t.changing -> t.copy(changing = false)
                    t.turn == null && !t.stream.isNullOrBlank() -> t.copy(stream = null, turn = AsxTurn(
                        intent = t.intent ?: "general", playlist = null, search = null,
                        answer = AsxAnswer(t.stream, emptyList(), null, null, null, null, true, emptyList(), emptyList()),
                        clarify = emptyList(), disambiguate = emptyList(), slots = null, contextId = null, error = null))
                    else -> t
                }
            })
        }
    }

    /** The answer has left the screen: the page is itself again. */
    fun close() {
        halt()
        _ui.value.last?.turn?.contextId?.let { id -> viewModelScope.launch { turns.release(id) } }
        _ui.update { it.copy(thread = emptyList(), input = "") }
    }

    /** Back from «Спросить ещё»: the answer before it. */
    fun stepBack() { halt(); _ui.update { it.copy(thread = it.thread.dropLast(1), input = "") } }

    // ── the history ─────────────────────────────────────────────────────

    fun loadPast(more: Boolean = false) {
        val from = _ui.value.pastMore
        if (more && from == null) return
        viewModelScope.launch {
            runCatching { fronts.past(if (more) from else null, if (more) 30 else 12) }.onSuccess { p ->
                _ui.update { u -> u.copy(past = if (more) (u.past + p.items).distinctBy { it.turnId } else p.items, pastMore = p.more) }
            }
        }
    }

    /** An answer already given comes back as it was: nothing is searched again. */
    fun open(p: PastAnswer) {
        halt()
        val key = p.key
        val opts = if (key != null) AsxOptions(hint = AsxHint("ready", name = key)) else AsxOptions(intent = p.intent)
        val kept = opened[p.turnId]
        val t = ThreadTurn(id = nextId++, query = p.title, opts = opts, intent = p.intent, turn = kept, live = false, shown = kept?.songIds().orEmpty())
        _ui.update { it.copy(thread = listOf(t)) }
        if (kept == null) asking = viewModelScope.launch {
            val got = runCatching { turns.open(p.turnId) }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (got == null) change(t.id) { copy(failed = true) }
            else {
                opened[p.turnId] = got
                if (opened.size > 24) opened.remove(opened.keys.first())
                change(t.id) { copy(turn = got, shown = got.songIds()) }
            }
        }
    }

    // ── what is done with the songs ─────────────────────────────────────

    fun play(track: Track) = player.playTracks(listOf(track.id), 0, "queue")

    fun play(rows: List<AsxTrack>, index: Int) {
        val ids = rows.mapNotNull { it.id }
        if (ids.isEmpty()) return
        player.playTracks(ids, rows.getOrNull(index)?.id?.let(ids::indexOf)?.coerceAtLeast(0) ?: 0, "queue")
    }

    /** The big button: this list plays, or the one that plays pauses. */
    fun playOrPause(rows: List<AsxTrack>) {
        val id = _ui.value.playingTrackId
        if (id != null && rows.any { it.id == id }) player.toggle() else play(rows, 0)
    }

    fun save(id: Long) {
        val t = _ui.value.thread.firstOrNull { it.id == id } ?: return
        val list = t.turn?.playlist ?: return
        if (t.savingPlaylist || t.savedPlaylistId != null) return
        change(id) { copy(savingPlaylist = true) }
        viewModelScope.launch {
            val saved = runCatching { playlists.create(if (t.ready) t.query else list.title ?: t.query, null).also { pid -> playlists.add(pid, list.tracks.mapNotNull { it.id }) } }.getOrNull()
            change(id) { copy(savingPlaylist = false, savedPlaylistId = saved) }
            _notes.trySend(if (saved != null) "Плейлист сохранён в библиотеке" else "Не получилось сохранить")
        }
    }

    suspend fun artistId(slug: String): String? = turns.artistId(slug)

    private companion object {
        const val KEEP_SHOWN = 120
    }
}

private fun AsxTurn.songIds(): List<String> = playlist?.tracks?.mapNotNull { it.id }.orEmpty()
