package ru.musixai.app.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.Empty
import ru.musixai.app.core.designsystem.content.MosaicCover
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassScene
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.LargeTitleHeader
import ru.musixai.app.core.designsystem.surface.LargeTitleTab
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.surface.rememberMorph
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Playlist
import ru.musixai.app.core.model.Track
import kotlin.math.abs

@Composable
fun LibraryRoute(
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit = {},
    onPlaylist: (String) -> Unit,
    stats: @Composable () -> Unit,
    vm: LibraryViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LibraryScreen(ui, vm, onAlbum, onArtist, onPlaylist, stats)
}

@Composable
fun LibraryScreen(
    ui: LibraryUi,
    vm: LibraryViewModel,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit,
    onPlaylist: (String) -> Unit,
    stats: @Composable () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val tabs = LibraryTab.entries
    val pagerState = rememberPagerState(initialPage = ui.tab.ordinal, pageCount = { tabs.size })

    val albumsListState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val playlistsGridState = rememberLazyGridState()
    val statsScrollState = rememberScrollState()

    var activeAlbumGroup by remember { mutableIntStateOf(0) }
    var activeArtistGroup by remember { mutableIntStateOf(0) }
    var pinchActive by remember { mutableStateOf(false) }

    // Peeling album id (shrink-wrap film animation)
    var peelingAlbumId by remember { mutableStateOf<String?>(null) }

    // Sort/view morph menu state
    val reduced = rememberReducedMotion()
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    val menuMorph = rememberMorph(menuOpen, reduced)

    // New playlist morph menu state
    var newPlOpen by remember { mutableStateOf(false) }
    var newPlAnchor by remember { mutableStateOf<Rect?>(null) }
    val newPlMorph = rememberMorph(newPlOpen, reduced)

    // Sync pager <-> ViewModel tab & fire Page haptic on settle
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { page ->
            val target = tabs[page]
            if (target != ui.tab) {
                haptics.perform(HapticPattern.Page, fromUser = true)
                vm.selectTab(target)
            }
        }
    }

    val currentTab = tabs[pagerState.currentPage]
    val showMenuBtn = currentTab == LibraryTab.Albums || currentTab == LibraryTab.Artists
    val activeGroups = when (currentTab) {
        LibraryTab.Albums -> ui.albumGroups
        LibraryTab.Artists -> ui.artistGroups
        else -> emptyList()
    }
    val showChips = showMenuBtn && activeGroups.size > 1
    val chipsHeight = if (showChips) 42.dp else 0.dp

    // Collapse progress 0..1 from scroll offset (48 dp fold range, matching library.css)
    val foldRangePx = with(density) { 48.dp.toPx() }
    val collapse by remember(albumsListState, artistsListState, playlistsGridState, statsScrollState, pagerState, foldRangePx) {
        derivedStateOf {
            fun foldOf(page: Int): Float = when (page) {
                0 -> listFold(albumsListState, foldRangePx)
                1 -> listFold(artistsListState, foldRangePx)
                2 -> gridFold(playlistsGridState, foldRangePx)
                else -> (statsScrollState.value / foldRangePx).coerceIn(0f, 1f)
            }
            val base = foldOf(pagerState.currentPage)
            val off = pagerState.currentPageOffsetFraction
            if (abs(off) < 0.001f) base
            else {
                val otherPage = (pagerState.currentPage + if (off > 0f) 1 else -1).coerceIn(0, tabs.lastIndex)
                maxOf(base, foldOf(otherPage))
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg)) {
        val horizontalPadding = when {
            maxWidth < 380.dp -> 16.dp
            maxWidth > 436.dp -> 24.dp
            else -> 20.dp
        }
        val offlinePad = if (ui.offline) 36.dp else 0.dp
        val topPadding = 104.dp + chipsHeight + offlinePad
        val bottomPadding = 160.dp

        GlassScene(
            modifier = Modifier.fillMaxSize(),
            background = {
                Box(Modifier.fillMaxSize().background(c.bg)) {
                    // 3D Depth HorizontalPager across the 4 tabs
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = !pinchActive && !ui.searchOpen && !menuOpen && !newPlOpen,
                        beyondViewportPageCount = 1,
                    ) { page ->
                        Box(
                            Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .graphicsLayer {
                                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                    val clamped = pageOffset.coerceIn(-1f, 1f)
                                    cameraDistance = 16f * density.density
                                    // Rotate up to 14° on the far edge ("Глубина" r3)
                                    rotationY = clamped * -14f
                                    transformOrigin = if (clamped >= 0f) TransformOrigin(1f, 0.45f) else TransformOrigin(0f, 0.45f)
                                    val s = 1f - abs(clamped) * 0.06f
                                    scaleX = s
                                    scaleY = s
                                    alpha = (1f - abs(clamped) * 0.35f).coerceIn(0f, 1f)
                                }
                        ) {
                            when (tabs[page]) {
                                LibraryTab.Albums -> {
                                    CollectionWall(
                                        groups = ui.albumGroups,
                                        view = ui.albumView,
                                        cols = ui.albumCols,
                                        loaded = ui.loaded,
                                        emptyTitle = "Пока ни одного альбома",
                                        emptyBody = "Альбомы появятся здесь, когда ты загрузишь файлы или подключишь Яндекс Музыку в настройках.",
                                        listState = albumsListState,
                                        topContentPadding = topPadding,
                                        bottomContentPadding = bottomPadding,
                                        horizontalPadding = horizontalPadding,
                                        onColsChange = vm::setAlbumCols,
                                        onActiveGroupChange = { activeAlbumGroup = it },
                                        onPullSearch = vm::openSearch,
                                        onPinchActive = { pinchActive = it },
                                        itemKey = { it.id },
                                        tileContent = { album, cols, mod ->
                                            val sealed = ui.isSealed(album)
                                            AlbumWallTile(
                                                album = album,
                                                cols = cols,
                                                sealed = sealed,
                                                peeling = peelingAlbumId == album.id,
                                                modifier = mod,
                                                onPeelOpen = {
                                                    peelingAlbumId = null
                                                    onAlbum(album.id)
                                                },
                                                onClick = {
                                                    if (sealed) {
                                                        peelingAlbumId = album.id
                                                    } else {
                                                        onAlbum(album.id)
                                                    }
                                                },
                                            )
                                        },
                                        rowContent = { album ->
                                            AlbumWallRow(album, sealed = ui.isSealed(album)) { onAlbum(album.id) }
                                        },
                                    )
                                }

                                LibraryTab.Artists -> {
                                    CollectionWall(
                                        groups = ui.artistGroups,
                                        view = ui.artistView,
                                        cols = ui.artistCols,
                                        loaded = ui.loaded,
                                        emptyTitle = "Пока ни одного артиста",
                                        emptyBody = "Артист появляется, когда у него в библиотеке три песни или свой альбом.",
                                        listState = artistsListState,
                                        topContentPadding = topPadding,
                                        bottomContentPadding = bottomPadding,
                                        horizontalPadding = horizontalPadding,
                                        onColsChange = vm::setArtistCols,
                                        onActiveGroupChange = { activeArtistGroup = it },
                                        onPullSearch = vm::openSearch,
                                        onPinchActive = { pinchActive = it },
                                        itemKey = { it.id },
                                        tileContent = { artist, cols, mod ->
                                            ArtistWallTile(artist, cols, mod) { onArtist(artist.id) }
                                        },
                                        rowContent = { artist ->
                                            ArtistWallRow(artist) { onArtist(artist.id) }
                                        },
                                    )
                                }

                                LibraryTab.Playlists -> {
                                    PlaylistsPane(
                                        playlists = ui.playlists,
                                        gridState = playlistsGridState,
                                        topContentPadding = topPadding,
                                        bottomContentPadding = bottomPadding,
                                        horizontalPadding = horizontalPadding,
                                        newPlAnchorAlpha = newPlMorph.anchorAlpha,
                                        onPlaylist = onPlaylist,
                                        onNewAnchor = { newPlAnchor = it },
                                        onNewClick = { newPlOpen = true },
                                    )
                                }

                                LibraryTab.Stats -> {
                                    Column(
                                        Modifier
                                            .fillMaxSize()
                                            .verticalScroll(statsScrollState)
                                            .padding(top = topPadding, bottom = bottomPadding, start = horizontalPadding, end = horizontalPadding),
                                    ) {
                                        stats()
                                    }
                                }
                            }
                        }
                    }
                }
            },
        ) {
            // Folding LargeTitleHeader over the GlassScene so glass buttons refract the wall
            LargeTitleHeader(
                title = "Библиотека",
                collapse = { collapse },
                tabs = listOf(
                    LargeTitleTab("Альбомы", ui.albums.size.takeIf { it > 0 }),
                    LargeTitleTab("Артисты", ui.artists.size.takeIf { it > 0 }),
                    LargeTitleTab("Плейлисты", ui.playlists.size.takeIf { it > 0 }),
                    LargeTitleTab("Статистика"),
                ),
                selectedTab = pagerState.currentPage,
                tabProgress = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                onSelectTab = { idx ->
                    if (idx == pagerState.currentPage) {
                        scope.launch {
                            when (idx) {
                                0 -> albumsListState.animateScrollToItem(0)
                                1 -> artistsListState.animateScrollToItem(0)
                                2 -> playlistsGridState.animateScrollToItem(0)
                                3 -> statsScrollState.animateScrollTo(0)
                            }
                        }
                    } else {
                        scope.launch { pagerState.animateScrollToPage(idx) }
                    }
                },
                horizontalPadding = horizontalPadding,
                toolsWidth = if (showMenuBtn) 104.dp else 54.dp,
                chipsHeight = chipsHeight,
                tools = {
                    Box(Modifier.size(40.dp).liquidGlass(CircleShape, GlassTone.Chip, shadow = false), contentAlignment = Alignment.Center) {
                        RoundButton(
                            icon = MusixIcons.Search,
                            contentDescription = "Поиск в библиотеке",
                            onClick = vm::openSearch,
                            filled = false,
                        )
                    }
                    AnimatedVisibility(
                        visible = showMenuBtn,
                        enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.7f),
                        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.7f),
                    ) {
                        Box(
                            Modifier
                                .onGloballyPositioned { menuAnchor = it.boundsInRoot() }
                                .graphicsLayer { alpha = menuMorph.anchorAlpha }
                                .size(40.dp)
                                .liquidGlass(CircleShape, GlassTone.Chip, shadow = false),
                            contentAlignment = Alignment.Center,
                        ) {
                            RoundButton(
                                icon = MusixIcons.Menu,
                                contentDescription = "Сортировка и вид",
                                onClick = { menuOpen = true },
                                filled = false,
                            )
                        }
                    }
                },
                chips = if (showChips) {
                    {
                        when (currentTab) {
                            LibraryTab.Albums -> {
                                val (_, offsets) = remember(ui.albumGroups, ui.albumView, ui.albumCols) {
                                    buildWallEntries(ui.albumGroups, ui.albumView, ui.albumCols)
                                }
                                QuickJumpChips(
                                    groups = ui.albumGroups,
                                    activeIndex = activeAlbumGroup,
                                    showCount = ui.albumSort == AlbumSort.Plays,
                                    horizontalPadding = horizontalPadding,
                                    onJump = { gi ->
                                        activeAlbumGroup = gi
                                        val target = offsets.getOrNull(gi) ?: 0
                                        scope.launch {
                                            if (abs(target - albumsListState.firstVisibleItemIndex) > 18) {
                                                albumsListState.scrollToItem(target)
                                            } else {
                                                albumsListState.animateScrollToItem(target)
                                            }
                                        }
                                    },
                                )
                            }
                            LibraryTab.Artists -> {
                                val (_, offsets) = remember(ui.artistGroups, ui.artistView, ui.artistCols) {
                                    buildWallEntries(ui.artistGroups, ui.artistView, ui.artistCols)
                                }
                                QuickJumpChips(
                                    groups = ui.artistGroups,
                                    activeIndex = activeArtistGroup,
                                    showCount = ui.artistSort == ru.musixai.app.core.data.ArtistSort.Plays,
                                    horizontalPadding = horizontalPadding,
                                    onJump = { gi ->
                                        activeArtistGroup = gi
                                        val target = offsets.getOrNull(gi) ?: 0
                                        scope.launch {
                                            if (abs(target - artistsListState.firstVisibleItemIndex) > 18) {
                                                artistsListState.scrollToItem(target)
                                            } else {
                                                artistsListState.animateScrollToItem(target)
                                            }
                                        }
                                    },
                                )
                            }
                            else -> Unit
                        }
                    }
                } else null,
            )

            // Offline banner if summary refresh failed
            if (ui.offline) {
                Row(
                    Modifier
                        .statusBarsPadding()
                        .padding(start = horizontalPadding, top = 100.dp + chipsHeight - 48.dp * collapse)
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.plate)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(c.amber))
                    Text("Нет сети — показана локальная копия", style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = c.textSubtle))
                }
            }

            // Sort & View MorphMenu
            SortViewMenu(
                morph = menuMorph,
                anchor = menuAnchor,
                tab = currentTab,
                albumSort = ui.albumSort,
                artistSort = ui.artistSort,
                view = if (currentTab == LibraryTab.Albums) ui.albumView else ui.artistView,
                hasClusters = ui.clusters.isNotEmpty(),
                onAlbumSort = { s ->
                    vm.setAlbumSort(s)
                    scope.launch { albumsListState.scrollToItem(0) }
                },
                onArtistSort = { s ->
                    vm.setArtistSort(s)
                    scope.launch { artistsListState.scrollToItem(0) }
                },
                onView = { v ->
                    if (currentTab == LibraryTab.Albums) vm.setAlbumView(v) else vm.setArtistView(v)
                },
                onClose = { menuOpen = false },
            )

            // New Playlist MorphMenu
            NewPlaylistMenu(
                morph = newPlMorph,
                anchor = newPlAnchor,
                onCreate = vm::createPlaylist,
                onClose = { newPlOpen = false },
            )

            // Instant local search overlay
            LibrarySearchOverlay(
                open = ui.searchOpen,
                results = ui.searchResults,
                onQuery = vm::setSearchQuery,
                onAlbum = onAlbum,
                onArtist = onArtist,
                onTrack = vm::playTrack,
                onClose = vm::closeSearch,
            )
        }
    }
}

@Composable
private fun PlaylistsPane(
    playlists: List<Pair<Playlist, List<Image?>>>,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    horizontalPadding: Dp,
    newPlAnchorAlpha: Float,
    onPlaylist: (String) -> Unit,
    onNewAnchor: (Rect) -> Unit,
    onNewClick: () -> Unit,
) {
    val c = MusixTheme.colors
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding, start = horizontalPadding, end = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (playlists.isEmpty()) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Плейлистов пока нет", style = MusixTheme.text.lead.copy(color = c.text))
                    Empty("Собери первый — или добавляй песни в плейлист прямо из плеера.")
                }
            }
        }
        items(playlists, key = { it.first.id }) { (pl, covers) ->
            Column(Modifier.pressable(role = Press.Card) { onPlaylist(pl.id) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))) {
                    MosaicCover(covers, Modifier.fillMaxSize(), size = 180.dp, radius = 12.dp)
                }
                Text(
                    pl.name,
                    Modifier.padding(top = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text),
                )
                Text(
                    "${pl.itemCount} ${pluralRu(pl.itemCount, "трек", "трека", "треков")}",
                    Modifier.padding(top = 2.dp),
                    style = MusixTheme.text.caption.copy(color = c.textSubtle),
                )
            }
        }
        item(key = "new_playlist") {
            Column(
                Modifier
                    .onGloballyPositioned { onNewAnchor(it.boundsInRoot()) }
                    .graphicsLayer { alpha = newPlAnchorAlpha }
                    .pressable(role = Press.Card, onClick = onNewClick),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.plate)
                        .border(1.dp, c.border, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MusixIcons.Plus, "Новый плейлист", Modifier.size(28.dp), tint = c.textMuted)
                }
                Text(
                    "Новый плейлист",
                    Modifier.padding(top = 8.dp),
                    style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.textMuted),
                )
            }
        }
    }
}

private fun listFold(state: LazyListState, rangePx: Float): Float =
    if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / rangePx).coerceIn(0f, 1f)

private fun gridFold(state: androidx.compose.foundation.lazy.grid.LazyGridState, rangePx: Float): Float =
    if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / rangePx).coerceIn(0f, 1f)

/** Kept for shared callers (Detail.kt / SearchScreen.kt). */
@Composable
fun TrackLine(t: Track, image: Image?, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Cover(image, t.album ?: t.title, t.artist, size = 46.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text))
            Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, color = c.textMuted))
        }
        trailing?.invoke()
    }
}
