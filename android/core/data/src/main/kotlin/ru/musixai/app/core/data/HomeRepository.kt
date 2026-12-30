package ru.musixai.app.core.data

import androidx.room.withTransaction
import app.musix.api.models.HomeOut
import app.musix.api.models.ImageData
import app.musix.api.models.TrackOut
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import ru.musixai.app.core.database.KvEntity
import ru.musixai.app.core.database.MusixDatabase
import ru.musixai.app.core.model.ArtistRef
import ru.musixai.app.core.model.Counts
import ru.musixai.app.core.model.DayAlbum
import ru.musixai.app.core.model.DayTrack
import ru.musixai.app.core.model.Home
import ru.musixai.app.core.model.Weather
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Palette
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.model.Vibe
import ru.musixai.app.core.model.WeeklyPulse
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import javax.inject.Inject
import javax.inject.Singleton

/** `GET /home` (the one BFF call of the home screen). The last answer is kept in Room, so
 *  a cold start renders at once and offline still shows the last home (spec §2). */
@Singleton
class HomeRepository @Inject constructor(private val api: MusixApi, private val db: MusixDatabase) {
    val home: Flow<Home> = db.mirror().kvFlow(KEY).mapNotNull { raw ->
        raw?.let { runCatching { ApiJson.decodeFromString(HomeOut.serializer(), it).model() }.getOrNull() }
    }.onEach { sky = it.weather?.kind.orEmpty() }

    /** The weather last seen, for a page that is drawn before [home] has answered it. */
    @Volatile var sky: String = ""
        private set

    suspend fun refresh() {
        val tz = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        val out = api.call { screens.homeApiV2HomeGet(tz) }
        db.mirror().putKv(KvEntity(KEY, ApiJson.encodeToString(HomeOut.serializer(), out)))
    }

    /** «Настроить волну»: the presets, in the server's order (both rows). */
    suspend fun presets(): List<ru.musixai.app.core.model.WavePreset> = api.call { stream.presetsApiV2StreamPresetsGet() }
        .sortedBy { it.position }.map { ru.musixai.app.core.model.WavePreset(it.id, it.row.value, it.labelRu) }

    /** The account's choice, from the synced settings (`stream`): the same on every device. */
    val wave: Flow<Pair<String, String?>> = db.mirror().kvFlow(SyncEngine.SETTINGS).map { raw ->
        val s = raw.settings()["stream"] as? JsonObject
        ((s?.get("familiarity") as? JsonPrimitive)?.contentOrNull ?: "mix") to (s?.get("sound") as? JsonPrimitive)?.contentOrNull
    }

    suspend fun setWave(familiarity: String, sound: String?) {
        api.call { stream.settingsApiV2StreamSettingsPut(app.musix.api.models.StreamSettings(familiarity = familiarity, sound = sound)) }
        val stream = buildJsonObject { put("familiarity", familiarity); put("sound", sound) }
        // the mirror at once, without waiting for /sync; the other settings stay as they are
        db.withTransaction {
            val m = db.mirror()
            m.putKv(KvEntity(SyncEngine.SETTINGS, JsonObject(m.kv(SyncEngine.SETTINGS).settings() + ("stream" to stream)).toString()))
        }
    }

    private companion object {
        const val KEY = "screen.home"
    }
}

private fun String?.settings(): JsonObject =
    this?.let { runCatching { ApiJson.parseToJsonElement(it).jsonObject }.getOrNull() } ?: JsonObject(emptyMap())

internal fun TrackOut.model() = Track(
    id = id.toString(), title = titleDisplay ?: title, artist = artistDisplay,
    artists = artists.map { ArtistRef(it.id.toString(), it.name) }, albumId = albumId?.toString(), album = album, year = year,
    genre = genre, durationMs = (durationMs ?: 0).toLong(), trackNo = trackNo, discNo = discNo, coverImageId = coverImageId,
    addedAt = addedAt.toInstant().toEpochMilli(),
)

internal fun ImageData.model() = Image(
    id = id, blurhash = blurhash, width = width, height = height,
    palette = palette?.let { Palette(it.dominant, it.vibrant, it.muted, it.accent.dark, it.accent.light) },
    urls = urls.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }.toMap(),
    bg = urls["bg"],
)

private fun HomeOut.model() = Home(
    vibes = vibes.map { v -> Vibe(v.id.toString(), v.name, v.tracks.map { it.model() }, v.weight.toDouble()) },
    wavePhrase = wave?.phrase,
    counts = Counts(counts.tracks, counts.albums, counts.artists, counts.playlists),
    pulse = pulse.let { WeeklyPulse(it.playedMs.toLong(), it.dailyMs.map { d -> d.toLong() }, it.discoveries, it.topGenre) },
    recent = recent.map { it.model() },
    recentlyAdded = recentlyAdded.map { it.model() },
    playlists = playlists.map { it.entity(0).model() },
    images = images.mapValues { it.value.model() },
    dayAlbum = dayAlbum?.let { d ->
        DayAlbum(
            kind = d.kind.value, day = d.day, albumId = d.album.id.toString(), title = d.album.title,
            artist = d.album.albumArtist?.name, year = d.album.originalYear ?: d.album.year, coverImageId = d.album.coverImageId,
            tracks = d.tracks.map { DayTrack(it.id.toString(), it.title, (it.durationMs ?: 0).toLong(), it.heard) },
            plays = d.plays, lastPlayedAt = d.lastPlayedAt?.toInstant()?.toEpochMilli(), songId = d.songId?.toString(),
            songPlays = d.songPlays, artistRank = d.artistRank, artistPlayedMin = d.artistPlayedMin, otherAlbumsHeard = d.otherAlbumsHeard,
        )
    },
    weather = weather?.let { Weather(it.kind.value, it.temperatureC?.toDouble()) },
)
