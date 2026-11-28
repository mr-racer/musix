package ru.musixai.app.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.data.ArtistSort
import ru.musixai.app.core.data.CatalogRepository
import ru.musixai.app.core.data.LibraryRepository
import ru.musixai.app.core.data.PlaylistRepository
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.LibrarySummary
import ru.musixai.app.core.model.Playlist
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.player.PlayerController
import javax.inject.Inject

@Immutable
data class LocalSearchResults(
    val query: String = "",
    val artists: List<ArtistCard> = emptyList(),
    val albums: List<AlbumCard> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val images: Map<String, Image> = emptyMap(),
)

private data class LibraryLocalState(
    val tab: LibraryTab = LibraryTab.Albums,
    val albumSort: AlbumSort = AlbumSort.Plays,
    val artistSort: ArtistSort = ArtistSort.Plays,
    val albumView: CollectionView = CollectionView.Grid,
    val artistView: CollectionView = CollectionView.Grid,
    val albumCols: Int = 2,
    val artistCols: Int = 2,
    val playedAlbumIds: Set<String> = emptySet(),
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchTracks: List<Track> = emptyList(),
    val searchTrackImages: Map<String, Image> = emptyMap(),
    val offline: Boolean = false,
    val error: String? = null,
)

@Immutable
data class LibraryUi(
    val tab: LibraryTab = LibraryTab.Albums,
    val summary: LibrarySummary? = null,
    val albumSort: AlbumSort = AlbumSort.Plays,
    val artistSort: ArtistSort = ArtistSort.Plays,
    val albumView: CollectionView = CollectionView.Grid,
    val artistView: CollectionView = CollectionView.Grid,
    val albumCols: Int = 2,
    val artistCols: Int = 2,
    val albums: List<AlbumCard> = emptyList(),
    val albumGroups: List<LibraryGroup<AlbumCard>> = emptyList(),
    val artists: List<ArtistCard> = emptyList(),
    val artistGroups: List<LibraryGroup<ArtistCard>> = emptyList(),
    val playlists: List<Pair<Playlist, List<Image?>>> = emptyList(),
    val clusters: Map<Int, String> = emptyMap(),
    val playedAlbumIds: Set<String> = emptySet(),
    val searchOpen: Boolean = false,
    val searchResults: LocalSearchResults = LocalSearchResults(),
    val loaded: Boolean = false,
    val offline: Boolean = false,
    val error: String? = null,
) {
    fun isSealed(album: AlbumCard): Boolean = album.plays <= 0 && album.id !in playedAlbumIds
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val catalog: CatalogRepository,
    private val playlists: PlaylistRepository,
    private val library: LibraryRepository,
    private val player: PlayerController,
) : ViewModel() {
    private val local = MutableStateFlow(LibraryLocalState())
    private var searchJob: Job? = null

    private val summaryOrNull = catalog.summary.onStart<LibrarySummary?> { emit(null) }

    private val playlistCards = combine(playlists.playlists, playlists.covers) { ps, covers ->
        val ids = covers.values.flatten().distinct()
        val imgs = if (ids.isEmpty()) emptyMap() else library.images(ids)
        ps.map { p -> p to covers[p.id].orEmpty().take(4).map { imgs[it] } }
    }

    val ui: StateFlow<LibraryUi> = combine(
        local,
        summaryOrNull,
        catalog.allAlbums,
        catalog.allArtists,
        playlistCards,
    ) { l, s, albums, artists, pls ->
        val clusters = s?.clusters.orEmpty()
        val aGroups = groupAlbums(albums, l.albumSort, clusters)
        val arGroups = groupArtists(artists, l.artistSort)
        val sr = buildSearchResults(l.searchQuery, artists, albums, l.searchTracks, l.searchTrackImages)
        LibraryUi(
            tab = l.tab,
            summary = s,
            albumSort = l.albumSort,
            artistSort = l.artistSort,
            albumView = l.albumView,
            artistView = l.artistView,
            albumCols = l.albumCols,
            artistCols = l.artistCols,
            albums = aGroups.flatMap { it.items },
            albumGroups = aGroups,
            artists = arGroups.flatMap { it.items },
            artistGroups = arGroups,
            playlists = pls,
            clusters = clusters,
            playedAlbumIds = l.playedAlbumIds,
            searchOpen = l.searchOpen,
            searchResults = sr,
            loaded = true,
            offline = l.offline,
            error = l.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUi())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            local.update { it.copy(error = null) }
            runCatching { catalog.refresh() }
                .onSuccess { local.update { it.copy(offline = false, error = null) } }
                .onFailure { local.update { it.copy(offline = true) } }
        }
    }

    fun selectTab(tab: LibraryTab) = local.update { it.copy(tab = tab) }
    fun setAlbumSort(sort: AlbumSort) = local.update { it.copy(albumSort = sort) }
    fun setArtistSort(sort: ArtistSort) = local.update { it.copy(artistSort = sort) }
    fun setAlbumView(view: CollectionView) = local.update { it.copy(albumView = view) }
    fun setArtistView(view: CollectionView) = local.update { it.copy(artistView = view) }
    fun setAlbumCols(cols: Int) = local.update { it.copy(albumCols = cols.coerceIn(2, 4)) }
    fun setArtistCols(cols: Int) = local.update { it.copy(artistCols = cols.coerceIn(2, 4)) }
    fun markAlbumPlayed(albumId: String) = local.update { it.copy(playedAlbumIds = it.playedAlbumIds + albumId) }

    fun openSearch() = local.update { it.copy(searchOpen = true) }
    fun closeSearch() = local.update { it.copy(searchOpen = false, searchQuery = "", searchTracks = emptyList(), searchTrackImages = emptyMap()) }

    fun setSearchQuery(q: String) {
        local.update { it.copy(searchQuery = q) }
        searchJob?.cancel()
        val trimmed = q.trim()
        if (trimmed.isEmpty()) {
            local.update { it.copy(searchTracks = emptyList(), searchTrackImages = emptyMap()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(90)
            val (tracks, imgs) = runCatching { catalog.searchTracks(trimmed, 8) }.getOrDefault(emptyList<Track>() to emptyMap())
            local.update { it.copy(searchTracks = tracks, searchTrackImages = imgs) }
        }
    }

    fun playTrack(track: Track) = player.playTracks(listOf(track.id), 0, "library_search")
    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) viewModelScope.launch { playlists.create(clean) }
    }

    private fun buildSearchResults(
        raw: String,
        artists: List<ArtistCard>,
        albums: List<AlbumCard>,
        tracks: List<Track>,
        trackImages: Map<String, Image>,
    ): LocalSearchResults {
        val q = raw.trim().lowercase()
        if (q.isEmpty()) {
            return LocalSearchResults(
                query = "",
                artists = artists.sortedByDescending { it.plays }.take(3),
                albums = albums.sortedByDescending { it.plays }.take(3),
                tracks = emptyList(),
                images = emptyMap(),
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
        val tr = tracks.take(6)
        return LocalSearchResults(query = raw.trim(), artists = ar, albums = al, tracks = tr, images = trackImages)
    }
}
