package ru.musixai.app.core.data

import app.musix.api.models.AssistantFrontOut
import app.musix.api.models.PastTurnsOut
import app.musix.api.models.ReadyRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import ru.musixai.app.core.common.AppScope
import ru.musixai.app.core.database.KvEntity
import ru.musixai.app.core.database.MusixDatabase
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.SessionStore
import ru.musixai.app.core.network.getJson
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/** What stands for a ready request: its orb, one or two faces, or its covers. */
enum class FrontIcon { Orb, Covers, Artist }

/** A ready request: [key] is what the server is asked for, the rest is how it is said today. */
data class FrontRequest(val key: String, val name: String, val line: String, val icon: FrontIcon, val orb: String, val images: List<Image>)

/** «Вторник, вечер» and one line whose [link] asks for [request]; [tail] ends the sentence. */
data class FrontHello(val title: String, val text: String, val link: String?, val tail: String, val request: FrontRequest?)

/** A card of «Из твоей музыки»: one thing worth knowing, nothing to play. */
data class FrontFact(
    val kind: String, val title: String, val text: String, val line: String?, val track: Track?, val artistSlug: String?,
    val images: List<Image>, val years: List<Pair<String, Int>>,
)

data class AssistantFront(
    val hello: FrontHello, val part: String, val sky: String, val deals: List<List<FrontRequest>>, val cards: List<FrontFact>,
    val placeholder: String, val examples: Map<String, List<String>>,
)

/** An answer kept on the server: opened again as it was, nothing is computed. [key] when it was a ready request. */
data class PastAnswer(
    val turnId: String, val title: String, val intent: String?, val key: String?, val at: OffsetDateTime,
    val songs: Int, val covers: List<Image>, val said: String?,
)

data class PastAnswers(val items: List<PastAnswer>, val more: OffsetDateTime?)

/** The moment a page is made for: another day, hour of the day or sky asks for another page. */
data class FrontMoment(val day: LocalDate, val hour: Int, val sky: String) {
    val part: String get() = when (hour) { in 5..10 -> "morning"; in 11..16 -> "day"; in 17..22 -> "evening"; else -> "night" }
    internal val stamp: String get() = "$day $part $sky"

    companion object {
        /** The hours at which another page is due: the parts of the day and midnight. */
        private val TURNS = listOf(0, 5, 11, 17, 23)

        fun at(t: LocalDateTime, sky: String) = FrontMoment(t.toLocalDate(), t.hour, sky)

        /** How long the page of [t] stays the right one. */
        fun lasts(t: LocalDateTime): Duration {
            val hour = TURNS.firstOrNull { it > t.hour }
            val next = if (hour == null) t.toLocalDate().plusDays(1).atStartOfDay() else t.toLocalDate().atTime(hour, 0)
            return Duration.between(t, next)
        }
    }
}

/**
 * The assistant's page (`GET /assistant/front`) and its past answers (`GET /assistant/history`). Neither asks
 * a model. The last page stays in Room for its moment only: a morning greeting never shows in the evening.
 *
 * The page is fetched ahead ([warm], from the shell: when the app comes to the front, when the sky or the part
 * of the day changes), so the tab opens on a finished page. Two askers of one page share one request.
 */
@Singleton
class AssistantFrontRepository @Inject constructor(private val api: MusixApi, private val db: MusixDatabase, private val sessions: SessionStore, @AppScope private val scope: CoroutineScope) {
    @Serializable
    private data class Kept(val stamp: String, val body: String, val at: Long = 0L)

    /** [owner]: the account it was made for; another one on this phone never sees it. */
    private class Held(val owner: String?, val stamp: String, val at: Long, val front: AssistantFront)
    private val owner: String? get() = sessions.current.accountId
    @Volatile private var held: Held? = null
    private val lock = Mutex()
    private var flight: Pair<String, Deferred<AssistantFront>>? = null

    /** The page of this moment when it is in memory: the tab's first frame is drawn with it. */
    fun ready(now: FrontMoment): AssistantFront? = held?.takeIf { it.stamp == now.stamp && it.owner == owner }?.front

    /** It was asked for so lately that asking again would bring the same. */
    fun fresh(now: FrontMoment): Boolean = held?.let { it.stamp == now.stamp && it.owner == owner && System.currentTimeMillis() - it.at in 0 until FRESH_MS } == true

    suspend fun kept(now: FrontMoment): AssistantFront? = ready(now) ?: runCatching {
        val k = ApiJson.decodeFromString(Kept.serializer(), db.mirror().kv(KEY) ?: return null)
        if (k.stamp != now.stamp) null
        else ApiJson.decodeFromString(AssistantFrontOut.serializer(), k.body).model().also { held = Held(owner, k.stamp, k.at, it) }
    }.getOrNull()

    /** Has the page of this moment at hand; asks the server only when the one kept is old. */
    suspend fun warm(now: FrontMoment): AssistantFront {
        val k = kept(now)
        return if (k != null && fresh(now)) k else load(now)
    }

    suspend fun load(now: FrontMoment): AssistantFront = lock.withLock {
        val key = "$owner ${now.stamp}"
        flight?.takeIf { it.first == key && it.second.isActive }?.second ?: scope.async { fetch(now) }.also { flight = key to it }
    }.await()

    private suspend fun fetch(now: FrontMoment): AssistantFront {
        val who = owner
        val tz = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        val e = api.getJson("/api/v2/assistant/front?lang=ru&day=${now.day}&hour=${now.hour}&tz=$tz&sky=${now.sky}")
        val out = ApiJson.decodeFromJsonElement(AssistantFrontOut.serializer(), e)
        val at = System.currentTimeMillis()
        val front = out.model()
        if (who == owner) {
            held = Held(who, now.stamp, at, front)
            db.mirror().putKv(KvEntity(KEY, ApiJson.encodeToString(Kept.serializer(), Kept(now.stamp, e.toString(), at))))
        }
        return front
    }

    suspend fun past(before: OffsetDateTime? = null, limit: Int = 30): PastAnswers {
        val from = before?.let { "&before=" + java.net.URLEncoder.encode(it.toString(), "UTF-8") }.orEmpty()
        val o = ApiJson.decodeFromJsonElement(PastTurnsOut.serializer(), api.getJson("/api/v2/assistant/history?limit=$limit$from"))
        val images = o.images.mapValues { it.value.model() }
        return PastAnswers(
            o.items.map { PastAnswer(it.turnId.toString(), it.q, it.intent, it.key, it.at, it.songs, it.covers.mapNotNull(images::get), it.said) },
            o.more,
        )
    }

    private companion object {
        const val KEY = "assistant.front"
        const val FRESH_MS = 30 * 60_000L
    }
}

internal fun AssistantFrontOut.model(): AssistantFront {
    val pics = images.mapValues { it.value.model() }
    val songs = tracks.mapValues { it.value.model() }
    fun ReadyRequest.model() = FrontRequest(
        key, name, line,
        when (icon) { ReadyRequest.Icon.covers -> FrontIcon.Covers; ReadyRequest.Icon.artist -> FrontIcon.Artist; else -> FrontIcon.Orb },
        orb, images.mapNotNull(pics::get),
    )
    return AssistantFront(
        FrontHello(greeting.title, greeting.text, greeting.link, greeting.tail, greeting.request?.model()),
        part.value, sky, deals.map { d -> d.map { it.model() } },
        cards.map { c ->
            val song = c.trackId?.let { songs[it.toString()] }
            // a line of lyrics has no picture of its own: its song's cover stands on the other side
            val shown = c.images.orEmpty().ifEmpty { listOfNotNull(song?.coverImageId) }
            FrontFact(c.kind.value, c.title.orEmpty(), c.text.orEmpty(), c.line, song, c.artistSlug, shown.mapNotNull(pics::get), c.years.orEmpty().map { it.name to it.year })
        },
        placeholder, examples,
    )
}
