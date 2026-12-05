package ru.musixai.app.feature.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import ru.musixai.app.core.data.AsxEntity
import ru.musixai.app.core.model.Track
import ru.musixai.app.core.data.AsxAnswer
import ru.musixai.app.core.data.AsxChoice
import ru.musixai.app.core.data.AsxOptions
import ru.musixai.app.core.data.AsxPlaylist
import ru.musixai.app.core.data.AsxSearch
import ru.musixai.app.core.data.AsxTrack
import ru.musixai.app.core.data.AsxWho
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.MosaicCover
import ru.musixai.app.core.designsystem.content.StreamText
import ru.musixai.app.core.designsystem.content.TrackRow
import ru.musixai.app.core.designsystem.control.GlassPlayButton
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.control.PillStyle
import ru.musixai.app.core.designsystem.control.TextLink
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.popIn
import ru.musixai.app.core.designsystem.motion.Entry
import ru.musixai.app.core.designsystem.motion.rememberEntry
import ru.musixai.app.core.designsystem.motion.rise
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.LocalToasts
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text

/**
 * Renders one turn of the conversation thread:
 * - Streaming draft while the answer is still arriving (via [StreamText])
 * - Playlist result (MosaicCover + GlassPlayButton + Shuffle + Save + shared TrackRows)
 * - Sound search (`audio_search`: GlassPlayButton + Shuffle + TrackRows with reasons)
 * - Lyrics search (`lyrics_search`: hero cover + highlighted lyric quote + actions + more matches)
 * - General answer (subject header + StreamText + collapsible sources + related tracks + «Копнуть глубже»)
 * - Clarify (liquid glass capsules) & Disambiguate (candidate rail)
 */
@Composable
internal fun AssistantTurnView(
    entry: ThreadTurn,
    playingTrackId: String?,
    isPlaying: Boolean,
    queuedOrder: Map<String, Int>,
    skipReveal: Int,
    glassSource: LayerBackdrop?,
    waitingOrbState: DotOrbState? = null,
    waitingOrbColor: Color = orbColorFor(DotOrbState.Working),
    waitingStage: String = "",
    onSettled: (Boolean) -> Unit,
    onPlay: (List<AsxTrack>, Int, Boolean) -> Unit,
    onToggleQueue: (AsxTrack) -> Unit,
    onSavePlaylist: (Long) -> Unit,
    onAsk: (String, AsxOptions) -> Unit,
    hidePromptHeading: Boolean = false,
    onArtistId: (String) -> Unit,
    onArtistSlug: (String) -> Unit,
    onAlbumId: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
) {
    val c = MusixTheme.colors
    val intentAccent = orbColorFor(orbStateForIntent(entry.intent))
    val turn = entry.turn
    val streaming = turn == null && !entry.failed

    Column(Modifier.fillMaxWidth()) {
        if (!hidePromptHeading) {
            // The listener's question as the chapter heading
            Text(
                entry.query,
                style = MusixTheme.text.heading.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.28.em, letterSpacing = (-0.015).em, color = c.text),
            )
            Spacer(Modifier.height(14.dp))
        }

        // Live streaming text while the model writes before the final turn lands
        if (streaming && !entry.stream.isNullOrBlank()) {
            StreamText(
                text = entry.stream,
                style = MusixTheme.text.reading.copy(fontSize = 15.5.sp, lineHeight = 1.62.em, color = c.text),
                live = true,
                streaming = true,
                accent = intentAccent,
                skip = skipReveal,
                onSettled = onSettled,
            )
            return@Column
        }

        // Animated thinking orb while waiting for the first token / fast-path result
        if (streaming && waitingOrbState != null) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                DotOrb(waitingOrbState, waitingOrbColor, size = 128.dp, hero = true)
                if (waitingStage.isNotBlank()) {
                    Text(
                        waitingStage,
                        style = MusixTheme.text.body.copy(fontSize = 14.5.sp, color = c.textMuted),
                    )
                }
            }
            return@Column
        }

        if (entry.failed) {
            Text(
                "Не удалось получить ответ. Проверь связь и попробуй спросить иначе.",
                style = MusixTheme.text.reading.copy(fontSize = 15.sp, lineHeight = 1.55.em, color = c.textMuted),
            )
            return@Column
        }

        if (turn == null) return@Column

        if (turn.empty) {
            Text(
                turn.search?.message?.takeIf { it.isNotBlank() } ?: "Ничего не нашлось — попробуй переформулировать.",
                style = MusixTheme.text.reading.copy(fontSize = 15.sp, lineHeight = 1.55.em, color = c.textMuted),
            )
            return@Column
        }

        if (turn.clarify.isNotEmpty()) {
            ClarifyBlock(turn.clarify, glassSource) { choice ->
                onAsk(entry.query, AsxOptions(intent = choice.intent))
            }
        }
        if (turn.disambiguate.isNotEmpty()) {
            DisambiguateRail(turn.disambiguate) { who ->
                onAsk(
                    entry.query,
                    AsxOptions(
                        intent = "general",
                        subjectTrackId = who.trackId,
                        subjectArtistSlug = who.artistSlug,
                    ),
                )
            }
        }
        turn.playlist?.let { pl ->
            PlaylistAnswer(
                playlist = pl,
                saved = entry.savedPlaylistId != null,
                saving = entry.savingPlaylist,
                playingTrackId = playingTrackId,
                isPlaying = isPlaying,
                queuedOrder = queuedOrder,
                accent = intentAccent,
                glassSource = glassSource,
                onPlay = { idx, shuffle -> onPlay(pl.tracks, idx, shuffle) },
                onToggleQueue = onToggleQueue,
                onSave = { onSavePlaylist(entry.id) },
            )
        }
        turn.search?.let { s ->
            if (turn.intent == "audio_search" || s.best?.matchedOn == "audio") {
                SoundSearchAnswer(
                    search = s,
                    live = entry.live,
                    skipReveal = skipReveal,
                    playingTrackId = playingTrackId,
                    isPlaying = isPlaying,
                    queuedOrder = queuedOrder,
                    accent = intentAccent,
                    glassSource = glassSource,
                    onPlay = onPlay,
                    onToggleQueue = onToggleQueue,
                )
            } else {
                LyricsSearchAnswer(
                    search = s,
                    query = entry.query,
                    playingTrackId = playingTrackId,
                    isPlaying = isPlaying,
                    queuedOrder = queuedOrder,
                    accent = intentAccent,
                    glassSource = glassSource,
                    onPlay = onPlay,
                    onToggleQueue = onToggleQueue,
                    onArtistId = onArtistId,
                )
            }
        }
        turn.answer?.let { a ->
            GeneralAnswer(
                answer = a,
                query = entry.query,
                contextId = turn.contextId,
                live = entry.live,
                skipReveal = skipReveal,
                playingTrackId = playingTrackId,
                isPlaying = isPlaying,
                queuedOrder = queuedOrder,
                accent = intentAccent,
                onSettled = onSettled,
                onPlayRelated = { idx -> onPlay(a.related, idx, false) },
                onToggleQueue = onToggleQueue,
                onAsk = onAsk,
                onArtistId = onArtistId,
                onArtistSlug = onArtistSlug,
                onAlbumId = onAlbumId,
                onPlayTrack = onPlayTrack,
            )
        }
    }
}

/* ==================== 1 · Playlist ==================== */

@Composable
private fun PlaylistAnswer(
    playlist: AsxPlaylist,
    saved: Boolean,
    saving: Boolean,
    playingTrackId: String?,
    isPlaying: Boolean,
    queuedOrder: Map<String, Int>,
    accent: Color,
    glassSource: LayerBackdrop?,
    onPlay: (Int, Boolean) -> Unit,
    onToggleQueue: (AsxTrack) -> Unit,
    onSave: () -> Unit,
) {
    val c = MusixTheme.colors
    val haptics = LocalMusixHaptics.current
    val toasts = LocalToasts.current
    val tracks = playlist.tracks
    val totalMs = remember(tracks) { tracks.sumOf { it.track?.durationMs ?: 210_000L } }
    val covers = remember(tracks) { tracks.mapNotNull { it.cover }.distinctBy { it.id }.take(4) }
    val listPlaying = isPlaying && tracks.any { it.id != null && it.id == playingTrackId }

    val entry = rememberEntry(playlist)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.rise(delayMs = 0, distance = 16.dp, scaleFrom = 0.92f, durationMs = 500, entry = entry)) {
                MosaicCover(covers, size = 96.dp, radius = 12.dp, develop = true)
            }
            Column(Modifier.weight(1f).rise(delayMs = 65, distance = 14.dp, durationMs = 460, entry = entry)) {
                Text(
                    playlist.title?.takeIf { it.isNotBlank() } ?: "Подборка",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.heading.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 1.15.em, letterSpacing = (-0.025).em, color = c.text),
                )
                Text(
                    "${tracks.size} ${ruSongs(tracks.size)} · ${fmtMinutes(totalMs)}",
                    Modifier.padding(top = 5.dp),
                    style = MusixTheme.text.number.copy(fontSize = 13.sp, color = c.textSubtle),
                )
            }
        }

        // Actions: liquid glass Play + Shuffle + Save
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 10.dp)
                .rise(delayMs = 120, distance = 12.dp, scaleFrom = 0.97f, durationMs = 430, entry = entry),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassPlayButton(
                playing = listPlaying,
                onClick = { if (tracks.isNotEmpty()) onPlay(0, false) },
                source = glassSource,
                size = 44.dp,
                label = if (listPlaying) "Пауза" else "Слушать",
                onArt = false,
            )
            Box(
                Modifier
                    .size(44.dp)
                    .pressable(role = Press.Icon, haptic = HapticCue.Press) { if (tracks.isNotEmpty()) onPlay(0, true) }
                    .liquidGlass(CircleShape, GlassTone.Chip, shadow = false, source = glassSource, onArt = false),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MusixIcons.Shuffle, "Перемешать", Modifier.size(19.dp), tint = glassInk(onArt = false))
            }
            Spacer(Modifier.weight(1f))
            Pill(
                text = when {
                    saved -> "Сохранено"
                    saving -> "Сохраняю…"
                    else -> "Сохранить"
                },
                onClick = if (!saved && !saving) {
                    {
                        haptics.perform(HapticPattern.Create, fromUser = true)
                        onSave()
                        toasts?.show("Подборка сохранена в библиотеке")
                    }
                } else null,
                style = PillStyle.Soft,
                leading = {
                    Icon(
                        if (saved) MusixIcons.Check else MusixIcons.Plus,
                        null,
                        Modifier.size(16.dp).popIn(saved),
                        tint = if (saved) Color(0xFF5EE6A8) else c.text,
                    )
                },
            )
        }

        TrackListBlock(tracks, playingTrackId, isPlaying, queuedOrder, accent, entry = entry, baseDelayMs = 165, onPlay = { onPlay(it, false) }, onToggleQueue = onToggleQueue)
    }
}

/* ==================== 2 · Audio / Sound Search ==================== */

@Composable
private fun SoundSearchAnswer(
    search: AsxSearch,
    live: Boolean,
    skipReveal: Int,
    playingTrackId: String?,
    isPlaying: Boolean,
    queuedOrder: Map<String, Int>,
    accent: Color,
    glassSource: LayerBackdrop?,
    onPlay: (List<AsxTrack>, Int, Boolean) -> Unit,
    onToggleQueue: (AsxTrack) -> Unit,
) {
    val c = MusixTheme.colors
    val all = remember(search) {
        val seen = HashSet<String>()
        buildList {
            search.best?.track?.let { t -> val tid = t.id; if (tid == null || seen.add(tid)) add(t) }
            for (h in search.hits) { val tid = h.track.id; if (tid == null || seen.add(tid)) add(h.track) }
        }
    }
    val listPlaying = isPlaying && all.any { it.id != null && it.id == playingTrackId }

    val entry = rememberEntry(search)
    Column(Modifier.fillMaxWidth()) {
        search.message?.takeIf { it.isNotBlank() }?.let { msg ->
            StreamText(
                text = msg,
                style = MusixTheme.text.reading.copy(fontSize = 15.sp, lineHeight = 1.55.em, color = c.text),
                live = live,
                accent = accent,
                skip = skipReveal,
                modifier = Modifier.padding(bottom = 14.dp),
            )
        }

        if (all.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassPlayButton(
                    playing = listPlaying,
                    onClick = { onPlay(all, 0, false) },
                    source = glassSource,
                    size = 44.dp,
                    label = if (listPlaying) "Пауза" else "Слушать всё",
                    onArt = false,
                )
                Box(
                    Modifier
                        .size(44.dp)
                        .pressable(role = Press.Icon, haptic = HapticCue.Press) { onPlay(all, 0, true) }
                        .liquidGlass(CircleShape, GlassTone.Chip, shadow = false, source = glassSource, onArt = false),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MusixIcons.Shuffle, "Перемешать", Modifier.size(19.dp), tint = glassInk(onArt = false))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${all.size} ${ruSongs(all.size)}",
                    style = MusixTheme.text.number.copy(fontSize = 13.sp, color = c.textSubtle),
                )
            }
            TrackListBlock(all, playingTrackId, isPlaying, queuedOrder, accent, entry = entry, baseDelayMs = 115, onPlay = { onPlay(all, it, false) }, onToggleQueue = onToggleQueue)
        }
    }
}

/* ==================== 3 · Lyrics Search ==================== */

@Composable
private fun LyricsSearchAnswer(
    search: AsxSearch,
    query: String,
    playingTrackId: String?,
    isPlaying: Boolean,
    queuedOrder: Map<String, Int>,
    accent: Color,
    glassSource: LayerBackdrop?,
    onPlay: (List<AsxTrack>, Int, Boolean) -> Unit,
    onToggleQueue: (AsxTrack) -> Unit,
    onArtistId: (String) -> Unit,
) {
    val c = MusixTheme.colors
    val toasts = LocalToasts.current
    val best = search.best ?: search.hits.firstOrNull()
    val rest = remember(search, best) {
        val bid = best?.track?.id
        search.hits.filter { bid == null || it.track.id != bid }.map { it.track }
    }
    val all = remember(best, rest) { listOfNotNull(best?.track) + rest }

    val entry = rememberEntry(search)
    Column(Modifier.fillMaxWidth()) {
        if (best != null) {
            val tr = best.track
            val playingBest = isPlaying && tr.id != null && tr.id == playingTrackId
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.rise(delayMs = 0, distance = 16.dp, scaleFrom = 0.92f, durationMs = 500, entry = entry)) {
                    Cover(tr.cover, tr.title, tr.artist, size = 94.dp, radius = 12.dp, shadow = true, develop = true)
                }
                Column(Modifier.weight(1f).rise(delayMs = 65, distance = 14.dp, durationMs = 460, entry = entry)) {
                    Text(
                        tr.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.heading.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 1.12.em, letterSpacing = (-0.025).em, color = c.text),
                    )
                    Spacer(Modifier.height(4.dp))
                    val primaryArtist = tr.track?.artists?.firstOrNull()
                    if (primaryArtist != null) {
                        TextLink(
                            text = tr.artist,
                            onClick = { onArtistId(primaryArtist.id) },
                            style = MusixTheme.text.body.copy(fontSize = 14.sp),
                            color = c.textMuted,
                            primary = true,
                        )
                    } else {
                        Text(tr.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 14.sp, color = c.textMuted))
                    }
                    val meta = listOfNotNull(tr.track?.album?.takeIf { it.isNotBlank() }, tr.track?.year?.toString()).joinToString(", ")
                    if (meta.isNotEmpty()) {
                        Text(meta, Modifier.padding(top = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 12.5.sp, color = c.textSubtle))
                    }
                }
            }

            // Highlighted matched lyric line
            val line = remember(best, query) { best.matchedLine?.takeIf { it.isNotBlank() } ?: best.lyrics?.let { findMatchingLine(it, query) } }
            if (line != null) {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(2.5.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(accent))
                    Column(Modifier.padding(start = 14.dp, top = 1.dp, bottom = 2.dp)) {
                        Text("Строчка из текста", style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = c.textSubtle))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            buildAnnotatedString {
                                append("«")
                                withStyle(SpanStyle(background = accent.copy(alpha = 0.22f))) { append(line) }
                                append("»")
                            },
                            style = MusixTheme.text.reading.copy(fontSize = 16.5.sp, fontStyle = FontStyle.Italic, lineHeight = 1.45.em, color = c.text),
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassPlayButton(
                    playing = playingBest,
                    onClick = { onPlay(all, 0, false) },
                    source = glassSource,
                    size = 44.dp,
                    label = if (playingBest) "Пауза" else "Слушать",
                    onArt = false,
                )
                if (tr.id != null) {
                    val queued = (queuedOrder[tr.id] ?: 0) > 0
                    Pill(
                        text = if (queued) "Будет следующей" else "Следующей",
                        onClick = {
                            onToggleQueue(tr)
                            if (!queued) toasts?.show("Следующей: «${tr.title}»")
                        },
                        style = PillStyle.Soft,
                        leading = {
                            Icon(
                                if (queued) MusixIcons.Check else MusixIcons.QueueNext,
                                null,
                                Modifier.size(16.dp).popIn(queued),
                                tint = if (queued) Color(0xFF5EE6A8) else c.text,
                            )
                        },
                    )
                }
            }
        }

        if (rest.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
            Text("Ещё совпадения", Modifier.padding(bottom = 6.dp), style = MusixTheme.text.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.textSubtle))
            TrackListBlock(rest, playingTrackId, isPlaying, queuedOrder, accent, onPlay = { idx -> onPlay(all, idx + 1, false) }, onToggleQueue = onToggleQueue)
        }
    }
}

/* ==================== 4 · General Answer / Story / Sample ==================== */

@Composable
private fun GeneralAnswer(
    answer: AsxAnswer,
    query: String,
    contextId: String?,
    live: Boolean,
    skipReveal: Int,
    playingTrackId: String?,
    isPlaying: Boolean,
    queuedOrder: Map<String, Int>,
    accent: Color,
    onSettled: (Boolean) -> Unit,
    onPlayRelated: (Int) -> Unit,
    onToggleQueue: (AsxTrack) -> Unit,
    onAsk: (String, AsxOptions) -> Unit,
    onArtistId: (String) -> Unit,
    onArtistSlug: (String) -> Unit,
    onAlbumId: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
) {
    val c = MusixTheme.colors
    val uriHandler = LocalUriHandler.current
    var showSources by remember(answer) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        // Optional subject header (artist or song)
        answer.subject?.let { sub ->
            val subTitle = sub.title
            val subSlug = sub.artistSlug
            if (!subTitle.isNullOrBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .then(
                            if (sub.kind == "artist" && subSlug != null) Modifier.pressable(role = Press.Row) { onArtistSlug(subSlug) }
                            else Modifier
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Cover(sub.image, subTitle, sub.subtitle.orEmpty(), size = 64.dp, radius = 14.dp, shadow = true, develop = true)
                    Column(Modifier.weight(1f)) {
                        if (sub.kind == "artist" && subSlug != null) {
                            TextLink(
                                text = subTitle,
                                onClick = { onArtistSlug(subSlug) },
                                style = MusixTheme.text.heading.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
                                color = c.text,
                                primary = true,
                            )
                        } else {
                            Text(
                                subTitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MusixTheme.text.heading.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em, color = c.text),
                            )
                        }
                        sub.subtitle?.takeIf { it.isNotBlank() }?.let { st ->
                            Text(st, Modifier.padding(top = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textSubtle))
                        }
                    }
                }
            }
        }

        // Smooth blur-reveal streaming text, seamlessly upgrading to clickable entity links once settled
        val haptics = LocalMusixHaptics.current
        val openEntity: (AsxEntity) -> Unit = remember(onArtistId, onArtistSlug, onAlbumId, onPlayTrack) {
            { entity ->
                haptics.perform(HapticPattern.Press, fromUser = true)
                when (entity.kind) {
                    "artist" -> {
                        val slug = entity.slug
                        if (entity.id.contains("-")) onArtistId(entity.id)
                        else if (!slug.isNullOrBlank()) onArtistSlug(slug)
                        else onArtistId(entity.id)
                    }
                    "album" -> onAlbumId(entity.id)
                    "song" -> entity.track?.let(onPlayTrack)
                }
            }
        }
        val cleanText = remember(answer.text) { answer.text.replace(Regex("""\s*\[\d+(?:\s*,\s*\d+)*]"""), "") }
        var textSettled by remember(answer) { mutableStateOf(!live) }
        val textStyle = MusixTheme.text.reading.copy(fontSize = 15.5.sp, lineHeight = 1.62.em, color = c.text)

        if (textSettled && answer.entities.isNotEmpty()) {
            EntityLinkedProse(
                text = cleanText,
                entities = answer.entities,
                style = textStyle,
                accent = accent,
                onEntityClick = openEntity,
            )
        } else {
            StreamText(
                text = cleanText,
                style = textStyle,
                live = live,
                streaming = false,
                accent = accent,
                skip = skipReveal,
                onSettled = { s ->
                    if (s) textSettled = true
                    onSettled(s)
                },
            )
        }

        // Native interactive entity chips (artists, albums, songs in listener's library)
        if (answer.entities.isNotEmpty()) {
            EntityChipRail(
                entities = answer.entities,
                accent = accent,
                onEntityClick = openEntity,
                modifier = Modifier.padding(top = 14.dp),
            )
        }

        // Optional compact sources toggle + web search fallback
        val usedSources = remember(answer.evidence) { answer.evidence.filter { !it.url.isNullOrBlank() || it.text.isNotBlank() } }
        val offerWeb = answer.grounded == false && query.isNotBlank()
        if (usedSources.isNotEmpty() || offerWeb) {
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (usedSources.isNotEmpty()) {
                    Pill(
                        text = if (showSources) "Скрыть источники" else "Источники · ${usedSources.size}",
                        onClick = { showSources = !showSources },
                        style = PillStyle.Soft,
                    )
                }
                if (offerWeb) {
                    Pill(
                        text = "Поискать в сети",
                        onClick = {
                            onAsk(
                                query,
                                AsxOptions(
                                    intent = "general",
                                    allowWeb = true,
                                    focusKind = answer.focusKind,
                                    focusFact = answer.focusFact,
                                    subjectTrackId = answer.subject?.trackId,
                                    subjectArtistSlug = answer.subject?.takeIf { it.trackId == null }?.artistSlug,
                                ),
                            )
                        },
                        style = PillStyle.Outline,
                    )
                }
            }
            AnimatedVisibility(showSources, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    usedSources.take(5).forEach { ev ->
                        val evUrl = ev.url
                        val host = evUrl?.let { runCatching { java.net.URI(it).host?.removePrefix("www.") }.getOrNull() }
                        val label = host ?: ev.source ?: "Источник ${ev.n}"
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.plate)
                                .then(if (evUrl != null) Modifier.pressable(role = Press.Row) { runCatching { uriHandler.openUri(evUrl) } } else Modifier)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("${ev.n}", style = MusixTheme.text.number.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent))
                            Column(Modifier.weight(1f)) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.label.copy(fontSize = 13.sp, color = c.text))
                                if (ev.text.isNotBlank()) {
                                    Text(ev.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = c.textSubtle))
                                }
                            }
                            if (evUrl != null) Icon(MusixIcons.ChevronRight, null, Modifier.size(14.dp), tint = c.textSubtle)
                        }
                    }
                }
            }
        }

        // Related tracks from user's library
        if (answer.related.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("Есть у тебя", Modifier.padding(bottom = 6.dp), style = MusixTheme.text.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.textSubtle))
            TrackListBlock(answer.related, playingTrackId, isPlaying, queuedOrder, accent, onPlay = onPlayRelated, onToggleQueue = onToggleQueue)
        }

        // «Копнуть глубже»: follow-ups so the listener can keep reading & exploring
        val artistName = answer.subject?.takeIf { it.kind == "artist" }?.title
        val hooks = remember(answer.followUps, artistName) {
            buildList<Pair<DotOrbState, Pair<String, AsxOptions>>> {
                for (q in answer.followUps.take(3)) {
                    add(
                        DotOrbState.Searching to (q to AsxOptions(
                            intent = "general",
                            contextId = contextId,
                            subjectTrackId = answer.subject?.trackId,
                            subjectArtistSlug = answer.subject?.takeIf { it.trackId == null }?.artistSlug,
                        )),
                    )
                }
                if (!artistName.isNullOrBlank() && size < 3) {
                    add(DotOrbState.Weaving to ("Собери лучшее $artistName" to AsxOptions(intent = "playlist")))
                }
            }
        }
        if (hooks.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
            Text("Копнуть глубже", Modifier.padding(bottom = 4.dp), style = MusixTheme.text.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.textSubtle))
            val hair = c.border
            Column {
                hooks.forEachIndexed { idx, (orbSt, pair) ->
                    val (q, opts) = pair
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .pressable(role = Press.Row, haptic = HapticCue.Press) { onAsk(q, opts) }
                            .drawBehind {
                                if (idx > 0) drawLine(hair, Offset(46.dp.toPx(), 0f), Offset(size.width, 0f), 1.dp.toPx())
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.plate),
                            contentAlignment = Alignment.Center,
                        ) {
                            DotOrb(orbSt, orbColorFor(orbSt), size = 20.dp, paused = true)
                        }
                        Text(q, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 1.3.em, color = c.text))
                        Icon(MusixIcons.ChevronRight, null, Modifier.size(16.dp), tint = c.textSubtle)
                    }
                }
            }
        }
    }
}

/* ==================== Shared TrackList, Clarify, Disambiguate ==================== */

@Composable
private fun TrackListBlock(
    tracks: List<AsxTrack>,
    playingTrackId: String?,
    isPlaying: Boolean,
    queuedOrder: Map<String, Int>,
    accent: Color,
    entry: Entry? = null,
    baseDelayMs: Int = 0,
    onPlay: (Int) -> Unit,
    onToggleQueue: (AsxTrack) -> Unit,
) {
    val toasts = LocalToasts.current
    Column(Modifier.fillMaxWidth()) {
        tracks.forEachIndexed { i, t ->
            val now = t.id != null && t.id == playingTrackId
            val qPos = t.id?.let { queuedOrder[it] } ?: 0
            val dur = t.track?.durationMs?.takeIf { it > 0 }?.let(::fmtDuration).orEmpty()
            val sub = if (!t.reason.isNullOrBlank()) "${t.artist} · ${t.reason}" else t.artist
            val rowMod = if (entry != null) {
                Modifier.rise(
                    delayMs = baseDelayMs + minOf(i, 10) * 38,
                    distance = 14.dp,
                    scaleFrom = 0.97f,
                    durationMs = 440,
                    entry = entry,
                )
            } else Modifier
            Box(rowMod) {
            TrackRow(
                title = t.title,
                number = "${i + 1}",
                duration = dur,
                onClick = { onPlay(i) },
                sub = sub,
                now = now,
                playing = isPlaying,
                queued = qPos,
                onQueue = if (t.id != null) {
                    {
                        onToggleQueue(t)
                        if (qPos == 0) toasts?.show("Следующей: «${t.title}»")
                    }
                } else null,
                accent = accent,
                divider = i < tracks.lastIndex,
                art = { Cover(t.cover, t.title, t.artist, size = 40.dp, radius = 8.dp, shadow = false) },
            )
            }
        }
    }
}

@Composable
private fun ClarifyBlock(options: List<AsxChoice>, glassSource: LayerBackdrop?, onPick: (AsxChoice) -> Unit) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxWidth().rise(distance = 10.dp, durationMs = 380), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Не уверен, что именно нужно",
            Modifier.padding(bottom = 4.dp),
            style = MusixTheme.text.caption.copy(fontSize = 13.5.sp, color = c.textMuted),
        )
        for (o in options) {
            val st = orbStateForIntent(o.intent)
            val shape = RoundedCornerShape(22.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .pressable(role = Press.Chip, haptic = HapticCue.Press) { onPick(o) }
                    .liquidGlass(shape, GlassTone.Chip, shadow = false, source = glassSource, onArt = false)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DotOrb(st, orbColorFor(st), size = 20.dp)
                Text(o.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = glassInk(onArt = false)))
            }
        }
    }
}

@Composable
private fun DisambiguateRail(options: List<AsxWho>, onPick: (AsxWho) -> Unit) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxWidth().rise(distance = 10.dp, durationMs = 380)) {
        Text("О ком речь?", Modifier.padding(bottom = 10.dp), style = MusixTheme.text.caption.copy(fontSize = 13.5.sp, color = c.textMuted))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (o in options) {
                Row(
                    Modifier
                        .width(196.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.plate)
                        .border(0.5.dp, c.border, RoundedCornerShape(16.dp))
                        .pressable(role = Press.Card, haptic = HapticCue.Press) { onPick(o) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Cover(o.cover, o.title, o.subtitle.orEmpty(), size = 44.dp, radius = 10.dp, shadow = false)
                    Column(Modifier.weight(1f)) {
                        Text(o.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.text))
                        o.subtitle?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 12.sp, color = c.textSubtle)) }
                    }
                }
            }
        }
    }
}

/** Finds the lyric line best matching the user's query when the server did not extract `matchedLine`. */
private fun findMatchingLine(lyrics: String, query: String): String? {
    val tokens = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.toSet()
    if (tokens.isEmpty()) return null
    return lyrics.lines().map { it.trim() }
        .filter { it.length in 10..120 && !it.startsWith("[") }
        .maxByOrNull { l -> val low = l.lowercase(); tokens.count { it in low } }
        ?.takeIf { l -> val low = l.lowercase(); tokens.any { it in low } }
}


@Composable
private fun EntityLinkedProse(
    text: String,
    entities: List<AsxEntity>,
    style: androidx.compose.ui.text.TextStyle,
    accent: Color,
    onEntityClick: (AsxEntity) -> Unit,
) {
    val annotated = remember(text, entities, accent) {
        buildAnnotatedString {
            append(text)
            val occupied = BooleanArray(text.length)
            val sorted = entities
                .map { it to (it.mention.ifBlank { it.name }) }
                .filter { it.second.length >= 2 }
                .sortedByDescending { it.second.length }

            for ((entity, needle) in sorted) {
                val pattern = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(needle)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                val match = pattern.find(text) ?: continue
                val range = match.range
                if (range.any { occupied[it] }) continue
                for (i in range) occupied[i] = true
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "${entity.kind}:${entity.id}",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = accent,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                        linkInteractionListener = { onEntityClick(entity) },
                    ),
                    start = range.first,
                    end = range.last + 1,
                )
            }
        }
    }
    Text(annotated, style = style)
}

@Composable
private fun EntityChipRail(
    entities: List<AsxEntity>,
    accent: Color,
    onEntityClick: (AsxEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MusixTheme.colors
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entities, key = { "${it.kind}:${it.id}" }) { entity ->
            val isArtist = entity.kind == "artist"
            val isSong = entity.kind == "song"
            val kindLabel = when (entity.kind) {
                "album" -> "Альбом"
                "song" -> "Трек"
                else -> "Артист"
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(c.float)
                    .border(0.75.dp, c.border, RoundedCornerShape(999.dp))
                    .pressable(role = Press.Chip) { onEntityClick(entity) }
                    .padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Cover(
                    image = entity.image,
                    title = entity.name,
                    artist = entity.subtitle.orEmpty(),
                    size = 30.dp,
                    radius = if (isArtist) 15.dp else 7.dp,
                )
                Column(Modifier.widthIn(max = 170.dp)) {
                    Text(
                        entity.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.label.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.text),
                    )
                    Text(
                        entity.subtitle?.takeIf { it.isNotBlank() } ?: kindLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MusixTheme.text.caption.copy(fontSize = 11.sp, color = c.textSubtle),
                    )
                }
                Icon(
                    if (isSong) MusixIcons.Play else MusixIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(if (isSong) 13.dp else 14.dp),
                    tint = if (isSong) accent else c.textSubtle,
                )
            }
        }
    }
}
