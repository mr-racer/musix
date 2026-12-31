package ru.musixai.app.feature.player

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.PlayerRepository
import ru.musixai.app.core.data.SoundRepository
import ru.musixai.app.core.model.TrackSound
import ru.musixai.app.core.player.PlayerController
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Warms everything the player shows for the current track, its immediate neighbours (next and previous),
 * and two more tracks ahead:
 * - `/player/context` (facts, vibe phrase, credits, synced lyrics, cover palette);
 * - the 1024 px stage cover in Coil;
 * - `/tracks/{id}/sound` (song sections — intro, verse, chorus, bridge, outro — plus moments and instruments);
 * - `/tracks/{id}/sound/stage` for the current and immediate neighbour tracks when available;
 * - the scrubber envelope.
 * The light covers of the next ten songs are fetched too, for the queue.
 *
 * Each track warms in its own deduplicated coroutine on [scope] rather than `collectLatest`, so swiping to
 * the next song never cancels an in-flight prefetch for that very song.
 */
@Singleton
class PlayerPrefetch @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val player: PlayerController,
    private val repo: PlayerRepository,
    private val sounds: SoundRepository,
) {
    private var started = false
    private val inFlight = ConcurrentHashMap<String, Job>()

    private data class Window(
        val all: List<String>,
        val near: Set<String>,
    )

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        // the queue's own covers: the rows and the stack of «Далее» have them before they are looked at
        scope.launch {
            player.state.map { s -> s.queue.drop((s.index + 1).coerceAtLeast(0)).take(LIGHT_AHEAD).mapNotNull { it.artUri } }.distinctUntilChanged().collect { urls ->
                for (u in urls) SingletonImageLoader.get(ctx).enqueue(ImageRequest.Builder(ctx).data(u).build())
            }
        }
        scope.launch {
            player.state
                .map { s ->
                    val cur = s.trackId
                    val prev = if (s.index > 0) s.queue.getOrNull(s.index - 1)?.trackId else null
                    val upcoming = if (s.index >= 0) s.queue.drop(s.index + 1).take(3).map { it.trackId } else emptyList()
                    val next1 = upcoming.firstOrNull()
                    val near = setOfNotNull(cur, next1, prev)
                    val all = (listOfNotNull(cur, next1, prev) + upcoming.drop(1)).distinct()
                    Window(all = all, near = near)
                }
                .distinctUntilChanged()
                .collect { win ->
                    for (id in win.all) {
                        val wantStage = id in win.near
                        warmTrack(scope, id, wantStage)
                    }
                }
        }
    }

    /** What the «Звук» side draws is still to come: the field, or the stage of a track without one. */
    private fun unlit(id: String, s: TrackSound): Boolean =
        if (s.hasField) sounds.cachedField(id) == null && sounds.cachedStage(id) == null else s.hasStage && sounds.cachedStage(id) == null

    private fun warmTrack(scope: CoroutineScope, id: String, wantStage: Boolean) {
        val existing = inFlight[id]
        if (existing?.isActive == true) return
        val needsContext = repo.cached(id) == null
        val needsSound = sounds.cached(id) == null
        val needsStage = wantStage && sounds.cached(id)?.let { unlit(id, it) } == true
        if (!needsContext && !needsSound && !needsStage) return

        val job = scope.launch {
            try {
                // Context (facts, vibe, lyrics, palette, 1024 px art) and sound (sections, moments) run in parallel
                if (needsContext) launch {
                    val c = runCatching { repo.context(id) }.getOrNull()
                    c?.image?.url(STAGE_PX)?.let { url ->
                        SingletonImageLoader.get(ctx).enqueue(ImageRequest.Builder(ctx).data(url).build())
                    }
                }
                if (needsSound || needsStage) launch {
                    val snd = sounds.cached(id) ?: runCatching { sounds.sound(id) }.getOrNull()
                    if (wantStage && snd != null && unlit(id, snd)) runCatching { if (snd.hasField) sounds.field(id) else sounds.stage(id) }
                }
                if (wantStage && repo.cachedEnvelope(id) == null) {
                    launch { runCatching { repo.envelope(id) } }
                }
            } finally {
                inFlight.remove(id)
            }
        }
        inFlight[id] = job
    }

    companion object {
        /** The variant the cover stage asks for (a phone-wide square). */
        const val STAGE_PX = 1024
        /** How many songs ahead have their light (256 px) covers fetched: a screen of the queue. */
        const val LIGHT_AHEAD = 10
    }
}
