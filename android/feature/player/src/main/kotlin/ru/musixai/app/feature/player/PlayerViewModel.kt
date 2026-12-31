package ru.musixai.app.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import ru.musixai.app.core.data.PlayerRepository
import ru.musixai.app.core.data.AssistantRepository
import ru.musixai.app.core.data.PlaylistRepository
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Palette
import ru.musixai.app.core.model.Playlist
import ru.musixai.app.core.model.SoundField
import ru.musixai.app.core.model.StageFrames
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.model.TrackSound
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import ru.musixai.app.core.model.PlayerContext
import ru.musixai.app.core.player.Handoff
import ru.musixai.app.core.player.PlayerController
import ru.musixai.app.core.player.PlayerState
import javax.inject.Inject

/** A track the answer offers: its card stands where the text puts `[[n]]`. */
data class PickCard(val id: String, val title: String, val artist: String, val image: Image?)

data class ChatEntry(
    val mine: Boolean,
    val text: String,
    val cards: List<PickCard> = emptyList(),
)

/** The answer's text as the model should see it again: without the card marks. */
internal fun unmarked(text: String): String =
    text.replace(Regex("""[ \t]*\[\[\d{1,2}]][ \t]*"""), "").replace(Regex("""\n{3,}"""), "\n\n").trim()

data class PlayerUi(
    val player: PlayerState = PlayerState(),
    val context: PlayerContext? = null,
    val palette: Palette? = null,
    val envelope: ByteArray? = null,
    val sound: TrackSound? = null,   // the form, the moments and the parts of the mix
    val stage: StageFrames? = null,  // the live frames of the «Звук» side, for a track without a field
    val field: SoundField? = null,   // the sound field of the «Звук» side
    val lyricsOpen: Boolean = false,
    val queueOpen: Boolean = false,
    val burst: Pair<String, Long>? = null,  // (fire|water, nonce): the combustion replays per tap
    val addOpen: Boolean = false,
    val chatOpen: Boolean = false,
    val chat: List<ChatEntry> = emptyList(),
    val chatStage: String? = null,
    val chatStream: String? = null,               // the reply so far, while the model writes it
    val chatPicks: List<PickCard> = emptyList(),  // «что послушать после»: its tracks, known before its words
    val chatFor: String? = null,                  // the chat belongs to this track (v1 useTrackChat(trackId))
    val devicesOpen: Boolean = false,              // «Слушать на…»
    val devices: List<Handoff.Device>? = null,     // null: loading
    val remote: Handoff.Remote? = null,            // the account plays on another device
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val player: PlayerController,
    private val repo: PlayerRepository,
    private val playlists: PlaylistRepository,
    private val assistant: AssistantRepository,
    private val handoff: Handoff,
    private val sounds: ru.musixai.app.core.data.SoundRepository,
    private val library: ru.musixai.app.core.data.LibraryRepository,
) : ViewModel() {
    val allPlaylists = playlists.playlists

    private data class TrackAbout(
        val trackId: String? = null,
        val context: PlayerContext? = null,
        val sound: TrackSound? = null,
        val stage: StageFrames? = null,
        val field: SoundField? = null,
        val palette: Palette? = null,
    )

    private val local = MutableStateFlow(PlayerUi())
    private val current = player.state.map { it.trackId }.distinctUntilChanged()

    // The prefetcher has usually warmed context, sound (sections/moments) and stage before the track starts.
    // All three load concurrently here and tag every emission with [id], while [ui] also checks the LruCaches
    // synchronously so a swipe transitions atomically on frame 0 without flashing null or stale sections.
    private val about = current.flatMapLatest { id ->
        channelFlow {
            if (id == null) {
                send(TrackAbout())
                return@channelFlow
            }
            var ctx = repo.cached(id)
            var snd = sounds.cached(id)
            var st = sounds.cachedStage(id)
            var fl = sounds.cachedField(id)
            var pal = ctx?.image?.palette
            send(TrackAbout(id, ctx, snd, st, fl, pal))

            val lock = Any()
            suspend fun push() {
                val snap = synchronized(lock) { TrackAbout(id, ctx, snd, st, fl, pal ?: ctx?.image?.palette) }
                send(snap)
            }

            if (pal == null) launch {
                val mirrorPal = runCatching {
                    library.track(id)?.coverImageId?.let { cid -> library.images(listOf(cid))[cid]?.palette }
                }.getOrNull()
                if (mirrorPal != null) {
                    val changed = synchronized(lock) { if (pal == null) { pal = mirrorPal; true } else false }
                    if (changed) push()
                }
            }
            if (ctx == null) launch {
                val loaded = runCatching { repo.context(id) }.getOrNull()
                if (loaded != null) {
                    synchronized(lock) {
                        ctx = loaded
                        loaded.image?.palette?.let { pal = it }
                    }
                    push()
                }
            }
            launch {
                val loadedSound = snd ?: sounds.sound(id)
                if (loadedSound != null && snd == null) {
                    synchronized(lock) { snd = loadedSound }
                    push()
                }
                if (loadedSound?.hasField == true && fl == null) {
                    val loadedField = sounds.field(id)
                    if (loadedField != null) {
                        synchronized(lock) { fl = loadedField }
                        push()
                    }
                }
                // the old stage: for a track without a field, or when the field did not come
                if (loadedSound?.hasStage == true && fl == null && st == null) {
                    val loadedStage = sounds.stage(id)
                    if (loadedStage != null) {
                        synchronized(lock) { st = loadedStage }
                        push()
                    }
                }
            }
        }
    }

    // A 404 means "computing now" (the server queues it): ask again soon.
    private val envelope = current.flatMapLatest { id ->
        flow {
            val hit = id?.let(repo::cachedEnvelope)
            emit(hit)
            if (id != null && hit == null) for (attempt in 0 until 8) {
                val e = repo.envelope(id)
                if (e != null) { emit(e); break }
                kotlinx.coroutines.delay(if (attempt < 3) 1_200L else 4_000L)
            }
        }
    }

    /** The play position alone. It ticks 4 times a second, so the screens read it through here — in a
     *  clock or a draw — and [ui] carries none of it: a tick there recomposed the whole player and the bar. */
    val position: StateFlow<Long> = player.state.map { it.positionMs }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), player.state.value.positionMs)
    private val still = player.state.map { it.copy(positionMs = 0L) }.distinctUntilChanged()

    val ui: StateFlow<PlayerUi> = combine(still, about, envelope, local, handoff.remote) { p, ab, env, l, remote ->
        val id = p.trackId
        val matched = ab.takeIf { it.trackId == id }
        val ctx = matched?.context ?: id?.let(repo::cached)
        val snd = matched?.sound ?: id?.let(sounds::cached)
        val st = matched?.stage ?: id?.let(sounds::cachedStage)
        val fl = matched?.field ?: id?.let(sounds::cachedField)
        val pal = ctx?.image?.palette ?: matched?.palette
        l.copy(player = p, context = ctx, palette = pal, envelope = env, sound = snd, stage = st, field = fl,
            remote = remote?.takeIf { it.playing },
            // the conversation is about one song: another song shows none of it, nor its «Думаю…»
            chat = if (l.chatFor == id) l.chat else emptyList(),
            chatStage = l.chatStage.takeIf { l.chatFor == id },
            chatStream = l.chatStream.takeIf { l.chatFor == id },
            chatPicks = if (l.chatFor == id) l.chatPicks else emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerUi())

    /** The pictures of the queue's songs from the phone's own mirror: their blurhash and colours stand in for
     *  covers still on their way. A song met once keeps its picture; no network is asked. */
    val arts: StateFlow<Map<String, Image>> = channelFlow {
        val got = HashMap<String, Image>()
        player.state.map { s -> s.queue.map { it.trackId } }.distinctUntilChanged().collect { ids ->
            val want = ids.filter { it !in got }.distinct()
            if (want.isNotEmpty()) {
                val tracks = runCatching { library.tracks(want) }.getOrDefault(emptyList())
                val images = runCatching { library.images(tracks.mapNotNull { it.coverImageId }) }.getOrDefault(emptyMap())
                for (t in tracks) t.coverImageId?.let(images::get)?.let { got[t.id] = it }
                send(got.toMap())
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The stage's sharp cover (the 1024 px variant the prefetcher warms); the media item's art is 256 px. */
    fun stageArt(trackId: String): String? = repo.cached(trackId)?.image?.url(PlayerPrefetch.STAGE_PX)

    fun toggle() = player.toggle()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seek(ms: Long) = player.seek(ms)
    fun jump(index: Int) = player.jump(index)
    fun move(from: Int, to: Int) = player.move(from, to)
    fun remove(index: Int) = player.remove(index)
    fun toggleLyrics() = local.update { it.copy(lyricsOpen = !it.lyricsOpen) }
    fun toggleQueue() = local.update { it.copy(queueOpen = !it.queueOpen) }

    fun openAdd(open: Boolean) = local.update { it.copy(addOpen = open) }

    /** «Слушать на…»: who is online now. */
    fun openDevices(open: Boolean) {
        local.update { it.copy(devicesOpen = open, devices = null) }
        if (open) viewModelScope.launch { local.update { u -> u.copy(devices = runCatching { handoff.devices() }.getOrDefault(emptyList())) } }
    }

    /** The music goes to [id] (or comes here, when [id] is this phone). */
    fun transferTo(id: java.util.UUID) = viewModelScope.launch {
        runCatching { handoff.transfer(id) }
        local.update { it.copy(devicesOpen = false) }
    }

    /** «Слушать здесь»: this phone takes the music back from the device playing it. */
    fun bringHere() = viewModelScope.launch {
        val me = runCatching { handoff.devices() }.getOrNull()?.firstOrNull { it.current } ?: return@launch
        runCatching { handoff.transfer(me.id) }
    }
    fun toggleChat() = local.update { it.copy(chatOpen = !it.chatOpen) }
    /** ↺ in the track chat: a fresh conversation about the same song. */
    fun clearChat() = local.update { if (it.chatStage != null) it else it.copy(chat = emptyList()) }

    /** The track chat (v1 AIChatDrawer): about this song; with [line], lyric explain. */
    fun shuffle() = player.toggleShuffle()

    private var askJob: kotlinx.coroutines.Job? = null

    /** The listener stops the answer: what came so far is dropped, the turn says it was stopped. */
    fun stopAsk() {
        val job = askJob ?: return
        if (local.value.chatStage == null) return
        job.cancel()
        local.update { u -> u.copy(chatStage = null, chatStream = null, chatPicks = emptyList(), chat = u.chat + ChatEntry(false, STOPPED)) }
    }

    /** «Вернуть»: a removed song goes back where it stood (after the current one, then moved). */
    fun restore(trackId: String, at: Int) = viewModelScope.launch {
        player.playNext(trackId)
        kotlinx.coroutines.delay(250)
        val now = player.state.value.index + 1
        if (at != now) player.move(now, at.coerceAtMost(player.state.value.queue.lastIndex))
    }

    /** The picks of a «what next» answer, dressed from the library mirror (covers offline, at once). */
    private suspend fun dress(picks: List<AssistantRepository.Pick>): List<PickCard> {
        val found = runCatching { library.tracks(picks.map { it.trackId }) }.getOrDefault(emptyList()).associateBy { it.id }
        val images = runCatching { library.images(found.values.mapNotNull { it.coverImageId }) }.getOrDefault(emptyMap())
        return picks.map { p ->
            val t = found[p.trackId]
            PickCard(p.trackId, t?.title ?: p.title, t?.artist ?: p.artist, t?.coverImageId?.let(images::get))
        }
    }

    fun ask(message: String, line: String? = null) {
        val id = player.state.value.trackId ?: return
        if (local.value.chatStage != null) {
            if (local.value.chatFor == id) return
            // the song changed while the answer about the last one was on its way: that one is dropped
            askJob?.cancel()
            local.update { it.copy(chatStage = null, chatStream = null, chatPicks = emptyList()) }
        }
        if (local.value.chatFor != id) local.update { it.copy(chat = emptyList(), chatFor = id) }
        val history = local.value.chat.takeLast(6).map { e -> (if (e.mine) "user" else "assistant") to unmarked(e.text) }
        local.update { it.copy(chatOpen = true, chat = it.chat + ChatEntry(true, message), chatStage = "Думаю…", chatPicks = emptyList()) }
        askJob = viewModelScope.launch {
            val r = runCatching {
                assistant.trackChat(id, message, line, history, onStage = { s -> local.update { it.copy(chatStage = s) } },
                    onText = { t -> local.update { it.copy(chatStream = t.ifEmpty { null }) } },
                    onPicks = { ps -> launch { val cards = dress(ps); local.update { if (it.chatStage != null && it.chatFor == id) it.copy(chatPicks = cards) else it } } })
            }
            if (r.exceptionOrNull() is kotlinx.coroutines.CancellationException) return@launch
            val ans = r.getOrNull()
            // the cards of the stream stay as they are (their covers already drawn); the result only fills gaps
            val streamed = local.value.chatPicks.associateBy { it.id }
            val cards = ans?.tracks.orEmpty().map { t ->
                val s = streamed[t.id]
                PickCard(t.id, t.title, t.artist, s?.image ?: t.coverImageId?.let { ans?.images?.get(it) })
            }
            local.update { u ->
                u.copy(
                    chatStage = null,
                    chatStream = null,
                    chatPicks = emptyList(),
                    chat = u.chat + ChatEntry(mine = false, text = ans?.text ?: "Не получилось ответить", cards = cards),
                )
            }
        }
    }

    fun playRecommended(trackId: String) = player.playTracks(listOf(trackId), 0, context = "assistant")
    /** A song from «О песне»: a producer's other one, a sample. */
    fun playNear(trackId: String) = player.playTracks(listOf(trackId), 0)
    fun queueNext(trackId: String) = player.playNext(trackId)

    /** «+»: the current track into a playlist (offline-first, through the outbox). */
    fun addTo(p: Playlist?, newName: String? = null, close: Boolean = true) = viewModelScope.launch {
        val id = player.state.value.trackId ?: return@launch
        val pid = p?.id ?: playlists.create(newName ?: return@launch)
        playlists.add(pid, listOf(id))
        if (close) local.update { it.copy(addOpen = false) }
    }

    fun react(kind: String) {
        val p = player.state.value
        if (p.taste == kind && p.tasteLocked) return
        local.update { it.copy(burst = kind to System.nanoTime()) }
        player.react(kind)
    }
}
