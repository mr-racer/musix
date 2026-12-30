package ru.musixai.app.core.data

import app.musix.api.models.AssistantFrontOut
import app.musix.api.models.PastTurnsOut
import app.musix.api.models.ReadyRequest
import kotlinx.serialization.Serializable
import ru.musixai.app.core.database.KvEntity
import ru.musixai.app.core.database.MusixDatabase
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.getJson
import java.time.LocalDate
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
}

/**
 * The assistant's page (`GET /assistant/front`) and its past answers (`GET /assistant/history`). Neither asks
 * a model. The last page stays in Room for its moment only: a morning greeting never shows in the evening.
 */
@Singleton
class AssistantFrontRepository @Inject constructor(private val api: MusixApi, private val db: MusixDatabase) {
    @Serializable
    private data class Kept(val stamp: String, val body: String)

    suspend fun kept(now: FrontMoment): AssistantFront? = runCatching {
        val k = ApiJson.decodeFromString(Kept.serializer(), db.mirror().kv(KEY) ?: return null)
        if (k.stamp != now.stamp) null else ApiJson.decodeFromString(AssistantFrontOut.serializer(), k.body).model()
    }.getOrNull()

    suspend fun load(now: FrontMoment): AssistantFront {
        val tz = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        val e = api.getJson("/api/v2/assistant/front?lang=ru&day=${now.day}&hour=${now.hour}&tz=$tz&sky=${now.sky}")
        val out = ApiJson.decodeFromJsonElement(AssistantFrontOut.serializer(), e)
        db.mirror().putKv(KvEntity(KEY, ApiJson.encodeToString(Kept.serializer(), Kept(now.stamp, e.toString()))))
        return out.model()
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

    private companion object { const val KEY = "assistant.front" }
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
