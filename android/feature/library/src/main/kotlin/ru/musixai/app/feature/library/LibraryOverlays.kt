package ru.musixai.app.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.data.ArtistSort
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.control.PillStyle
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.control.Segments
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.surface.FullscreenOverlay
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.Morph
import ru.musixai.app.core.designsystem.surface.MorphFrom
import ru.musixai.app.core.designsystem.surface.MorphMenu
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Track

private data class SortOption<T>(val value: T, val label: String, val sub: String, val enabled: Boolean = true)

@Composable
internal fun SortViewMenu(
    morph: Morph,
    anchor: Rect?,
    tab: LibraryTab,
    albumSort: AlbumSort,
    artistSort: ArtistSort,
    view: CollectionView,
    hasClusters: Boolean,
    onAlbumSort: (AlbumSort) -> Unit,
    onArtistSort: (ArtistSort) -> Unit,
    onView: (CollectionView) -> Unit,
    onClose: () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    MorphMenu(
        morph = morph,
        anchor = anchor,
        onClose = onClose,
        radiusFrom = 20.dp,
        scrim = 0.24f,
        radiusTo = 20.dp,
        glass = GlassTone.Deep,
        tilt = 4f,
        maxWidth = 262.dp,
        from = MorphFrom(
            glass = GlassTone.Chip,
            face = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(MusixIcons.Menu, null, Modifier.size(18.dp), tint = c.text)
                }
            },
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(
                "СОРТИРОВКА",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MusixTheme.text.cap.copy(color = c.textSubtle),
            )
            if (tab == LibraryTab.Albums) {
                val opts = listOf(
                    SortOption(AlbumSort.Plays, "Слушаю чаще", "группами по прослушиваниям"),
                    SortOption(AlbumSort.Added, "Новые", "по месяцу добавления"),
                    SortOption(AlbumSort.Title, "А–Я", "по буквам"),
                    SortOption(AlbumSort.Year, "Год", "по десятилетиям"),
                    SortOption(AlbumSort.Genre, "Жанр по тегам", "из файлов"),
                    SortOption(AlbumSort.Sound, "Жанр по звучанию", if (hasClusters) "по карте звучания" else "нет карты звучания", enabled = hasClusters),
                )
                opts.forEach { opt ->
                    SortRow(
                        label = opt.label,
                        sub = opt.sub,
                        checked = albumSort == opt.value,
                        enabled = opt.enabled,
                        onClick = {
                            if (opt.enabled) {
                                haptics.perform(HapticCue.Tick, fromUser = true)
                                onAlbumSort(opt.value)
                                onClose()
                            }
                        },
                    )
                }
            } else {
                val opts = listOf(
                    SortOption(ArtistSort.Plays, "Слушаю чаще", "группами по прослушиваниям"),
                    SortOption(ArtistSort.Title, "А–Я", "по буквам"),
                    SortOption(ArtistSort.Country, "По стране", "откуда артист"),
                    SortOption(ArtistSort.Tracks, "Больше песен", "по числу песен"),
                )
                opts.forEach { opt ->
                    SortRow(
                        label = opt.label,
                        sub = opt.sub,
                        checked = artistSort == opt.value,
                        enabled = true,
                        onClick = {
                            haptics.perform(HapticCue.Tick, fromUser = true)
                            onArtistSort(opt.value)
                            onClose()
                        },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = c.border)
            Text(
                "ВИД",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MusixTheme.text.cap.copy(color = c.textSubtle),
            )
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                Segments(
                    value = view,
                    options = listOf(CollectionView.Grid to "Плитки", CollectionView.Rows to "Строки"),
                    onChange = {
                        onView(it)
                        onClose()
                    },
                )
            }
        }
    }
}

@Composable
private fun SortRow(
    label: String,
    sub: String,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = MusixTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.pressable(role = Press.Row, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MusixTheme.text.body.copy(
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (!enabled) c.textSubtle.copy(alpha = 0.5f) else c.text,
                ),
                maxLines = 1,
            )
            Text(
                sub,
                style = MusixTheme.text.caption.copy(
                    fontSize = 12.sp,
                    color = if (!enabled) c.textSubtle.copy(alpha = 0.45f) else c.textSubtle,
                ),
                maxLines = 1,
            )
        }
        if (checked) {
            Icon(MusixIcons.Check, null, Modifier.size(18.dp), tint = c.text)
        }
    }
}

@Composable
internal fun NewPlaylistMenu(
    morph: Morph,
    anchor: Rect?,
    onCreate: (String) -> Unit,
    onClose: () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    LaunchedEffect(morph.progress > 0.5f) {
        if (morph.progress > 0.5f) runCatching { focus.requestFocus() }
    }

    MorphMenu(
        morph = morph,
        anchor = anchor,
        onClose = { name = ""; onClose() },
        radiusFrom = 14.dp,
        scrim = 0.34f,
        radiusTo = 22.dp,
        glass = GlassTone.Deep,
        from = MorphFrom(
            fill = c.plate,
            rim = c.border,
            glass = null,
            face = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(MusixIcons.Plus, null, Modifier.size(22.dp), tint = c.textMuted)
                }
            },
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Новый плейлист", style = MusixTheme.text.lead.copy(color = c.text))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (MusixTheme.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) {
                    Text("Название плейлиста", style = MusixTheme.text.body.copy(color = c.textSubtle))
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true,
                    textStyle = MusixTheme.text.body.copy(color = c.text),
                    cursorBrush = SolidColor(c.text),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (name.isNotBlank()) {
                            haptics.perform(HapticPattern.Create, fromUser = true)
                            onCreate(name.trim())
                            name = ""
                            onClose()
                        }
                    }),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Pill("Отмена", onClick = { name = ""; onClose() })
                Spacer(Modifier.size(8.dp))
                Pill(
                    text = "Создать",
                    onClick = {
                        if (name.isNotBlank()) {
                            haptics.perform(HapticPattern.Create, fromUser = true)
                            onCreate(name.trim())
                            name = ""
                            onClose()
                        }
                    },
                    style = PillStyle.Accent,
                )
            }
        }
    }
}

/**
 * Instant local search overlay (2026-11-26 library-review): input bar anchored above the keyboard,
 * live Room results above it (artists, albums, tracks with highlighted matches), zero AI latency.
 */
@Composable
internal fun LibrarySearchOverlay(
    open: Boolean,
    results: LocalSearchResults,
    onQuery: (String) -> Unit,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit,
    onTrack: (Track) -> Unit,
    onClose: () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val focus = remember { FocusRequester() }

    var mounted by remember { mutableStateOf(open) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            mounted = true
            visible = true
        } else if (mounted) {
            visible = false
            delay(200)
            mounted = false
        }
    }

    FullscreenOverlay(open = mounted) {
        BackHandler(enabled = open, onBack = onClose)

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.92f, stiffness = 420f)) { it / 16 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 18 },
        ) {
            LaunchedEffect(Unit) {
                delay(40)
                runCatching { focus.requestFocus() }
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .background(c.bg)
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
            ) {
            // Results list (reverseLayout so results sit cleanly near the search bar at the bottom)
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
            ) {
                val q = results.query
                val emptyAll = q.isNotEmpty() && results.artists.isEmpty() && results.albums.isEmpty() && results.tracks.isEmpty()
                if (emptyAll) {
                    item("none") {
                        Text(
                            "Ничего по запросу «$q». Поиск идёт по названиям в твоей библиотеке — без ИИ.",
                            Modifier.padding(vertical = 24.dp),
                            style = MusixTheme.text.body.copy(color = c.textSubtle),
                        )
                    }
                } else {
                    if (q.isEmpty()) {
                        item("cap_top") {
                            Text("ЧАЩЕ ВСЕГО СЛУШАЕШЬ", Modifier.padding(top = 6.dp, bottom = 2.dp), style = MusixTheme.text.cap.copy(color = c.textSubtle))
                        }
                    }
                    if (results.artists.isNotEmpty()) {
                        if (q.isNotEmpty()) {
                            item("cap_ar") {
                                Text("АРТИСТЫ", Modifier.padding(top = 8.dp, bottom = 2.dp), style = MusixTheme.text.cap.copy(color = c.textSubtle))
                            }
                        }
                        items(results.artists, key = { "ar_${it.id}" }) { ar ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                    onClose(); onArtist(ar.id)
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(Modifier.size(44.dp).clip(CircleShape)) {
                                    Cover(ar.image, ar.name, "", size = 44.dp, radius = 22.dp, shadow = false)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(highlightMatch(ar.name, q, c.text, c.accent), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontWeight = FontWeight.SemiBold, color = c.text))
                                    Text("Артист · ${ar.tracks} ${pluralRu(ar.tracks, "песня", "песни", "песен")}", maxLines = 1, style = MusixTheme.text.caption.copy(color = c.textSubtle))
                                }
                            }
                        }
                    }
                    if (results.albums.isNotEmpty()) {
                        if (q.isNotEmpty()) {
                            item("cap_al") {
                                Text("АЛЬБОМЫ", Modifier.padding(top = 8.dp, bottom = 2.dp), style = MusixTheme.text.cap.copy(color = c.textSubtle))
                            }
                        }
                        items(results.albums, key = { "al_${it.id}" }) { al ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                    onClose(); onAlbum(al.id)
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Cover(al.image, al.title, al.artist.orEmpty(), size = 44.dp, radius = 7.dp, shadow = false)
                                Column(Modifier.weight(1f)) {
                                    Text(highlightMatch(al.title, q, c.text, c.accent), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontWeight = FontWeight.SemiBold, color = c.text))
                                    Text(
                                        listOfNotNull("Альбом", al.artist, al.year?.toString()).joinToString(" · "),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MusixTheme.text.caption.copy(color = c.textSubtle),
                                    )
                                }
                            }
                        }
                    }
                    if (results.tracks.isNotEmpty()) {
                        item("cap_tr") {
                            Text("ПЕСНИ", Modifier.padding(top = 8.dp, bottom = 2.dp), style = MusixTheme.text.cap.copy(color = c.textSubtle))
                        }
                        items(results.tracks, key = { "tr_${it.id}" }) { tr ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                    haptics.perform(HapticPattern.Press, fromUser = true)
                                    onTrack(tr)
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Cover(tr.coverImageId?.let { results.images[it] }, tr.album ?: tr.title, tr.artist, size = 44.dp, radius = 7.dp, shadow = false)
                                Column(Modifier.weight(1f)) {
                                    Text(highlightMatch(tr.title, q, c.text, c.accent), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontWeight = FontWeight.Medium, color = c.text))
                                    Text("Песня · ${tr.artist}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(color = c.textSubtle))
                                }
                            }
                        }
                    }
                }
            }

            // Input bar above keyboard
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .liquidGlass(RoundedCornerShape(999.dp), GlassTone.Deep, shadow = false)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(MusixIcons.Search, null, Modifier.size(18.dp), tint = c.textSubtle)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (results.query.isEmpty()) {
                            Text("Альбом, артист или песня", style = MusixTheme.text.body.copy(color = c.textSubtle), maxLines = 1)
                        }
                        BasicTextField(
                            value = results.query,
                            onValueChange = onQuery,
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            singleLine = true,
                            textStyle = MusixTheme.text.body.copy(color = c.text),
                            cursorBrush = SolidColor(c.text),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                results.artists.firstOrNull()?.let { onClose(); onArtist(it.id); return@KeyboardActions }
                                results.albums.firstOrNull()?.let { onClose(); onAlbum(it.id); return@KeyboardActions }
                                results.tracks.firstOrNull()?.let { haptics.perform(HapticPattern.Press, fromUser = true); onTrack(it) }
                            }),
                        )
                    }
                    if (results.query.isNotEmpty()) {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).clickable { onQuery("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MusixIcons.Close, "Очистить", Modifier.size(16.dp), tint = c.textMuted)
                        }
                    }
                }
                RoundButton(
                    icon = MusixIcons.ChevronDown,
                    contentDescription = "Закрыть поиск",
                    onClick = onClose,
                )
            }
        }
        }
    }
}

private fun highlightMatch(text: String, query: String, normal: Color, accent: Color) = buildAnnotatedString {
    if (query.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    val idx = text.lowercase().indexOf(query.lowercase())
    if (idx < 0) {
        append(text)
    } else {
        append(text.substring(0, idx))
        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
            append(text.substring(idx, idx + query.length))
        }
        append(text.substring(idx + query.length))
    }
}
