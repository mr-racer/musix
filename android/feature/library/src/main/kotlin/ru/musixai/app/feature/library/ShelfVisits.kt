package ru.musixai.app.feature.library

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.ShelfRepository
import ru.musixai.app.core.data.quietly
import ru.musixai.app.core.model.Shelf

/** The shelf as it stands on the page. [folded]: it was looked through on an earlier visit. */
@Immutable
data class ShelfUi(val shelf: Shelf? = null, val folded: Boolean = false, val turning: Boolean = false)

/** Where the shelf comes from ([ShelfRepository]; a stand-in in tests). */
internal interface ShelfSource {
    /** The shelf that was looked through. */
    val done: Int
    fun markSeen(id: Int)
    fun markDone(id: Int)
    suspend fun refresh()
    suspend fun next(): Shelf?
}

internal fun ShelfRepository.source() = object : ShelfSource {
    override val done get() = this@source.done
    override fun markSeen(id: Int) = this@source.markSeen(id)
    override fun markDone(id: Int) = this@source.markDone(id)
    override suspend fun refresh() { this@source.refresh() }
    override suspend fun next() = this@source.next()
}

/**
 * Which shelf stands on the page. It never changes under the eyes: a new one that comes while the
 * listener reads waits for the next visit (its texts, though, come into the same shelf). Looked through
 * (every cover, or an album opened from it), it is folded from the next visit on.
 */
internal class ShelfVisits(private val source: ShelfSource, private val scope: CoroutineScope) {
    private val _ui = MutableStateFlow(ShelfUi())
    val ui: StateFlow<ShelfUi> = _ui
    private var latest: Shelf? = null
    private var visit: Job? = null
    private var reading = false
    private val covers = HashSet<Int>()

    fun arrived(shelf: Shelf?) {
        latest = shelf
        if (!reading || shelf?.id == _ui.value.shelf?.id) stand()
    }

    private fun stand() {
        val s = latest?.takeIf { it.albums.isNotEmpty() }
        if (s?.id != _ui.value.shelf?.id) covers.clear()
        _ui.update { if (s?.id == it.shelf?.id) it.copy(shelf = s) else it.copy(shelf = s, folded = s != null && s.id == source.done) }
    }

    /** The library has come on screen. For its first seconds a fresher shelf may still take the place. */
    fun enter() {
        reading = false
        stand()
        _ui.update { it.copy(folded = it.shelf != null && it.shelf.id == source.done) }
        visit?.cancel()
        visit = scope.launch {
            launch { quietly { source.refresh() } }
            delay(READING_AFTER_MS)
            reading = true
        }
    }

    fun leave() { visit?.cancel(); reading = false }

    /** The cover [i] is the chosen one on screen. */
    fun looked(i: Int) {
        val s = _ui.value.shelf ?: return
        source.markSeen(s.id)
        if (covers.add(i) && covers.size > 1) reading = true
        if (covers.size >= s.albums.size) source.markDone(s.id)
    }

    fun opened() { _ui.value.shelf?.let { source.markDone(it.id) } }
    fun unfold() = _ui.update { it.copy(folded = false) }

    fun next(onFail: () -> Unit) {
        if (_ui.value.turning) return
        _ui.update { it.copy(turning = true) }
        scope.launch {
            try {
                source.next()?.let { latest = it; stand() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onFail()
            } finally {
                _ui.update { it.copy(turning = false) }
            }
        }
    }

    companion object { const val READING_AFTER_MS = 4_000L }
}
