package ru.musixai.app.feature.home

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.CatalogRepository
import ru.musixai.app.core.data.HomeRepository
import ru.musixai.app.core.data.LibraryRepository
import ru.musixai.app.core.data.buildCatalogSearchResults
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import ru.musixai.app.core.model.CatalogSearchResults
import ru.musixai.app.core.model.Home
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.model.Vibe
import ru.musixai.app.core.player.PlayerController
import ru.musixai.app.core.player.PlayerState
import ru.musixai.app.core.player.QueueMode
import javax.inject.Inject

/** [ready] once the phone's own state (the player, the wave's choice) is known: until then nothing is claimed.
 *  [heard]: songs of the album of the day heard on this phone since the home came (the
 *  server's `heard` catches up on the next fetch). */
data class HomeUi(
    val home: Home? = null,
    val ready: Boolean = true,
    val refreshing: Boolean = false,
    val tracks: Int = 0,
    val player: PlayerState = PlayerState(),
    val tune: Tune = Tune(),
    val heard: Set<String> = emptySet(),
    val searchResults: CatalogSearchResults = CatalogSearchResults(ready = true),
)

/** «Настроить волну»: open or not, the choice, a failed save.
 *  [shown] is the choice just tapped: it holds until the save lands, so a tap never flickers
 *  back to the old chip for the half second of the round trip (the owner, 2026-10-02). */
data class Tune(
    val open: Boolean = false, val familiarity: String = "mix", val sound: String? = null,
    val error: String? = null, val shown: Pair<String, String?>? = null,
)

private data class HomeSearchLocal(
    val input: String = "",
    val committedQuery: String = "",
    val loading: Boolean = false,
    val skeletonHold: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val trackImages: Map<String, Image> = emptyMap(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: HomeRepository,
    private val catalog: CatalogRepository,
    library: LibraryRepository,
    private val player: PlayerController,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val tune = MutableStateFlow(Tune())
    private val heard = MutableStateFlow<Pair<String, Set<String>>>("" to emptySet())  // (album·day, ids)
    private val searchLocal = MutableStateFlow(HomeSearchLocal())
    private var searchJob: Job? = null

    private val searchResultsFlow = combine(
        searchLocal,
        catalog.allAlbums.onStart<List<AlbumCard>?> { emit(null) },
        catalog.allArtists.onStart<List<ArtistCard>?> { emit(null) },
    ) { s, albums, artists ->
        if (albums == null || artists == null || s.skeletonHold) {
            CatalogSearchResults(query = s.input.trim(), loading = true, ready = false)
        } else {
            buildCatalogSearchResults(
                rawQuery = s.committedQuery,
                artists = artists,
                albums = albums,
                tracks = s.tracks,
                trackImages = s.trackImages,
                loading = s.loading,
                ready = true,
            )
        }
    }

    val ui: StateFlow<HomeUi> = combine(
        // null until there is a home: the orb and the search must not wait for it on a new account
        repo.home.onStart<Home?> { emit(null) },
        combine(refreshing, library.trackCount, ::Pair),
        player.state,
        combine(tune, repo.wave) { t, w -> val v = t.shown ?: w; t.copy(familiarity = v.first, sound = v.second) },
        combine(heard, searchResultsFlow, ::Pair),
    ) { h, (r, n), p, t, (s, sr) ->
        val key = h?.dayAlbum?.let { "${it.albumId}·${it.day}" }
        HomeUi(h, true, r, n, p, t, if (s.first == key) s.second else emptySet(), sr)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi(ready = false))

    init {
        refresh()
        // a song of the album of the day is heard here once half of it (or four minutes) has
        // played: the server's own rule, so the beads fill while the song is still on
        viewModelScope.launch {
            combine(repo.home, player.state, ::Pair).collect { (h, p) ->
                val d = h.dayAlbum ?: return@collect
                val id = p.trackId ?: return@collect
                if (p.durationMs <= 0 || p.positionMs < minOf(HEARD_MS, p.durationMs / 2) || d.tracks.none { it.id == id }) return@collect
                val key = "${d.albumId}·${d.day}"
                heard.update { (k, ids) -> key to (if (k == key) ids else emptySet()) + id }
            }
        }
    }

    fun setSearchQuery(q: String) {
        searchJob?.cancel()
        val trimmed = q.trim()
        if (trimmed.isEmpty()) {
            searchLocal.update {
                HomeSearchLocal()
            }
            return
        }
        val showSkeleton = searchLocal.value.committedQuery.isEmpty() || searchLocal.value.skeletonHold
        searchLocal.update {
            it.copy(
                input = q,
                loading = true,
                skeletonHold = showSkeleton,
            )
        }
        searchJob = viewModelScope.launch {
            val t0 = SystemClock.uptimeMillis()
            delay(130)
            val (tracks, imgs) = runCatching { catalog.searchTracks(trimmed, 8) }.getOrDefault(emptyList<Track>() to emptyMap())
            if (showSkeleton) {
                val elapsed = SystemClock.uptimeMillis() - t0
                if (elapsed < 220L) delay(220L - elapsed)
            }
            searchLocal.update {
                it.copy(
                    committedQuery = trimmed,
                    loading = false,
                    skeletonHold = false,
                    tracks = tracks,
                    trackImages = imgs,
                )
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchLocal.value = HomeSearchLocal()
    }

    fun playSearchTrack(track: Track) = player.playTracks(listOf(track.id), 0, "home_search")

    /** «Слушать» on the album of the day: from the first song not heard yet (from the top when
     *  it is played through); when this album is the queue already, pause / resume it. */
    fun albumDay() {
        val d = ui.value.home?.dayAlbum ?: return
        val p = player.state.value
        val ids = d.tracks.map { it.id }
        if (p.mode == QueueMode.LIST && p.trackId in ids) return player.toggle()
        val here = ui.value.heard
        val first = d.tracks.indexOfFirst { it.durationMs > AlbumDayText.SKIT_MS && !it.heard && it.id !in here }
        player.playTracks(ids, if (first < 0 || AlbumDayText.progress(d.tracks, here).done) 0 else first, "album")
    }

    fun closeTune() = tune.update { it.copy(open = false) }

    fun refresh() = viewModelScope.launch {
        refreshing.value = true
        var wait = 2_000L
        // with nothing kept from before the page has only its placeholders: it keeps asking
        while (runCatching { repo.refresh() }.isFailure && ui.value.home == null) { delay(wait); wait = (wait * 2).coerceAtMost(30_000L) }
        refreshing.value = false
    }

    /** The orb: start «Поток», or pause/resume it when it is the queue already. */
    fun orb() {
        val p = player.state.value
        if (p.mode == QueueMode.STREAM && p.trackId != null) player.toggle() else player.startStream()
    }

    /** «Настроить волну» opens and closes. */
    fun toggleTune() = tune.update { it.copy(open = !it.open, error = null, shown = if (restart?.isActive == true) it.shown else null) }

    private var restart: kotlinx.coroutines.Job? = null

    /** The ring or the wave under it came to rest on another choice. It shows at once, and only a failed save takes it back.
     *  A playing «Поток» restarts once the hand is done (600 ms), not on every turn. */
    fun setWave(familiarity: String, sound: String?) {
        val now = tune.value.shown ?: ui.value.tune.let { it.familiarity to it.sound }
        if (now != familiarity to sound) choose(familiarity, sound)
    }

    private fun choose(fam: String, sound: String?) {
        tune.update { it.copy(shown = fam to sound, error = null) }
        restart?.cancel()
        restart = viewModelScope.launch {
            val ok = runCatching { repo.setWave(fam, sound) }.isSuccess
            if (!ok) {
                tune.update { if (it.shown != fam to sound) it else it.copy(shown = null, error = "Не сохранилось: нет связи") }
                delay(ERROR_MS)
                tune.update { it.copy(error = null) }
                return@launch
            }
            kotlinx.coroutines.delay(600)
            // the mirror has it by now: let go, so a change made on another device shows here
            tune.update { if (it.shown == fam to sound) it.copy(shown = null) else it }
            val s = player.state.value
            if (s.mode == QueueMode.STREAM && s.trackId != null) player.startStream()
        }
    }

    private companion object {
        const val ERROR_MS = 4_000L
        const val HEARD_MS = 240_000L
    }

    /** A вайбик plays its tracks as a queue (autoplay continues it, like the web). */
    fun playVibe(v: Vibe) = player.playTracks(v.tracks.map { it.id }, 0, context = "queue")
}
