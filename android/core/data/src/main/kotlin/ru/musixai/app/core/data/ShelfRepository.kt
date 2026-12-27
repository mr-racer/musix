package ru.musixai.app.core.data

import app.musix.api.models.HistoryOut
import app.musix.api.models.LibraryShelfOut
import app.musix.api.models.ShelfOut
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import ru.musixai.app.core.database.KvEntity
import ru.musixai.app.core.database.MusixDatabase
import ru.musixai.app.core.model.HistoryDay
import ru.musixai.app.core.model.HistoryPage
import ru.musixai.app.core.model.Shelf
import ru.musixai.app.core.model.ShelfPick
import ru.musixai.app.core.model.ShelfRole
import ru.musixai.app.core.model.ShelfSky
import ru.musixai.app.core.model.Sitting
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

private fun tzMinutes() = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000

/** «Полка» of the library (`GET /library/shelf`): the last answer stays in Room, so the library
 *  opens with it at once and offline. What has been seen of it is kept on this device. */
@Singleton
class ShelfRepository @Inject constructor(
    private val api: MusixApi,
    private val db: MusixDatabase,
    private val realtime: Realtime,
    private val prefs: DevicePrefs,
) {
    val shelf: Flow<Shelf?> = db.mirror().kvFlow(KEY).map { raw ->
        raw?.let { runCatching { ApiJson.decodeFromString(ShelfOut.serializer(), it).model() }.getOrNull() }
    }.distinctUntilChanged()

    /** A shelf the listener has not been to the library for: the dot on its icon. */
    val unseen: Flow<Boolean> = combine(shelf, prefs.shelfSeen) { s, seen -> s != null && s.id != seen }.distinctUntilChanged()

    /** The shelf that was looked through (all five covers, or an album opened): it folds until the next one. */
    val done: Int get() = prefs.shelfDone

    fun markSeen(id: Int) = prefs.seeShelf(id)
    fun markDone(id: Int) { prefs.shelfDone = id }

    /** The app is in the foreground (the socket says `ready`) or the texts have come (`shelf.changed`). */
    fun follow(scope: CoroutineScope): Job = scope.launch {
        realtime.events.collect {
            if (it["type"]?.jsonPrimitive?.contentOrNull in setOf("ready", "shelf.changed")) quietly { refresh() }
        }
    }

    suspend fun refresh() = keep(api.call { screens.libraryShelfApiV2LibraryShelfGet(tzMinutes()) })

    /** «Другая полка»: made on the spot for the next vibe. */
    suspend fun next(): Shelf? = keep(api.call { screens.libraryShelfNextApiV2LibraryShelfNextPost(tzMinutes()) })

    private suspend fun keep(out: LibraryShelfOut): Shelf? {
        val s = out.shelf ?: return null
        db.mirror().putKv(KvEntity(KEY, ApiJson.encodeToString(ShelfOut.serializer(), s)))
        return s.model()
    }

    private companion object { const val KEY = "screen.shelf" }
}

/** «История» (`GET /history`): the newest page stays in Room, the older ones are only read. */
@Singleton
class HistoryRepository @Inject constructor(private val api: MusixApi, private val db: MusixDatabase) {
    val newest: Flow<HistoryPage?> = db.mirror().kvFlow(KEY).map { raw ->
        raw?.let { runCatching { ApiJson.decodeFromString(HistoryOut.serializer(), it).model() }.getOrNull() }
    }.distinctUntilChanged()

    suspend fun refresh() {
        val out = api.call { screens.listeningHistoryApiV2HistoryGet(tzMinutes()) }
        db.mirror().putKv(KvEntity(KEY, ApiJson.encodeToString(HistoryOut.serializer(), out)))
    }

    suspend fun before(day: LocalDate): HistoryPage =
        api.call { screens.listeningHistoryApiV2HistoryGet(tzMinutes(), before = day) }.model()

    private companion object { const val KEY = "screen.history" }
}

/** A refresh nobody waits for: a failure leaves what is shown. */
suspend fun quietly(block: suspend () -> Unit) {
    try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
}

internal fun ShelfOut.model() = Shelf(
    id = id,
    nextAt = nextAt.toInstant().toEpochMilli(),
    name = name,
    after = after,
    recent = recent,
    albums = items.map { x ->
        ShelfPick(
            id = x.album.id.toString(), title = x.album.title, artist = x.album.albumArtist?.name,
            year = x.album.originalYear ?: x.album.year, image = x.album.coverImageId?.let { images[it] }?.model(),
            role = ShelfRole.of(x.role.value), plays = x.plays, songs = x.songs, heard = x.heard,
            lastPlayedAt = x.lastPlayedAt?.toInstant()?.toEpochMilli(), song = x.song, songPlays = x.songPlays, text = x.text,
        )
    },
    sky = sky?.let { ShelfSky(it.kind.value, it.index, it.song) },
    writing = writing,
)

internal fun HistoryOut.model(): HistoryPage {
    val byId = tracks.mapValues { it.value.model() }
    return HistoryPage(
        days = days.map { d ->
            HistoryDay(d.day, d.listenedMin, d.sittings.map { s ->
                Sitting(
                    from = s.startedAt.toInstant().toEpochMilli(), to = s.endedAt.toInstant().toEpochMilli(),
                    source = s.source?.value, tracks = s.trackIds.mapNotNull { byId[it.toString()] },
                )
            })
        },
        next = next,
        images = images.mapValues { it.value.model() },
    )
}
