package ru.musixai.app.core.data

import android.util.LruCache
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.musixai.app.core.model.FieldPart
import ru.musixai.app.core.model.SoundField
import ru.musixai.app.core.model.SoundMoment
import ru.musixai.app.core.model.SoundRatings
import ru.musixai.app.core.model.SoundSection
import ru.musixai.app.core.model.SoundTag
import ru.musixai.app.core.model.StageFrames
import ru.musixai.app.core.model.StagePart
import ru.musixai.app.core.model.StemPlace
import ru.musixai.app.core.model.TrackSound
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.getBlob
import ru.musixai.app.core.network.getJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** The sound of a track: the form and moments of the seek line, the parts of the «Звук» side.
 *  A 404 means the server has not measured the track yet: null, and the player goes without. */
@Singleton
class SoundRepository @Inject constructor(private val api: MusixApi) {
    private val cache = LruCache<String, TrackSound>(40)

    fun cached(trackId: String): TrackSound? = cache.get(trackId)

    suspend fun sound(trackId: String): TrackSound? {
        cache.get(trackId)?.let { return it }
        val json = runCatching { api.getJson("/api/v2/tracks/$trackId/sound") }.getOrNull() ?: return null
        val s = runCatching { parse(json.jsonObject) }.getOrNull() ?: return null
        cache.put(trackId, s)
        return s
    }

    private val stages = LruCache<String, StageFrames>(16)

    fun cachedStage(trackId: String): StageFrames? = stages.get(trackId)

    /** The live stage frames (gzip on the wire, not as a transfer encoding); null when there are none. */
    suspend fun stage(trackId: String): StageFrames? {
        stages.get(trackId)?.let { return it }
        val blob = runCatching { api.getBlob("/api/v2/tracks/$trackId/sound/stage") }.getOrNull() ?: return null
        val st = runCatching {
            withContext(Dispatchers.Default) {
                val raw = GZIPInputStream(blob.bytes.inputStream()).use { it.readBytes() }
                val stems = (blob.headers["X-Stage-Stems"] ?: "vocals,drums,bass,guitar,piano,other").split(',')
                val fps = blob.headers["X-Stage-Fps"]?.toIntOrNull() ?: 10
                StageFrames(fps, stems, raw.size / (stems.size * 2), raw)
            }
        }.getOrNull() ?: return null
        stages.put(trackId, st)
        return st
    }

    private val fields = LruCache<String, SoundField>(16)

    fun cachedField(trackId: String): SoundField? = fields.get(trackId)

    /** The sound field, folded to a phone's rows; null when there is none or it did not come. */
    suspend fun field(trackId: String): SoundField? {
        fields.get(trackId)?.let { return it }
        val blob = runCatching { api.getBlob("/api/v2/tracks/$trackId/sound/field?cast=compact") }.getOrNull() ?: return null
        val f = runCatching {
            withContext(Dispatchers.Default) { parseField(GZIPInputStream(blob.bytes.inputStream()).use { it.readBytes() }) }
        }.getOrNull() ?: return null
        fields.put(trackId, f)
        return f
    }

    companion object {
        /** One line of JSON, a line feed, then the light (`uint8[parts][6][n]`). */
        fun parseField(raw: ByteArray): SoundField {
            val cut = raw.indexOf(10)
            val head = Json.parseToJsonElement(raw.decodeToString(0, cut)).jsonObject
            fun pairs(a: JsonArray): FloatArray {
                val out = FloatArray(a.size * 2)
                a.forEachIndexed { i, x -> for (j in 0..1) out[i * 2 + j] = x.jsonArray[j].jsonPrimitive.float }
                return out
            }
            val n = head.getValue("n").jsonPrimitive.int
            val parts = head.list("parts").map {
                val x = it.jsonObject
                FieldPart(x.str("k"), x.str("key"), x.str("label"), x["sure"]?.jsonPrimitive?.booleanOrNull ?: true,
                    x.num("y").toFloat(), pairs(x.list("lanes")), pairs(x.list("hits")))
            }
            require(raw.size - cut - 1 == parts.size * SoundField.CHANNELS * n) { "a torn field" }
            return SoundField(head.getValue("fps").jsonPrimitive.int, n, parts, raw, cut + 1)
        }

        private fun JsonObject.str(k: String) = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
        private fun JsonObject.num(k: String) = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.doubleOrNull ?: 0.0
        private fun JsonElement?.tag(): SoundTag? = (this as? JsonObject)?.let { SoundTag(it.str("key"), it.str("label")) }
        private fun JsonObject.list(k: String): JsonArray = (this[k] as? JsonArray) ?: JsonArray(emptyList())

        fun parse(o: JsonObject): TrackSound {
            val r = o["ratings"]?.jsonObject
            return TrackSound(
                sections = o.list("sections").map { val x = it.jsonObject; SoundSection(x.num("start"), x.num("end"), x.str("kind"), x.str("label")) },
                moments = o.list("moments").map { val x = it.jsonObject; SoundMoment(x.num("t"), x.str("kind"), x.str("label"), x.str("section")) },
                stems = o.list("stems").map { val x = it.jsonObject
                    StemPlace(x.str("stem"), x["name"].tag() ?: SoundTag(x.str("stem"), x.str("stem")), x["side"].tag() ?: SoundTag("", ""), x.num("pan").toFloat(), x.num("width").toFloat()) },
                instruments = o.list("instruments").mapNotNull { it.tag() },
                drums = o["drums"].tag(), vocals = o["vocals"].tag(),
                echo = o["echo"].tag() ?: SoundTag("", ""), width = o["width"].tag(),
                feel = o["feel"].tag(), pace = o["pace"].tag(),
                ratings = SoundRatings(
                    tech = r?.get("tech")?.jsonPrimitive?.intOrNull ?: 0,
                    space = r?.get("space")?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull,
                    odd = r?.get("odd")?.jsonPrimitive?.intOrNull ?: 0,
                    facets = (r?.get("facets") as? JsonObject).orEmpty().mapValues { (_, v) ->
                        (v as? JsonObject).orEmpty().mapValues { (_, n) -> n.jsonPrimitive.intOrNull ?: 0 } },
                ),
                hasStage = o["hasStage"]?.jsonPrimitive?.booleanOrNull ?: false,
                hasField = o["hasField"]?.jsonPrimitive?.booleanOrNull ?: false,
                stage = o.list("stage").map {
                    val x = it.jsonObject
                    val stem = x.str("stem")
                    StagePart(
                        stem = stem,
                        name = x["name"].tag() ?: SoundTag(stem, stem),
                        entries = x.list("entries").mapNotNull { e -> e.jsonPrimitive.doubleOrNull },
                    )
                },
            )
        }
    }
}
