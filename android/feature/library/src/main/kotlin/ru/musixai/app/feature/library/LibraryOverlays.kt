package ru.musixai.app.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.data.ArtistSort
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.CatalogSearchInput
import ru.musixai.app.core.designsystem.content.CatalogSearchResultsList
import ru.musixai.app.core.designsystem.content.SearchSweepLine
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
import ru.musixai.app.core.model.CatalogSearchResults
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
    stuck: Boolean = false,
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
            glass = if (stuck) GlassTone.Deep else null,
            face = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(MusixIcons.Bars, null, Modifier.size(20.dp), tint = c.text)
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
    val nameState = rememberTextFieldState()
    val focus = remember { FocusRequester() }

    LaunchedEffect(morph.progress > 0.5f) {
        if (morph.progress > 0.5f) runCatching { focus.requestFocus() }
    }

    val submit: () -> Unit = {
        val clean = nameState.text.toString().trim()
        if (clean.isNotEmpty()) {
            haptics.perform(HapticPattern.Create, fromUser = true)
            onCreate(clean)
            nameState.clearText()
            onClose()
        }
    }

    MorphMenu(
        morph = morph,
        anchor = anchor,
        onClose = { nameState.clearText(); onClose() },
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
                if (nameState.text.isEmpty()) {
                    Text("Название плейлиста", style = MusixTheme.text.body.copy(color = c.textSubtle))
                }
                BasicTextField(
                    state = nameState,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MusixTheme.text.body.copy(color = c.text),
                    cursorBrush = SolidColor(c.text),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { submit() },
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Pill("Отмена", onClick = { nameState.clearText(); onClose() })
                Spacer(Modifier.size(8.dp))
                Pill(
                    text = "Создать",
                    onClick = submit,
                    style = PillStyle.Accent,
                )
            }
        }
    }
}

/**
 * Instant local search overlay: [TextFieldState]-backed input bar anchored above the keyboard,
 * progressive shimmer & blur-to-sharp Room results above it, zero AI latency and zero cursor jump.
 */
@Composable
internal fun LibrarySearchOverlay(
    open: Boolean,
    results: CatalogSearchResults,
    onQuery: (String) -> Unit,
    onAlbum: (String) -> Unit,
    onArtist: (String) -> Unit,
    onTrack: (Track) -> Unit,
    onClose: () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val focus = remember { FocusRequester() }
    val fieldState = rememberTextFieldState()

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
            fieldState.clearText()
        }
    }

    LaunchedEffect(fieldState, open) {
        if (!open) return@LaunchedEffect
        snapshotFlow { fieldState.text.toString() }
            .distinctUntilChanged()
            .collect { onQuery(it) }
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
                CatalogSearchResultsList(
                    results = results,
                    onArtist = { id -> onClose(); onArtist(id) },
                    onAlbum = { id -> onClose(); onAlbum(id) },
                    onTrack = onTrack,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    bottomAligned = true,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                )

                SearchSweepLine(
                    loading = results.loading,
                    visible = results.loading,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .liquidGlass(RoundedCornerShape(999.dp), GlassTone.Deep, shadow = false)
                            .padding(start = 16.dp, end = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        CatalogSearchInput(
                            state = fieldState,
                            loading = results.loading,
                            focusRequester = focus,
                            onSubmit = {
                                results.artists.firstOrNull()?.let { onClose(); onArtist(it.id); return@CatalogSearchInput }
                                results.albums.firstOrNull()?.let { onClose(); onAlbum(it.id); return@CatalogSearchInput }
                                results.tracks.firstOrNull()?.let {
                                    haptics.perform(HapticCue.Press, fromUser = true)
                                    onTrack(it.track)
                                }
                            },
                        )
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
