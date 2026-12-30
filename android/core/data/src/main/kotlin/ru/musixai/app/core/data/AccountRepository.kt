package ru.musixai.app.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ru.musixai.app.core.network.MusixApi
import ru.musixai.app.core.network.delete
import ru.musixai.app.core.network.getJson
import ru.musixai.app.core.network.patchBytes
import ru.musixai.app.core.network.postJson
import ru.musixai.app.core.network.ApiJson
import java.io.InputStream
import java.time.OffsetDateTime
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class Device(val id: String, val name: String, val platform: String, val current: Boolean, val lastSeenAt: String)
data class YandexLink(val linked: Boolean, val login: String?)
data class YandexAuth(val sessionId: String, val userCode: String, val verificationUrl: String, val status: String, val reason: String?, val expiresAt: Long)
data class YandexSource(val title: String, val trackCount: Int, val raw: JsonElement)
data class UploadStatus(val id: String, val stage: String, val error: String?)
data class Release(val versionCode: Int, val versionName: String, val url: String, val sha256: String, val notes: String)

/** Devices, the Yandex import, uploads and the app update — the account's side screens. */
@Singleton
class AccountRepository @Inject constructor(private val api: MusixApi) {
    suspend fun librarySize(): Int = api.getJson("/api/v2/library/summary").jsonObject
        .getValue("counts").jsonObject.getValue("tracks").jsonPrimitive.content.toInt()

    suspend fun availableTracks(): Int? {
        val quota = api.getJson("/api/v2/me").jsonObject["trackQuota"] as? JsonObject ?: return null
        val limit = quota.s("limit").toIntOrNull() ?: return null
        if (quota.s("exempt") == "true" || limit <= 0) return null
        return (limit - (quota.s("used").toIntOrNull() ?: 0)).coerceAtLeast(0)
    }

    suspend fun enableDemo(): Int = ApiJson.parseToJsonElement(api.postJson("/api/v2/library/demo", "{}"))
        .jsonObject.getValue("total").jsonPrimitive.content.toInt()

    suspend fun uploadStatuses(ids: List<String>): List<UploadStatus> = ids.distinct().chunked(150).flatMap { batch ->
        api.getJson("/api/v2/uploads?ids=" + batch.joinToString(",")).jsonArray.map {
            val row = it.jsonObject
            UploadStatus(row.s("id"), row.s("stage"), row["error"]?.jsonPrimitive?.contentOrNullSafe())
        }
    }

    suspend fun devices(): List<Device> = api.getJson("/api/v2/devices").jsonArray.map {
        val o = it.jsonObject
        Device(o.s("id"), o.s("name"), o.s("platform"), o["current"]?.jsonPrimitive?.content == "true", o.s("lastSeenAt"))
    }

    suspend fun signOutDevice(id: String) = api.delete("/api/v2/devices/$id")

    suspend fun yandexLink(): YandexLink = api.getJson("/api/v2/imports/yandex").jsonObject.let {
        YandexLink(it["linked"]?.jsonPrimitive?.content == "true", it["login"]?.jsonPrimitive?.contentOrNullSafe())
    }

    suspend fun yandexStart(): YandexAuth = ApiJson.parseToJsonElement(api.postJson("/api/v2/imports/yandex/auth", "{}")).jsonObject.auth()
    suspend fun yandexPoll(session: String): YandexAuth = api.getJson("/api/v2/imports/yandex/auth/$session").jsonObject.auth()
    suspend fun yandexUnlink() = api.delete("/api/v2/imports/yandex")

    suspend fun yandexSources(): List<YandexSource> = api.getJson("/api/v2/imports/yandex/sources").jsonArray.map {
        val o = it.jsonObject
        YandexSource(o.s("title"), o["trackCount"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0, o["source"]!!)
    }

    suspend fun yandexImport(sources: List<YandexSource>): String =
        ApiJson.parseToJsonElement(api.postJson("/api/v2/imports/yandex/import", JsonObject(mapOf("sources" to JsonArray(sources.map { it.raw }))).toString()))
            .jsonObject.s("jobId")

    suspend fun latest(): Release? = runCatching {
        api.getJson("/api/v2/app/android/latest").jsonObject.let { o ->
            Release(o.s("versionCode").toInt(), o.s("versionName"), o.s("url"), o.s("sha256"), o.s("notes"))
        }
    }.getOrNull()

    /**
     * A local file → sha256 → `POST /uploads` (the server may already have those bytes:
     * then nothing is sent) → PATCH chunks from the server's offset, so an interrupted
     * upload resumes where it stopped (phase 1 §5.2).
     */
    suspend fun upload(
        name: String, size: Long, open: () -> InputStream,
        checking: (Long) -> Unit, progress: (Long, Long) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val md = MessageDigest.getInstance("SHA-256")
        var length = 0L
        open().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                length += n
                if (length % (1024 * 1024) == 0L) checking(length)
            }
        }
        require(length > 0 && (size < 0 || size == length))
        currentCoroutineContext().ensureActive()
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        val created = ApiJson.parseToJsonElement(api.postJson("/api/v2/uploads",
            buildJsonObject { put("filename", name); put("sha256", sha); put("size", length) }.toString())).jsonObject
        val id = created["id"]?.jsonPrimitive?.contentOrNullSafe()
        // The server can already own the bytes while the new library is still indexing them.
        if (created.s("exists") == "true") return@withContext id ?: "exists"
        require(!id.isNullOrBlank())
        var offset = created.s("offset").toLongOrNull() ?: 0L
        require(offset in 0..length)
        progress(offset, length)
        open().use { input ->
            var skip = offset
            while (skip > 0) {
                currentCoroutineContext().ensureActive()
                val n = input.skip(skip)
                if (n > 0) skip -= n else { check(input.read() >= 0); skip-- }
            }
            val buf = ByteArray(4 shl 20)
            while (offset < length) {
                currentCoroutineContext().ensureActive()
                val want = minOf(buf.size.toLong(), length - offset).toInt()
                var n = 0
                while (n < want) {
                    val read = input.read(buf, n, want - n)
                    check(read > 0)
                    n += read
                }
                val out = ApiJson.parseToJsonElement(api.patchBytes("/api/v2/uploads/$id", offset, buf, n)).jsonObject
                check(out.s("offset").toLong() == offset + n)
                offset += n
                progress(offset, length)
            }
        }
        id
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content.orEmpty()
    private fun JsonPrimitive.contentOrNullSafe() = content.takeIf { it != "null" }
    private fun JsonObject.auth() = YandexAuth(s("sessionId"), s("userCode"), s("verificationUrl"), s("status"), this["reason"]?.jsonPrimitive?.contentOrNullSafe(),
        OffsetDateTime.parse(s("expiresAt")).toInstant().toEpochMilli())

}
