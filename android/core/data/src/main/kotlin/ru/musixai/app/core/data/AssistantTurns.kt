package ru.musixai.app.core.data

import app.musix.api.models.ImageData
import app.musix.api.models.TrackOut
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.delete
import ru.musixai.app.core.network.getJson
import ru.musixai.app.core.network.postJson
import javax.inject.Inject
import javax.inject.Singleton

/*
 * The assistant page's turns in v1's payload shape (`result` of GET /assistant/turns/{id}):
 * three result kinds that read as three things (playlist, search, answer), plus the two
 * questions back (clarify, disambiguate). Track rows resolve through the turn's `tracks`
 * side-table, so a row always has v2's cover and ids.
 */

/** One row of a result: v1's track dict, resolved to the library's track when it names one. */
data class AsxTrack(val id: String?, val title: String, val artist: String, val reason: String?, val track: Track?, val cover: Image?)
/** [blurb]: one line under the title, written by the server for a ready request. */
data class AsxPlaylist(val title: String?, val tracks: List<AsxTrack>, val blurb: String? = null)
data class AsxHit(val track: AsxTrack, val matchedOn: String?, val matchedLine: String?, val lyrics: String?)
data class AsxSearch(val message: String?, val best: AsxHit?, val hits: List<AsxHit>)
data class AsxEvidence(val n: Int, val kind: String?, val source: String?, val url: String?, val text: String, val used: Boolean)
data class AsxSubject(val kind: String, val title: String?, val subtitle: String?, val trackId: String?, val artistSlug: String?, val image: Image?)
data class AsxEntity(
    val kind: String,
    val id: String,
    val name: String,
    val mention: String,
    val subtitle: String? = null,
    val slug: String? = null,
    val image: Image? = null,
    val track: Track? = null,
)
data class AsxAnswer(
    val text: String, val evidence: List<AsxEvidence>, val subject: AsxSubject?, val focusFact: String?, val focusKind: String?,
    val explained: Boolean?, val grounded: Boolean?, val followUps: List<String>, val related: List<AsxTrack>,
    val entities: List<AsxEntity> = emptyList(),
)
data class AsxChoice(val intent: String, val label: String)
data class AsxWho(val title: String, val subtitle: String?, val trackId: String?, val artistSlug: String?, val cover: Image?)

data class AsxTurn(
    val intent: String?, val playlist: AsxPlaylist?, val search: AsxSearch?, val answer: AsxAnswer?,
    val clarify: List<AsxChoice>, val disambiguate: List<AsxWho>, val slots: JsonObject?, val contextId: String?, val error: String?,
) {
    /** v1 `asxTurnEmpty`: the branch ran but has nothing to show — the orb goes red for that. */
    val empty: Boolean get() = when {
        clarify.isNotEmpty() || disambiguate.isNotEmpty() -> false
        playlist != null -> playlist.tracks.isEmpty()
        search != null -> search.best == null && search.hits.isEmpty()
        answer != null -> answer.text.isBlank()
        else -> true
    }
}

/** One progress frame. On `answer_delta` [text] is the answer so far ("" withdraws a draft). */
data class AsxFrame(val stage: String?, val human: String?, val intent: String?, val text: String? = null)

/** What is known about a question before it is asked. `ready`: one of the page's requests, [name] is its key. */
data class AsxHint(
    val kind: String,
    val artistSlug: String? = null,
    val trackId: String? = null,
    val name: String? = null,
)

/** What a pre-written turn pins (v1 `send(text, opts)` + v2 `hint`). */
data class AsxOptions(
    val intent: String? = null, val subjectTrackId: String? = null, val subjectArtistSlug: String? = null,
    val focusFact: String? = null, val focusKind: String? = null, val contextId: String? = null, val allowWeb: Boolean? = null,
    val hint: AsxHint? = null,
)

@Singleton
class AssistantTurns @Inject constructor(private val api: MusixApi, private val realtime: Realtime, private val assistant: AssistantRepository) {
    private val activeCount = MutableStateFlow(0)
    private val _busy = MutableStateFlow(false)
    /** True while an assistant turn is actively executing (used by the shell's bottom DotOrb). */
    val busy: StateFlow<Boolean> = _busy
    private val _completedSeq = MutableStateFlow(0)
    /** Increments whenever an assistant turn finishes without cancellation. */
    val completedSeq: StateFlow<Int> = _completedSeq

    suspend fun send(message: String, opts: AsxOptions, history: List<Pair<String, String>>, slots: JsonObject?, nowPlaying: String?, onFrame: (AsxFrame) -> Unit): AsxTurn {
        activeCount.update { it + 1 }
        _busy.value = true
        try {
            val body = buildJsonObject {
                put("message", message); put("lang", "ru"); put("limit", 20)
                put("tz", java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000)
                put("history", JsonArray(history.map { (r, c) -> buildJsonObject { put("role", r); put("content", c) } }))
                slots?.let { put("slots", it) }
                opts.intent?.let { put("intent", it) }
                opts.subjectTrackId?.let { put("subjectTrackId", it) }
                opts.subjectArtistSlug?.let { put("subjectArtistSlug", it) }
                opts.focusFact?.let { put("focusFact", it.take(600)) }
                opts.focusKind?.let { put("focusKind", it) }
                opts.contextId?.let { put("contextId", it) }
                opts.allowWeb?.let { put("allowWeb", it) }
                opts.hint?.let { h ->
                    put("hint", buildJsonObject {
                        put("kind", h.kind)
                        h.artistSlug?.let { put("artistSlug", it) }
                        h.trackId?.let { put("trackId", it) }
                        h.name?.let { put("name", it) }
                    })
                }
                nowPlaying?.let { put("nowPlayingTrackId", it) }
            }
            val tail = StreamTail()
            val parsed = parse(assistant.awaitTurn({
                ApiJson.parseToJsonElement(api.postJson("/api/v2/assistant/turns", body.toString())).jsonObject["turnId"]!!.jsonPrimitive.content
            }) { f ->
                val stage = f.str("stage")
                val text = if (stage == "answer_delta") tail.join((f["text"] as? JsonPrimitive)?.content.orEmpty()) else null
                onFrame(AsxFrame(stage, f.str("human"), f.str("intent"), text))
            })
            _completedSeq.update { it + 1 }
            return parsed
        } finally {
            activeCount.update { (it - 1).coerceAtLeast(0) }
            _busy.value = activeCount.value > 0
        }
    }

    /** An answer already given (`GET /assistant/turns/{id}`): the stored result, nothing is asked again. */
    suspend fun open(turnId: String): AsxTurn = parse(api.getJson("/api/v2/assistant/turns/$turnId").jsonObject)

    /** Frees the pages a turn read (v1 resetTurn): a no-op server-side, fire and forget. */
    suspend fun release(contextId: String) { runCatching { api.delete("/api/v2/assistant/contexts/$contextId") } }

    /** The assistant names artists by slug; pages open by id. */
    suspend fun artistId(slug: String): String? = runCatching {
        (api.getJson("/api/v2/artists/by-slug/${java.net.URLEncoder.encode(slug, "UTF-8")}").jsonObject["id"] as? JsonPrimitive)?.content
    }.getOrNull()

    private fun parse(t: JsonObject): AsxTurn {
        val r = t["result"] as? JsonObject
        val images = t.images()
        val tracks = t.tracks(images)
        fun row(e: JsonElement?): AsxTrack? {
            val o = e as? JsonObject ?: return null
            val id = o.str("track_id")
            val lib = id?.let { tracks[it] }
            return AsxTrack(id, o.str("title_display") ?: lib?.title ?: o.str("title") ?: "—", lib?.artist ?: o.str("artist") ?: "—",
                o.str("reason"), lib, lib?.coverImageId?.let { images[it] })
        }
        fun hit(e: JsonElement?): AsxHit? {
            val o = e as? JsonObject ?: return null
            val tr = row(o["track"]) ?: return null
            return AsxHit(tr, o.str("matched_on"), o.str("matched_line"), (o["track"] as? JsonObject)?.str("lyrics") ?: o.str("lyrics"))
        }
        val playlist = (r?.get("playlist") as? JsonObject)?.let { p -> AsxPlaylist(p.str("title"), (p["tracks"] as? JsonArray).orEmpty().mapNotNull(::row), p.str("blurb")) }
        val search = (r?.get("search") as? JsonObject)?.let { s ->
            AsxSearch(s.str("message"), hit(s["best_hit"]), (s["hits"] as? JsonArray).orEmpty().mapNotNull(::hit))
        }
        val answer = (r?.get("answer") as? JsonObject)?.let { a ->
            val sub = (a["subject"] as? JsonObject)?.let { s ->
                val tid = s.str("track_id")
                AsxSubject(s.str("kind") ?: "track", s.str("title"), s.str("subtitle"), tid, s.str("artist_slug"),
                    s.str("image_id")?.let { images[it] } ?: tid?.let { tracks[it] }?.coverImageId?.let { images[it] })
            }
            val parsedEntities = (r["entities"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { e ->
                val kind = e.str("kind") ?: return@mapNotNull null
                val id = e.str("id") ?: e.str("artist_id") ?: e.str("album_id") ?: e.str("track_id") ?: return@mapNotNull null
                val name = e.str("name") ?: return@mapNotNull null
                val trackObj = if (kind == "song") tracks[id] else null
                val img = e.str("image_id")?.let { images[it] } ?: trackObj?.coverImageId?.let { images[it] }
                AsxEntity(
                    kind = kind,
                    id = id,
                    name = name,
                    mention = e.str("mention") ?: name,
                    subtitle = e.str("subtitle"),
                    slug = e.str("slug"),
                    image = img,
                    track = trackObj,
                )
            }.ifEmpty {
                (r["links"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { l ->
                    val name = l.str("name") ?: return@mapNotNull null
                    val slug = l.str("slug")
                    val id = l.str("artist_id") ?: slug ?: return@mapNotNull null
                    AsxEntity(kind = "artist", id = id, name = name, mention = name, slug = slug)
                }
            }
            AsxAnswer(
                a.str("answer").orEmpty(),
                (a["evidence"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { e ->
                    AsxEvidence(e.str("n")?.toIntOrNull() ?: return@mapNotNull null, e.str("kind"), e.str("source"), e.str("url"), e.str("text").orEmpty(), e.str("used") == "true")
                },
                sub, a.str("focus_fact"), a.str("focus_kind"), a.str("explained")?.toBooleanStrictOrNull(), a.str("grounded")?.toBooleanStrictOrNull(),
                (a["follow_ups"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content },
                (a["related_tracks"] as? JsonArray).orEmpty().mapNotNull(::row),
                parsedEntities,
            )
        }
        val clarify = (r?.get("clarify") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { c ->
            AsxChoice(c.str("intent") ?: return@mapNotNull null, c.str("label") ?: return@mapNotNull null)
        }
        val who = (r?.get("disambiguate") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { d ->
            val tid = d.str("track_id")
            AsxWho(d.str("title") ?: return@mapNotNull null, d.str("subtitle"), tid, d.str("artist_slug"), tid?.let { tracks[it] }?.coverImageId?.let { images[it] })
        }
        return AsxTurn(r?.str("intent"), playlist, search, answer, clarify, who, r?.get("slots") as? JsonObject, r?.str("context_id"), t.str("error"))
    }
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" && it.isNotBlank() }

private fun JsonObject.images(): Map<String, Image> = (this["images"] as? JsonObject).orEmpty()
    .mapNotNull { (k, v) -> runCatching { k to ApiJson.decodeFromJsonElement(ImageData.serializer(), v).model() }.getOrNull() }.toMap()

private fun JsonObject.tracks(images: Map<String, Image>): Map<String, Track> = (this["tracks"] as? JsonObject).orEmpty()
    .mapNotNull { (k, v) -> runCatching { k to ApiJson.decodeFromJsonElement(TrackOut.serializer(), v).model() }.getOrNull() }.toMap()
