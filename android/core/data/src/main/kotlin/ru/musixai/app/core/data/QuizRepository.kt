package ru.musixai.app.core.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import app.musix.api.models.DailyAnswerOut
import app.musix.api.models.DailyOut
import app.musix.api.models.DailyQuestion
import app.musix.api.models.DailyReveal
import app.musix.api.models.DailyStatus
import app.musix.api.models.ImageData
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.SessionStore
import ru.musixai.app.core.network.getJson
import ru.musixai.app.core.network.postJson
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class QuizMode(val key: String, val available: Boolean, val inputKind: String)
data class QuizOption(val id: String, val title: String, val artist: String, val year: String?, val audioUrl: String?, val cover: Image?)
/** «Этот трек» — the subject a mode asks about (lineage). */
data class QuizPrompt(val title: String, val artist: String, val cover: Image?)
data class QuizRound(val id: String, val mode: String, val audioUrl: String?, val lengthSec: Double, val inputKind: String, val options: List<QuizOption>,
    val prompt: QuizPrompt? = null, val yearMin: Int? = null, val yearMax: Int? = null)
/** What the round could only say once answered (`reveal`) and the track it was about (`truth`). */
data class QuizAnswer(val correct: Boolean, val correctOptionId: String?, val score: Double, val truth: JsonObject,
    val reveal: JsonObject = JsonObject(emptyMap()), val truthCover: Image? = null) {
    val truthTitle get() = truth.str("title")
    val truthYear get() = truth.str("year")
    val truthTrackId get() = truth.str("track_id")
}

/** «Игра дня» as it stands: [week] ends with [day]; [streak] counts today only once it is finished. */
data class DayStatus(
    val day: LocalDate, val available: Boolean, val total: Int, val answered: Int, val finished: Boolean, val score: Int,
    val streak: Int, val best: Int, val week: List<Pair<LocalDate, Int?>>,
)
data class DayOption(val title: String, val subtitle: String?, val image: Image?)
/** Kinds: `sound` (a clip, songs), `choice` (words), `pair` (which of two), `years` (a number), `inside` (what is inside a song). */
data class DayQuestion(val n: Int, val kind: String, val ask: String, val sub: String?, val options: List<DayOption>, val cover: Image?,
    val lo: Int, val hi: Int, val clipUrl: String?)
/** What an answer turned out to be. [option]/[value] is what was said, [right]/[rightValue] what was true. */
data class DayReveal(val n: Int, val correct: Boolean, val option: Int?, val value: Int?, val right: Int?, val rightValue: Int?, val note: String?,
    val title: String?, val subtitle: String?, val image: Image?, val trackId: String?,
    /** `pair`: when each of the two came out. */
    val years: List<Int> = emptyList())
data class DayGame(val status: DayStatus, val questions: List<DayQuestion>, val answers: List<DayReveal>)

private fun DailyStatus.model() = DayStatus(day, available, total, answered, finished, score, streak, best, week.map { it.day to it.score })
private fun DailyQuestion.model(images: Map<String, Image>) = DayQuestion(n, kind.value, ask, sub,
    options.orEmpty().map { DayOption(it.title, it.subtitle, it.image?.let(images::get)) }, cover?.let(images::get), lo ?: 0, hi ?: 0, clipUrl)
private fun DailyReveal.model(images: Map<String, Image>) = DayReveal(n, correct, option, value, right, rightValue, note, title, subtitle,
    image?.let(images::get), trackId?.toString(), years.orEmpty())

private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content?.takeIf { it != "null" }

/** The quiz («Игра»): rounds are server state; the snippet is a signed URL of a cut, so the
 *  question never carries the track's identity (quiz invariant I-2 keeps it off the listens). */
@Singleton
class QuizRepository @Inject constructor(private val api: MusixApi, private val sessions: SessionStore) {
    @Volatile private var day: Pair<String?, DayStatus>? = null

    /** The last status read of [day] for this account: a card can stand from the first frame. */
    fun known(day: LocalDate): DayStatus? = this.day?.takeIf { it.first == sessions.current.accountId }?.second?.takeIf { it.day == day }

    suspend fun modes(): List<QuizMode> = api.getJson("/api/v2/quiz/modes").jsonArray.map {
        val o = it.jsonObject
        QuizMode(o.s("key"), o["available"]?.jsonPrimitive?.content == "true", o.s("inputKind"))
    }

    suspend fun round(mode: String): QuizRound {
        val o = ApiJson.parseToJsonElement(api.postJson("/api/v2/quiz/rounds", buildJsonObject { put("mode", mode) }.toString())).jsonObject
        val images = o.images()
        val meta = o["meta"] as? JsonObject
        val prompt = (meta?.get("prompt") as? JsonObject)?.let { p -> QuizPrompt(p.s("title"), p.s("artist"), p.str("cover_art_path")?.let { images[it] }) }
        return QuizRound(o.s("roundId"), o.s("mode"), o["audioUrl"]?.jsonPrimitive?.content?.takeIf { it != "null" },
            o["lengthSec"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 3.0, o.s("inputKind"),
            o["options"]?.jsonArray.orEmpty().map { e ->
                val p = e.jsonObject
                QuizOption(p.s("option_id").ifEmpty { p.s("optionId") }, p.s("title"), p.s("artist"), p["year"]?.jsonPrimitive?.content?.takeIf { it != "null" },
                    (p["audio_url"] ?: p["audioUrl"])?.jsonPrimitive?.content?.takeIf { it != "null" }, p.str("cover_art_path")?.let { images[it] })
            },
            prompt, meta?.str("year_min")?.toIntOrNull(), meta?.str("year_max")?.toIntOrNull())
    }

    suspend fun answer(roundId: String, optionId: String?, year: Int? = null): QuizAnswer {
        val o = ApiJson.parseToJsonElement(api.postJson("/api/v2/quiz/rounds/$roundId/answer",
            buildJsonObject { optionId?.let { put("optionId", it) }; year?.let { put("year", it) } }.toString())).jsonObject
        val truth = o["truth"] as? JsonObject ?: JsonObject(emptyMap())
        return QuizAnswer(o["correct"]?.jsonPrimitive?.content == "true", o["correctOptionId"]?.jsonPrimitive?.content?.takeIf { it != "null" },
            o["score"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0, truth, o["reveal"] as? JsonObject ?: JsonObject(emptyMap()),
            truth.str("cover_art_path")?.let { o.images()[it] })
    }

    /** The streak and today's place in it: cheap, for the card on the assistant's page. */
    suspend fun dayStatus(day: LocalDate): DayStatus {
        val who = sessions.current.accountId
        return ApiJson.decodeFromJsonElement(DailyStatus.serializer(), api.getJson("/api/v2/quiz/daily/status?day=$day")).model().also { this.day = who to it }
    }

    /** Ten questions of [day], the same on every device; the ones already answered come back revealed. */
    suspend fun dayGame(day: LocalDate): DayGame {
        val o = ApiJson.decodeFromJsonElement(DailyOut.serializer(), api.getJson("/api/v2/quiz/daily?day=$day&lang=ru"))
        val images = o.images.orEmpty().mapValues { it.value.model() }
        return DayGame(o.status.model(), o.questions.map { it.model(images) }, o.answers.map { it.model(images) })
    }

    /** Answers question [n]; said twice it changes nothing. */
    suspend fun dayAnswer(day: LocalDate, n: Int, option: Int?, value: Int?): Pair<DayReveal, DayStatus> {
        val body = buildJsonObject { put("n", n); option?.let { put("option", it) }; value?.let { put("value", it) } }
        val o = ApiJson.decodeFromString(DailyAnswerOut.serializer(), api.postJson("/api/v2/quiz/daily/$day/answers", body.toString()))
        return o.reveal.model(o.images.orEmpty().mapValues { it.value.model() }) to o.status.model()
    }

    private fun JsonObject.images(): Map<String, Image> = (this["images"] as? JsonObject).orEmpty()
        .mapNotNull { (k, v) -> runCatching { k to ApiJson.decodeFromJsonElement(ImageData.serializer(), v).model() }.getOrNull() }.toMap()

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content.orEmpty()
}
