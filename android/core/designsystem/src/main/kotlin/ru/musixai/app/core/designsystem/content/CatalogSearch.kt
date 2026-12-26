package ru.musixai.app.core.designsystem.content

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.CoverSource
import ru.musixai.app.core.designsystem.motion.FlightKey
import ru.musixai.app.core.designsystem.motion.Leave
import ru.musixai.app.core.designsystem.motion.LocalCoverFlight
import ru.musixai.app.core.designsystem.motion.TextShimmer
import ru.musixai.app.core.designsystem.motion.coverSource
import ru.musixai.app.core.designsystem.motion.flightSpot
import ru.musixai.app.core.designsystem.motion.rememberCoverSource
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import ru.musixai.app.core.model.CatalogSearchResults
import ru.musixai.app.core.model.CatalogTrackHit
import ru.musixai.app.core.model.Track

/**
 * Synchronous [TextFieldState] search input row shared by Home's morphing panel and Library's
 * keyboard-docked overlay. Holding [TextFieldState] directly eliminates the async String
 * round-trip that reset IME cursor selection to index 0 after every keystroke.
 */
@Composable
fun CatalogSearchInput(
    state: TextFieldState,
    loading: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "Альбом, артист или песня",
    focusRequester: FocusRequester? = null,
    onSubmit: (() -> Unit)? = null,
) {
    val c = MusixTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val iconTint by animateColorAsState(
        targetValue = if (loading || focused) c.accentLight else c.textSubtle,
        animationSpec = tween(200),
        label = "searchIconTint",
    )
    val hasText = state.text.isNotEmpty()

    BasicTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .testTag("catalog-search-input"),
        textStyle = MusixTheme.text.body.copy(fontSize = 15.sp, color = c.text),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = onSubmit?.let { submit -> { submit() } },
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = interaction,
        cursorBrush = SolidColor(c.accentLight),
        decorator = { inner ->
            Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(MusixIcons.Search, null, Modifier.size(18.dp), tint = iconTint)
                val placeholderAlpha by animateFloatAsState(if (hasText) 0f else 1f, tween(110), label = "placeholderAlpha")
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (placeholderAlpha > 0.01f) {
                        Text(
                            placeholder,
                            modifier = Modifier.graphicsLayer { alpha = placeholderAlpha },
                            style = MusixTheme.text.body.copy(fontSize = 15.sp, color = c.textSubtle),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                AnimatedVisibility(
                    visible = hasText,
                    enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.76f, stiffness = 460f), initialScale = 0.62f),
                    exit = fadeOut(tween(110, easing = Leave)) + scaleOut(tween(110, easing = Leave), targetScale = 0.62f),
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .pressable(role = Press.Icon) { state.clearText() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MusixIcons.Close, "Очистить", Modifier.size(16.dp), tint = c.textMuted)
                    }
                }
            }
        },
    )
}

/**
 * Luminous hairline separator that rests as a subtle border and glides an optical light sweep
 * across its width while [loading] is active. Zero recompositions; 0 frames when settled.
 */
@Composable
fun SearchSweepLine(
    loading: Boolean,
    visible: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val baseAlpha by animateFloatAsState(if (visible) 1f else 0f, tween(180), label = "lineVis")
    val glowAlpha by animateFloatAsState(if (loading && visible) 1f else 0f, tween(220), label = "lineGlow")

    val phase = if (loading && visible && !reduced) {
        val inf = rememberInfiniteTransition(label = "searchSweep")
        val p by inf.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
            label = "sweepX",
        )
        p
    } else {
        0.5f
    }

    val beamA = if (dark) Color(0xFF8A6BFF) else Color(0xFF5D3FE0)
    val beamB = if (dark) Color(0xFFFF78C8) else Color(0xFFD94DA0)

    Box(
        modifier
            .fillMaxWidth()
            .height(1.5.dp)
            .drawBehind {
                val h = 0.75.dp.toPx()
                val y = (size.height - h) * 0.5f
                if (baseAlpha > 0.005f) {
                    drawRect(
                        color = c.border.copy(alpha = c.border.alpha * baseAlpha),
                        topLeft = Offset(0f, y),
                        size = androidx.compose.ui.geometry.Size(size.width, h),
                    )
                }
                if (glowAlpha > 0.005f && size.width > 1f) {
                    val span = size.width * 0.52f
                    val center = size.width * phase
                    val brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.38f to beamA.copy(alpha = 0.72f * glowAlpha),
                        0.62f to beamB.copy(alpha = 0.85f * glowAlpha),
                        1f to Color.Transparent,
                        startX = center - span * 0.5f,
                        endX = center + span * 0.5f,
                    )
                    drawRect(
                        brush = brush,
                        topLeft = Offset(0f, 0f),
                        size = size,
                    )
                }
            },
    )
}

private enum class SearchViewPhase {
    Skeleton,
    Empty,
    Results,
}

/**
 * Progressive library search results list shared by Home (top-down inside MorphMenu) and
 * Library (bottom-aligned above the keyboard). Handles smooth transitions between initial top
 * picks, progressive shimmer skeleton, blur-to-sharp staggered results, and quiet empty state.
 */
@Composable
fun CatalogSearchResultsList(
    results: CatalogSearchResults,
    onArtist: (String) -> Unit,
    onAlbum: (String) -> Unit,
    onTrack: (Track) -> Unit,
    modifier: Modifier = Modifier,
    bottomAligned: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val haptics = LocalMusixHaptics.current
    val flight = LocalCoverFlight.current

    val hasAnyItems = results.artists.isNotEmpty() || results.albums.isNotEmpty() || results.tracks.isNotEmpty()
    val phase = when {
        !results.ready || (results.loading && !hasAnyItems) -> SearchViewPhase.Skeleton
        results.query.isNotEmpty() && !results.loading && !hasAnyItems -> SearchViewPhase.Empty
        else -> SearchViewPhase.Results
    }
    // Gentle dim while refining an already-populated result set
    val refiningAlpha by animateFloatAsState(
        targetValue = if (results.loading && phase == SearchViewPhase.Results) 0.56f else 1f,
        animationSpec = tween(150),
        label = "refiningAlpha",
    )

    AnimatedContent(
        targetState = phase,
        modifier = modifier,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(120)) togetherWith fadeOut(tween(120))
            } else {
                (fadeIn(tween(220, delayMillis = 40, easing = Arrive))) togetherWith
                    (fadeOut(tween(130, easing = Leave))) using
                    SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.94f, stiffness = 360f) }
            }
        },
        label = "catalogSearchPhase",
    ) { targetPhase ->
        when (targetPhase) {
            SearchViewPhase.Skeleton -> {
                CatalogSearchSkeleton(
                    bottomAligned = bottomAligned,
                    contentPadding = contentPadding,
                )
            }

            SearchViewPhase.Empty -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(contentPadding)
                        .padding(vertical = 14.dp),
                    contentAlignment = if (bottomAligned) Alignment.BottomStart else Alignment.CenterStart,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Ничего по запросу «${results.query}»",
                            style = MusixTheme.text.body.copy(fontWeight = FontWeight.Medium, color = c.text),
                        )
                        Text(
                            "Проверь название альбома, имя артиста или песню в библиотеке",
                            style = MusixTheme.text.caption.copy(color = c.textSubtle),
                        )
                    }
                }
            }

            SearchViewPhase.Results -> {
                val q = results.query
                val batchKey = q
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = refiningAlpha }
                        .testTag("catalog-search-results"),
                    contentPadding = contentPadding,
                    verticalArrangement = if (bottomAligned) {
                        Arrangement.spacedBy(6.dp, Alignment.Bottom)
                    } else {
                        Arrangement.spacedBy(6.dp)
                    },
                ) {
                    var staggerSlot = 0
                    if (q.isEmpty() && hasAnyItems) {
                        item(key = "cap_top") {
                            SectionCap("ЧАЩЕ ВСЕГО СЛУШАЕШЬ", first = true)
                        }
                    }
                    if (results.artists.isNotEmpty()) {
                        if (q.isNotEmpty()) {
                            item(key = "cap_ar") {
                                SectionCap("АРТИСТЫ", first = true)
                            }
                        }
                        val baseSlot = staggerSlot
                        staggerSlot += results.artists.size
                        itemsIndexed(results.artists, key = { _, ar -> "ar_${ar.id}" }) { idx, ar ->
                            ArtistHitRow(
                                artist = ar,
                                query = q,
                                modifier = Modifier.developSearchRow(
                                    key = batchKey,
                                    index = baseSlot + idx,
                                    reduced = reduced,
                                ),
                                onClick = { onArtist(ar.id) },
                            )
                        }
                    }
                    if (results.albums.isNotEmpty()) {
                        if (q.isNotEmpty()) {
                            item(key = "cap_al") {
                                SectionCap("АЛЬБОМЫ", first = results.artists.isEmpty())
                            }
                        }
                        val baseSlot = staggerSlot
                        staggerSlot += results.albums.size
                        itemsIndexed(results.albums, key = { _, al -> "al_${al.id}" }) { idx, al ->
                            AlbumHitRow(
                                album = al,
                                query = q,
                                modifier = Modifier.developSearchRow(
                                    key = batchKey,
                                    index = baseSlot + idx,
                                    reduced = reduced,
                                ),
                                onClick = { onAlbum(al.id) },
                            )
                        }
                    }
                    if (results.tracks.isNotEmpty()) {
                        item(key = "cap_tr") {
                            SectionCap("ПЕСНИ", first = results.artists.isEmpty() && results.albums.isEmpty())
                        }
                        val baseSlot = staggerSlot
                        itemsIndexed(results.tracks, key = { _, hit -> "tr_${hit.track.id}" }) { idx, hit ->
                            TrackHitRow(
                                hit = hit,
                                query = q,
                                modifier = Modifier.developSearchRow(
                                    key = batchKey,
                                    index = baseSlot + idx,
                                    reduced = reduced,
                                ),
                                onClick = { src ->
                                    haptics.perform(HapticCue.Press, fromUser = true)
                                    flight?.launch(src, 7.dp)
                                    onTrack(hit.track)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCap(title: String, first: Boolean) {
    Text(
        title,
        Modifier.padding(top = if (first) 2.dp else 8.dp, bottom = 2.dp),
        style = MusixTheme.text.cap.copy(color = MusixTheme.colors.textSubtle),
    )
}

@Composable
private fun ArtistHitRow(
    artist: ArtistCard,
    query: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = MusixTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .pressable(role = Press.Row, onClick = onClick)
            .padding(vertical = 5.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape)) {
            Cover(artist.image, artist.name, "", size = 42.dp, radius = 21.dp, shadow = false, develop = true)
        }
        Column(Modifier.weight(1f)) {
            Text(
                highlightCatalogMatch(artist.name, query, c.accentLight),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text),
            )
            Text(
                "Артист · ${artist.tracks} ${pluralSongsRu(artist.tracks)}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.caption.copy(color = c.textSubtle),
            )
        }
    }
}

@Composable
private fun AlbumHitRow(
    album: AlbumCard,
    query: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = MusixTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .pressable(role = Press.Row, onClick = onClick)
            .padding(vertical = 5.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            image = album.image,
            title = album.title,
            artist = album.artist.orEmpty(),
            modifier = Modifier.flightSpot(FlightKey.albumCover(album.id), radius = 8.dp),
            size = 42.dp,
            radius = 8.dp,
            shadow = false,
            develop = true,
        )
        Column(Modifier.weight(1f)) {
            Text(
                highlightCatalogMatch(album.title, query, c.accentLight),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text),
            )
            Text(
                listOfNotNull("Альбом", album.artist, album.year?.toString()).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.caption.copy(color = c.textSubtle),
            )
        }
    }
}

@Composable
private fun TrackHitRow(
    hit: CatalogTrackHit,
    query: String,
    modifier: Modifier,
    onClick: (CoverSource) -> Unit,
) {
    val c = MusixTheme.colors
    val tr = hit.track
    val coverSrc = rememberCoverSource()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .pressable(role = Press.Row) { onClick(coverSrc) }
            .padding(vertical = 5.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(
            image = hit.image,
            title = tr.album ?: tr.title,
            artist = tr.artist,
            modifier = Modifier.coverSource(coverSrc),
            size = 42.dp,
            radius = 7.dp,
            shadow = false,
            develop = true,
        )
        Column(Modifier.weight(1f)) {
            Text(
                highlightCatalogMatch(tr.title, query, c.accentLight),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text),
            )
            Text(
                "Песня · ${tr.artist}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.caption.copy(color = c.textSubtle),
            )
        }
    }
}

/**
 * Sculpted loading placeholder: a quiet shimmering caption and three silhouettes (artist circle,
 * album sleeve, song sleeve) so loading reads as intentional progressive development.
 */
@Composable
fun CatalogSearchSkeleton(
    bottomAligned: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    modifier: Modifier = Modifier,
) {
    val c = MusixTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .testTag("catalog-search-skeleton"),
        verticalArrangement = if (bottomAligned) {
            Arrangement.spacedBy(10.dp, Alignment.Bottom)
        } else {
            Arrangement.spacedBy(10.dp)
        },
    ) {
        TextShimmer(
            text = "ИЩЕМ В БИБЛИОТЕКЕ",
            style = MusixTheme.text.cap,
            base = c.textSubtle,
            light = c.text,
            periodMs = 1350,
        )
        val specs = listOf(
            Triple(21.dp, 0.46f, 0.28f),
            Triple(8.dp, 0.64f, 0.40f),
            Triple(7.dp, 0.54f, 0.34f),
        )
        specs.forEach { (radius, w1, w2) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Skel(Modifier.size(42.dp), radius = radius)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Skel(Modifier.fillMaxWidth(w1).height(13.dp), radius = 5.dp)
                    Skel(Modifier.fillMaxWidth(w2).height(10.dp), radius = 4.dp)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

/**
 * GPU-only staggered blur-to-sharp row development (`StreamText` & `Entrance.rise` family):
 * rises 8 dp from 0.985 scale while unblurring 4 dp -> 0 dp on API 31+, then releases the layer
 * effect completely so at rest 0 frames and 0 RenderEffects remain.
 */
private fun Modifier.developSearchRow(
    key: Any?,
    index: Int,
    reduced: Boolean,
): Modifier = composed {
    val t = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key, reduced) {
        if (reduced) {
            t.snapTo(1f)
            return@LaunchedEffect
        }
        val staggerMs = (index * 28).coerceAtMost(168)
        if (staggerMs > 0) delay(staggerMs.toLong())
        t.animateTo(1f, tween(290, easing = Arrive))
    }
    graphicsLayer {
        val k = t.value
        if (k >= 0.999f) return@graphicsLayer
        alpha = k.coerceIn(0f, 1f)
        val rem = 1f - k
        translationY = 8.dp.toPx() * rem
        val s = 0.985f + 0.015f * k
        scaleX = s
        scaleY = s
        if (Build.VERSION.SDK_INT >= 31) {
            val blurPx = 4.dp.toPx() * rem
            renderEffect = if (blurPx > 0.35f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
        }
    }
}

fun highlightCatalogMatch(text: String, query: String, accent: Color) = buildAnnotatedString {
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

private fun pluralSongsRu(n: Int): String {
    val m100 = kotlin.math.abs(n) % 100
    val m10 = m100 % 10
    return when {
        m100 in 11..19 -> "песен"
        m10 == 1 -> "песня"
        m10 in 2..4 -> "песни"
        else -> "песен"
    }
}
