package ru.musixai.app.core.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import app.musix.api.models.ImageData
import app.musix.api.models.TrackOut
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.getJson
import ru.musixai.app.core.network.postJson
import javax.inject.Inject
import javax.inject.Singleton

data class AssistantAnswer(val text: String?, val tracks: List<Track>, val images: Map<String, Image>, val contextId: String?, val error: String?)

/** Assistant turns (phase 2): `POST /assistant/turns` → 202, stages and `assistant.done` over
 *  the WebSocket, the result from `GET /assistant/turns/{id}`; polled if the socket is down. */
@Singleton
class AssistantRepository @Inject constructor(private val api: MusixApi, private val realtime: Realtime) {
    suspend fun ask(message: String, history: List<Pair<String, String>>, contextId: String?, nowPlaying: String?, onStage: (String) -> Unit,
                    onText: (String) -> Unit = {}): AssistantAnswer {
        val body = buildJsonObject {
            put("message", message); put("lang", "ru"); put("limit", 20)
            put("history", JsonArray(history.map { (r, c) -> buildJsonObject { put("role", r); put("content", c) } }))
            contextId?.let { put("contextId", it) }
            nowPlaying?.let { put("nowPlayingTrackId", it) }
        }
        val turn = ApiJson.parseToJsonElement(api.postJson("/api/v2/assistant/turns", body.toString())).jsonObject["turnId"]!!.jsonPrimitive.content
        return await(turn, onStage, onText)
    }

    /** `track-chat`: questions about the playing track; `lyric_explain` explains a line.
     *  [onPicks]: «Что послушать после?» names its tracks (ids, in order) before the words, so
     *  their cards can stand in the text while it is still written. */
    suspend fun trackChat(trackId: String, message: String, line: String?, history: List<Pair<String, String>>, onStage: (String) -> Unit,
                          onText: (String) -> Unit = {}, onPicks: (List<Pick>) -> Unit = {}): AssistantAnswer {
        val body = buildJsonObject {
            put("trackId", trackId); put("message", message); put("lang", "ru"); put("mode", if (line != null) "lyric_explain" else "song")
            line?.let { put("selectedLine", it) }
            put("history", JsonArray(history.map { (r, c) -> buildJsonObject { put("role", r); put("content", c) } }))
        }
        val turn = ApiJson.parseToJsonElement(api.postJson("/api/v2/track-chat/turns", body.toString())).jsonObject["turnId"]!!.jsonPrimitive.content
        return await(turn, onStage, onText, onPicks)
    }

    data class Pick(val trackId: String, val title: String, val artist: String)

    /** Progress frames: `answer_delta` carries the answer so far (streamed while the model
     *  writes; "" withdraws a draft; past 2800 characters only its tail — [StreamTail] joins it),
     *  `picks` the tracks of a «what next» answer, any other stage is a caption. */
    private suspend fun await(turn: String, onStage: (String) -> Unit, onText: (String) -> Unit, onPicks: (List<Pick>) -> Unit = {}): AssistantAnswer {
        val tail = StreamTail()
        return parse(awaitTurn(turn) { f ->
            when ((f["stage"] as? JsonPrimitive)?.content) {
                "answer_delta" -> onText(tail.join((f["text"] as? JsonPrimitive)?.content.orEmpty()))
                "picks" -> onPicks((f["tracks"] as? JsonArray).orEmpty().mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    fun s(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
                    s("track_id").takeIf { it.isNotEmpty() }?.let { Pick(it, s("title"), s("artist")) }
                })
                else -> (f["human"] as? JsonPrimitive)?.content?.let(onStage)
            }
        })
    }

    /** The turn's JSON once it is done (or failed), each progress frame passed on as it lands. */
    suspend fun awaitTurn(turn: String, onFrame: (JsonObject) -> Unit): JsonObject = awaitTurn({ turn }, onFrame)

    /** [ask] starts the turn. The socket is listened to before that: a quick turn says all it has to say
     *  while the answer with its id is still on the way. */
    suspend fun awaitTurn(ask: suspend () -> String, onFrame: (JsonObject) -> Unit): JsonObject {
        val done = CompletableDeferred<Unit>()
        val watcher = kotlinx.coroutines.coroutineScope {
            val known = CompletableDeferred<String>()
            val heard = kotlinx.coroutines.channels.Channel<JsonObject>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val ear = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                realtime.events.collect { e -> if (e["type"]?.jsonPrimitive?.content?.startsWith("assistant.") == true) heard.trySend(e) }
            }
            val job = launch {
                val turn = known.await()
                for (e in heard) {
                    // the socket names it `turnId` (api/realtime.py route()); reading `turn` dropped
                    // every frame, so stages and streamed text never showed and each answer
                    // waited for the 3 s poll (2026-10-02)
                    if ((e["turnId"] ?: e["turn"])?.jsonPrimitive?.content != turn) continue
                    when (e["type"]?.jsonPrimitive?.content) {
                        "assistant.stage" -> (e["frame"] as? JsonObject)?.let(onFrame)
                        "assistant.done" -> done.complete(Unit)
                    }
                }
            }
            val turn = ask()
            known.complete(turn)
            // the socket is the fast path; a poll every 3 s covers a dropped socket
            withTimeoutOrNull(180_000) {
                while (!done.isCompleted) {
                    val t = api.getJson("/api/v2/assistant/turns/$turn").jsonObject
                    val st = t["status"]?.jsonPrimitive?.content
                    if (st == "done" || st == "error") break
                    withTimeoutOrNull(3_000) { done.await() }
                }
            }
            ear.cancel(); job.cancel()
            api.getJson("/api/v2/assistant/turns/$turn").jsonObject
        }
        return watcher
    }

    private fun parse(t: JsonObject): AssistantAnswer {
        val r = t["result"] as? JsonObject
        val trackMap = (t["tracks"] as? JsonObject).orEmpty().mapNotNull { (k, v) -> runCatching { k to ApiJson.decodeFromJsonElement(TrackOut.serializer(), v).model() }.getOrNull() }.toMap()
        val orderedIds = (r?.get("tracks") as? JsonArray).orEmpty().mapNotNull { ((it as? JsonObject)?.get("track_id") as? JsonPrimitive)?.content }
        val tracks = if (orderedIds.isNotEmpty()) orderedIds.mapNotNull { trackMap[it] } else trackMap.values.toList()
        val images = (t["images"] as? JsonObject).orEmpty().mapNotNull { (k, v) -> runCatching { k to ApiJson.decodeFromJsonElement(ImageData.serializer(), v).model() }.getOrNull() }.toMap()
        fun str(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.content?.takeIf { it != "null" && it.isNotBlank() }
        // a track-chat turn answers `{message, web_search_used}`; the bubbles render markdown
        val text = (str(r, "answer") ?: str(r, "message")) ?: str(r?.get("search") as? JsonObject, "message") ?: str(r?.get("clarify") as? JsonObject, "question")
            ?: str(r?.get("playlist") as? JsonObject, "title") ?: str(r?.get("facts") as? JsonObject, "answer")
        return AssistantAnswer(text, tracks, images, str(r, "context_id"), str(t, "error"))
    }
}
