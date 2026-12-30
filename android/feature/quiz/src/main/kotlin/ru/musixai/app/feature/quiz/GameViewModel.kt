package ru.musixai.app.feature.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.DayGame
import ru.musixai.app.core.data.DayQuestion
import ru.musixai.app.core.data.DayReveal
import ru.musixai.app.core.data.QuizRepository
import ru.musixai.app.core.player.ClipPlayer
import ru.musixai.app.core.player.PlayerController
import java.time.LocalDate
import javax.inject.Inject

data class GameUi(
    val game: DayGame? = null,
    val failed: Boolean = false,
    /** The question on the screen. */
    val at: Int = 0,
    /** The option said, while the server has not yet told what is right. */
    val picked: Int? = null,
    val years: Int = 0,
    val sending: Boolean = false,
    /** The day is played and shown as a whole; [fresh]: just now, so its bars fly in. */
    val result: Boolean = false,
    val fresh: Boolean = false,
    val playingTrackId: String? = null,
    val isPlaying: Boolean = false,
) {
    val question: DayQuestion? get() = game?.questions?.getOrNull(at)
    val reveal: DayReveal? get() = game?.answers?.getOrNull(at)
    val lastOne: Boolean get() = game != null && at >= game.questions.lastIndex
    /** The songs of the day in the order they were asked about. */
    val songs: List<String> get() = game?.answers.orEmpty().mapNotNull { it.trackId }.distinct()
}

/** Where the scale of years stands before it is touched. */
internal fun DayQuestion.middle(): Int = (lo + hi) / 2

/**
 * «Игра дня»: ten questions of one's own date. The server deals them, keeps the answers and says what was
 * right, so leaving in the middle loses nothing. A clip plays in [ClipPlayer], away from the queue.
 */
@HiltViewModel
class GameViewModel @Inject constructor(private val repo: QuizRepository, private val player: PlayerController, private val clips: ClipPlayer) : ViewModel() {
    private val day = LocalDate.now()
    private val _ui = MutableStateFlow(GameUi())
    val ui: StateFlow<GameUi> = _ui
    val clip: StateFlow<ClipPlayer.State> = clips.state
    private val _notes = Channel<String>(Channel.BUFFERED)
    val notes: Flow<String> = _notes.receiveAsFlow()
    private var coming: Job? = null
    private var awake = true

    init {
        load()
        viewModelScope.launch { player.state.map { it.trackId to it.isPlaying }.distinctUntilChanged().collect { (id, on) -> _ui.update { it.copy(playingTrackId = id, isPlaying = on) } } }
    }

    fun load() = viewModelScope.launch {
        _ui.update { it.copy(failed = false) }
        val g = runCatching { repo.dayGame(day) }.getOrNull()
        if (g == null) { _ui.update { it.copy(failed = true) }; return@launch }
        val at = g.answers.size
        _ui.update { it.copy(game = g, at = at.coerceAtMost(g.questions.lastIndex), years = g.questions.getOrNull(at)?.middle() ?: 0, result = at >= g.questions.size) }
        arrive()
    }

    fun left(): Float = clips.left()

    /** The question is on the screen: a clip starts by itself once the page has settled. */
    private fun arrive() {
        coming?.cancel()
        val url = _ui.value.takeIf { !it.result && it.reveal == null }?.question?.clipUrl ?: return
        clips.prepare(url)
        coming = viewModelScope.launch { delay(ARRIVE_MS); if (awake && _ui.value.reveal == null) clips.play(url) }
    }

    fun replay() { _ui.value.takeIf { it.reveal == null && !it.sending }?.question?.clipUrl?.let { coming?.cancel(); clips.play(it) } }

    /** Out of sight: silent, and the sound is given back. On the way back a clip waits for a touch. */
    fun rest(asleep: Boolean) { awake = !asleep; if (asleep) { coming?.cancel(); clips.release() } }

    fun setYears(v: Int) = _ui.update { if (it.reveal == null && !it.sending) it.copy(years = v) else it }

    fun answer(option: Int? = null) {
        val s = _ui.value
        val q = s.question ?: return
        if (s.sending || s.reveal != null) return
        coming?.cancel()
        clips.stop()
        _ui.update { it.copy(sending = true, picked = option) }
        viewModelScope.launch {
            val got = runCatching { repo.dayAnswer(day, q.n, option, if (q.kind == "years") s.years else null) }.getOrNull()
            if (got == null) {
                _ui.update { it.copy(sending = false, picked = null) }
                _notes.trySend("Нет связи. Ответ не отправлен, попробуй ещё раз.")
                return@launch
            }
            val (r, status) = got
            _ui.update { it.copy(sending = false, game = it.game?.let { g -> g.copy(status = status, answers = g.answers + r) }) }
            // the next clip is loaded while this answer is being read
            _ui.value.game?.questions?.getOrNull(s.at + 1)?.clipUrl?.let { if (awake) clips.prepare(it) }
        }
    }

    fun next() {
        val s = _ui.value
        if (s.reveal == null) return
        if (s.lastOne) { clips.release(); _ui.update { it.copy(result = true, fresh = true) }; return }
        _ui.update { it.copy(at = it.at + 1, picked = null, years = it.game?.questions?.getOrNull(it.at + 1)?.middle() ?: 0) }
        arrive()
    }

    /** The songs of the day as a list, from [trackId]; the one that plays pauses. */
    fun play(trackId: String? = null) {
        val s = _ui.value
        val ids = s.songs
        if (ids.isEmpty()) return
        val now = s.playingTrackId
        if (if (trackId == null) now in ids else now == trackId) player.toggle() else player.playTracks(ids, trackId?.let(ids::indexOf)?.coerceAtLeast(0) ?: 0, "queue")
    }

    override fun onCleared() { clips.release() }

    private companion object { const val ARRIVE_MS = 460L }
}
