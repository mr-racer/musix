package ru.musixai.app.feature.library

import android.os.SystemClock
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
import ru.musixai.app.core.data.buildCatalogSearchResults
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import ru.musixai.app.core.model.CatalogSearchResults
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.LibrarySummary
import ru.musixai.app.core.model.Playlist
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.player.PlayerController
import javax.inject.Inject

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
    val searchInput: String = "",
    val committedQuery: String = "",
    val searchLoading: Boolean = false,
    val searchSkeletonHold: Boolean = false,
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
    val searchResults: CatalogSearchResults = CatalogSearchResults(),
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
        val sr = if (l.searchSkeletonHold) {
            CatalogSearchResults(query = l.searchInput.trim(), loading = true, ready = false)
        } else {
            buildCatalogSearchResults(
                rawQuery = l.committedQuery,
                artists = artists,
                albums = albums,
                tracks = l.searchTracks,
                trackImages = l.searchTrackImages,
                loading = l.searchLoading,
                ready = true,
            )
        }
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

    fun closeSearch() {
        searchJob?.cancel()
        local.update {
            it.copy(
                searchOpen = false,
                searchInput = "",
                committedQuery = "",
                searchLoading = false,
                searchSkeletonHold = false,
                searchTracks = emptyList(),
                searchTrackImages = emptyMap(),
            )
        }
    }

    fun setSearchQuery(q: String) {
        searchJob?.cancel()
        val trimmed = q.trim()
        if (trimmed.isEmpty()) {
            local.update {
                it.copy(
                    searchInput = "",
                    committedQuery = "",
                    searchLoading = false,
                    searchSkeletonHold = false,
                    searchTracks = emptyList(),
                    searchTrackImages = emptyMap(),
                )
            }
            return
        }
        val showSkeleton = local.value.committedQuery.isEmpty() || local.value.searchSkeletonHold
        local.update {
            it.copy(
                searchInput = q,
                searchLoading = true,
                searchSkeletonHold = showSkeleton,
            )
        }
        searchJob = viewModelScope.launch {
            val t0 = SystemClock.uptimeMillis()
            delay(130)
            val (tracks, imgs) = runCatching { catalog.searchTracks(trimmed, 8) }.getOrDefault(emptyList<Track>() to emptyMap())
            if (showSkeleton) {
                val elapsed = SystemClock.uptimeMillis() - t0
                if (elapsed < 220L) delay(220L - elapsed)
            }
            local.update {
                it.copy(
                    committedQuery = trimmed,
                    searchLoading = false,
                    searchSkeletonHold = false,
                    searchTracks = tracks,
                    searchTrackImages = imgs,
                )
            }
        }
    }

    fun playTrack(track: Track) = player.playTracks(listOf(track.id), 0, "library_search")
    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) viewModelScope.launch { playlists.create(clean) }
    }
}
