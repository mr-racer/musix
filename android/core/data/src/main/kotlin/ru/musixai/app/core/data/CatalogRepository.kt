package ru.musixai.app.core.data

import app.musix.api.models.LibrarySummaryOut
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import ru.musixai.app.core.database.KvEntity
import ru.musixai.app.core.database.MusixDatabase
import ru.musixai.app.core.model.Album
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import ru.musixai.app.core.model.CatalogSearchResults
import ru.musixai.app.core.model.CatalogTrackHit
import ru.musixai.app.core.model.Counts
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.LibrarySummary
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.network.ApiJson
import ru.musixai.app.core.network.MusixApi
import javax.inject.Inject
import javax.inject.Singleton

enum class AlbumSort { Plays, Added, Title, Year, Genre, Sound }
enum class ArtistSort { Plays, Title, Country, Tracks }

/** The library screen's data: albums & artists from the Room mirror, the summary (per-album/artist
 *  plays, sound clusters, artist countries) from `/library/summary`, kept in Room for cold start. */
@Singleton
class CatalogRepository @Inject constructor(private val api: MusixApi, private val db: MusixDatabase) {
    private val dao = db.library()

    val summary: Flow<LibrarySummary> = db.mirror().kvFlow(KEY).mapNotNull { raw ->
        raw?.let { runCatching { ApiJson.decodeFromString(LibrarySummaryOut.serializer(), it) }.getOrNull() }?.let { s ->
            LibrarySummary(
                counts = Counts(s.counts.tracks, s.counts.albums, s.counts.artists, s.counts.playlists),
                genres = s.genres.size,
                plays = s.plays,
                playedMs = s.playedMs.toLong(),
                firstAddedAt = s.firstAddedAt?.toInstant()?.toEpochMilli(),
                albumPlays = s.albumPlays.orEmpty(),
                albumLast = s.albumLast.orEmpty().mapValues { it.value.toInstant().toEpochMilli() },
                artistPlays = s.artistPlays.orEmpty(),
                albumCluster = s.albumCluster.orEmpty(),
                clusters = s.clusters.orEmpty().associate { it.id to it.name },
                artistCountry = s.artistCountry.orEmpty(),
            )
        }
    }

    /** The library's first and last release year, when any track carries one. */
    val years: Flow<IntRange?> = dao.years().map { y -> val lo = y?.lo; val hi = y?.hi; if (lo != null && hi != null) lo..hi else null }

    suspend fun refresh() {
        val s = api.call { screens.librarySummaryApiV2LibrarySummaryGet() }
        db.mirror().putKv(KvEntity(KEY, ApiJson.encodeToString(LibrarySummaryOut.serializer(), s)))
    }

    private val summaryOrNull: Flow<LibrarySummary?> = summary.map<LibrarySummary, LibrarySummary?> { it }.onStart { emit(null) }

    val allAlbums: Flow<List<AlbumCard>> = combine(dao.albumRows(), summaryOrNull) { rows, s ->
        val images = if (rows.isEmpty()) emptyMap() else rows.mapNotNull { it.coverImageId }.distinct().chunked(500).flatMap { dao.images(it) }.associateBy { it.id }
        val plays = s?.albumPlays.orEmpty()
        val last = s?.albumLast.orEmpty()
        val clusters = s?.albumCluster.orEmpty()
        rows.map { r ->
            AlbumCard(
                id = r.id,
                title = r.title,
                artist = r.artist,
                year = r.year,
                tracks = r.tracks,
                addedAt = r.addedAt,
                image = r.coverImageId?.let { images[it]?.model() },
                plays = plays[r.id] ?: 0,
                genre = r.genre,
                clusterId = clusters[r.id],
                lastPlayedAt = last[r.id],
            )
        }
    }

    val allArtists: Flow<List<ArtistCard>> = combine(dao.artistRows(), summaryOrNull) { rows, s ->
        val images = if (rows.isEmpty()) emptyMap() else rows.mapNotNull { it.imageId }.distinct().chunked(500).flatMap { dao.images(it) }.associateBy { it.id }
        val plays = s?.artistPlays.orEmpty()
        val countries = s?.artistCountry.orEmpty()
        rows.map { r ->
            ArtistCard(
                id = r.id,
                name = r.name,
                sortName = r.sortName,
                tracks = r.tracks,
                albums = r.albums,
                image = r.imageId?.let { images[it]?.model() },
                plays = plays[r.id] ?: 0,
                countryCode = countries[r.id],
            )
        }
    }

    fun albums(sort: Flow<AlbumSort>): Flow<List<AlbumCard>> = combine(allAlbums, sort) { cards, s ->
        when (s) {
            AlbumSort.Plays -> cards.sortedWith(compareByDescending<AlbumCard> { it.plays }.thenByDescending { it.addedAt })
            AlbumSort.Year -> cards.sortedWith(compareByDescending<AlbumCard> { it.year ?: 0 }.thenBy { it.title.lowercase() })
            AlbumSort.Title -> cards.sortedBy { it.title.lowercase() }
            AlbumSort.Added -> cards.sortedByDescending { it.addedAt }
            AlbumSort.Genre -> cards.sortedWith(compareBy<AlbumCard> { it.genre ?: "ЯЯЯ" }.thenByDescending { it.plays })
            AlbumSort.Sound -> cards.sortedWith(compareBy<AlbumCard> { it.clusterId ?: Int.MAX_VALUE }.thenByDescending { it.plays })
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 12): Pair<List<Track>, Map<String, Image>> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList<Track>() to emptyMap()
        val rows = dao.searchTracks(q, limit)
        val imgIds = rows.mapNotNull { it.coverImageId }.distinct()
        val imgs = if (imgIds.isEmpty()) emptyMap() else dao.images(imgIds).associate { it.id to it.model() }
        return rows.map { it.model() } to imgs
    }

    suspend fun album(id: String): Album? = dao.album(id)?.let { Album(it.id, it.title, it.year, it.albumArtistId, it.coverImageId) }

    fun albumTracks(id: String): Flow<List<Track>> = dao.albumTracks(id).map { r -> r.map { it.model() } }

    private companion object { const val KEY = "screen.summary" }
}

/** Fewer plays than this say nothing about what one listens to most. */
private const val ENOUGH_PLAYS = 10

/**
 * Ranks local library artists, albums, and Room-matched tracks for instant non-AI catalog search
 * (shared by Home and Library). An empty query shows the listener's most played artists and albums, once
 * there have been [ENOUGH_PLAYS] plays to tell: a new account is offered nothing.
 */
fun buildCatalogSearchResults(
    rawQuery: String,
    artists: List<ArtistCard>,
    albums: List<AlbumCard>,
    tracks: List<Track>,
    trackImages: Map<String, Image>,
    loading: Boolean = false,
    ready: Boolean = true,
): CatalogSearchResults {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) {
        val known = maxOf(artists.sumOf { it.plays }, albums.sumOf { it.plays }) >= ENOUGH_PLAYS
        return CatalogSearchResults(
            query = "",
            loading = loading,
            ready = ready,
            artists = if (known) artists.filter { it.plays > 0 }.sortedByDescending { it.plays }.take(3) else emptyList(),
            albums = if (known) albums.filter { it.plays > 0 }.sortedByDescending { it.plays }.take(3) else emptyList(),
            tracks = emptyList(),
        )
    }
    fun rank(text: String): Int {
        val n = text.lowercase()
        return when {
            n.startsWith(q) -> 0
            n.contains(" $q") -> 1
            n.contains(q) -> 2
            else -> -1
        }
    }
    val ar = artists.mapNotNull { a -> rank(a.name).takeIf { it >= 0 }?.let { a to it } }
        .sortedWith(compareBy<Pair<ArtistCard, Int>> { it.second }.thenByDescending { it.first.plays })
        .take(3).map { it.first }
    val al = albums.mapNotNull { a -> rank("${a.title} ${a.artist.orEmpty()}").takeIf { it >= 0 }?.let { a to it } }
        .sortedWith(compareBy<Pair<AlbumCard, Int>> { it.second }.thenByDescending { it.first.plays })
        .take(4).map { it.first }
    val tr = tracks.take(6).map { t -> CatalogTrackHit(t, t.coverImageId?.let { trackImages[it] }) }
    return CatalogSearchResults(
        query = rawQuery.trim(),
        loading = loading,
        ready = ready,
        artists = ar,
        albums = al,
        tracks = tr,
    )
}
