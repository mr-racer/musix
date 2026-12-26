package ru.musixai.app.feature.assistant

import androidx.compose.ui.graphics.Color
import ru.musixai.app.core.data.AsxHint
import ru.musixai.app.core.data.AsxHome
import ru.musixai.app.core.data.AsxHomeCard
import ru.musixai.app.core.data.AsxOptions
import ru.musixai.app.core.data.AsxSampleHook
import ru.musixai.app.core.data.AsxTurn
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.surface.BorderBeamPalette
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Weather
import java.util.Calendar

/** Explicit query modes offered above the keyboard: choosing one immediately shapes the orb
 *  and passes [intent] to the server so the planner skips guessing. */
enum class AssistantMode(
    val label: String,
    val intent: String,
    val orbState: DotOrbState,
    val beam: BorderBeamPalette,
    val placeholder: String,
) {
    Lyrics("По строчке", "lyrics_search", DotOrbState.Composing, BorderBeamPalette.Ocean, "Строчка, которую помнишь…"),
    Sound("По звуку", "audio_search", DotOrbState.Listening, BorderBeamPalette.Candy, "Настроение или как звучит…"),
    Playlist("Подборка", "playlist", DotOrbState.Weaving, BorderBeamPalette.Sunset, "Артист, жанр или повод…"),
    Ask("Узнать", "general", DotOrbState.Searching, BorderBeamPalette.Ice, "Вопрос об артисте или песне…"),
}

/** Semantic dot colour per orb state (strictly dot tint, no backing halo). */
internal fun orbColorFor(state: DotOrbState): Color = when (state) {
    DotOrbState.Breathing -> Color(0xFFA99BFF)
    DotOrbState.Working -> Color(0xFFA99BFF)
    DotOrbState.Shaping -> Color(0xFFE7A8FF)
    DotOrbState.Composing -> Color(0xFF6F95FF)
    DotOrbState.Listening -> Color(0xFFC3A2FF)
    DotOrbState.Weaving -> Color(0xFFFFB35C)
    DotOrbState.Searching -> Color(0xFF3EC9D6)
    DotOrbState.Connecting -> Color(0xFF5EE6C8)
    DotOrbState.Solving -> Color(0xFFFF8FB8)
}

internal fun orbStateForIntent(intent: String?): DotOrbState = when (intent) {
    "lyrics_search" -> DotOrbState.Composing
    "audio_search" -> DotOrbState.Listening
    "playlist" -> DotOrbState.Weaving
    "general" -> DotOrbState.Searching
    else -> DotOrbState.Working
}

internal fun beamPaletteFor(state: DotOrbState): BorderBeamPalette = when (state) {
    DotOrbState.Composing -> BorderBeamPalette.Ocean
    DotOrbState.Listening, DotOrbState.Shaping -> BorderBeamPalette.Candy
    DotOrbState.Weaving, DotOrbState.Solving -> BorderBeamPalette.Sunset
    DotOrbState.Searching -> BorderBeamPalette.Ice
    DotOrbState.Connecting -> BorderBeamPalette.Forest
    DotOrbState.Working, DotOrbState.Breathing -> BorderBeamPalette.Colorful
}

internal fun intentLabel(intent: String?, fastKind: String? = null): String = when {
    fastKind == "producer" || fastKind == "guest" -> "Связи"
    intent == "lyrics_search" -> "По строчке"
    intent == "audio_search" -> "По звуку"
    intent == "playlist" -> "Подборка"
    else -> "Ответ"
}

/** Active/recent playing song metadata used for contextual quick tiles and orb rest tint. */
data class ActiveSongInfo(
    val trackId: String,
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val producer: String? = null,
    val hasSamples: Boolean = false,
    val accentDark: Color? = null,
    val accentLight: Color? = null,
)

/** Action triggered by a quick tile or greeting phrase. */
sealed interface QuickAction {
    data class Ask(val query: String, val opts: AsxOptions, val orbState: DotOrbState) : QuickAction
    data class FocusMode(val mode: AssistantMode) : QuickAction
}

data class QuickPhrase(
    val label: String,
    val orbState: DotOrbState,
    val action: QuickAction.Ask,
)

data class GreetingData(
    val prefix: String,
    val phrases: List<QuickPhrase>,
)

data class QuickTile(
    val title: String,
    val subtitle: String,
    val orbState: DotOrbState,
    val action: QuickAction,
)

/** Five curated, visually distinct card types for the swipeable deck. */
sealed interface DeckCard {
    val id: String
    val kicker: String
    val ask: String
    val orbState: DotOrbState
    val opts: AsxOptions

    data class NameOrigin(
        override val id: String,
        override val kicker: String,
        val artistName: String,
        val question: String,
        val image: Image?,
        override val ask: String,
        override val opts: AsxOptions,
    ) : DeckCard {
        override val orbState: DotOrbState get() = DotOrbState.Searching
    }

    data class Anniversary(
        override val id: String,
        override val kicker: String,
        val albumTitle: String,
        val artist: String?,
        val years: Int,
        val releaseYear: Int?,
        val image: Image?,
        override val ask: String,
        override val opts: AsxOptions,
    ) : DeckCard {
        override val orbState: DotOrbState get() = DotOrbState.Searching
    }

    data class Guest(
        override val id: String,
        override val kicker: String,
        val name: String,
        val line: String,
        val trackCount: Int?,
        val image: Image?,
        val covers: List<Image>,
        override val ask: String,
        override val opts: AsxOptions,
    ) : DeckCard {
        override val orbState: DotOrbState get() = DotOrbState.Connecting
    }

    data class LyricHook(
        override val id: String,
        override val kicker: String,
        val line: String,
        override val ask: String,
        override val opts: AsxOptions,
    ) : DeckCard {
        override val orbState: DotOrbState get() = DotOrbState.Composing
    }

    data class SampleLink(
        override val id: String,
        override val kicker: String,
        val headline: String,
        val subline: String?,
        val badge: String?,
        val srcTitle: String?,
        val srcArtist: String?,
        val srcCover: Image?,
        val dstTitle: String?,
        val dstArtist: String?,
        val dstCover: Image?,
        override val ask: String,
        override val opts: AsxOptions,
    ) : DeckCard {
        override val orbState: DotOrbState get() = DotOrbState.Connecting
    }
}

/** One completed or in-progress turn in the conversation thread. */
data class ThreadTurn(
    val id: Long,
    val query: String,
    val intent: String?,
    val fastKind: String? = null,
    val turn: AsxTurn? = null,
    val stream: String? = null,
    val elapsedMs: Long = 0L,
    val savedPlaylistId: String? = null,
    val savingPlaylist: Boolean = false,
    val failed: Boolean = false,
    val live: Boolean = true,
)

/** A saved past turn in this session (reopens instantly without hitting the server). */
data class SessionPast(
    val id: Long,
    val query: String,
    val intent: String?,
    val fastKind: String?,
    val turn: AsxTurn,
    val elapsedMs: Long,
    val atMs: Long,
    val savedPlaylistId: String? = null,
)

internal fun buildGreeting(
    dayOfWeek: Int,
    hour: Int,
    weather: Weather?,
    home: AsxHome,
    topArtistFallback: String? = null,
): GreetingData {
    val day = when (dayOfWeek) {
        Calendar.MONDAY -> "Понедельник"
        Calendar.TUESDAY -> "Вторник"
        Calendar.WEDNESDAY -> "Среда"
        Calendar.THURSDAY -> "Четверг"
        Calendar.FRIDAY -> "Пятница"
        Calendar.SATURDAY -> "Суббота"
        else -> "Воскресенье"
    }
    val part = when (hour) {
        in 5..10 -> "утро"
        in 11..16 -> "середина дня"
        in 17..22 -> "вечер"
        else -> "поздний вечер"
    }
    val moodPhrase = when (hour) {
        in 5..10 -> QuickPhrase(
            "Бодрое на утро",
            DotOrbState.Listening,
            QuickAction.Ask("Что-нибудь бодрое для утра", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        )
        in 11..16 -> QuickPhrase(
            "Что-то лёгкое на день",
            DotOrbState.Listening,
            QuickAction.Ask("Ровное и лёгкое для дня", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        )
        in 17..22 -> QuickPhrase(
            "Спокойное на вечер",
            DotOrbState.Listening,
            QuickAction.Ask("Что-нибудь спокойное на вечер", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        )
        else -> QuickPhrase(
            "Тихое и ночное",
            DotOrbState.Listening,
            QuickAction.Ask("Тихое и ночное", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        )
    }
    val weatherPhrase = when (weather?.kind?.lowercase()) {
        "snow" -> QuickPhrase(
            "Под снег за окном",
            DotOrbState.Listening,
            QuickAction.Ask("Что-нибудь атмосферное под снег за окном", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        )
        "rain" -> QuickPhrase(
            "Под дождь за окном",
            DotOrbState.Listening,
            QuickAction.Ask("Что-нибудь уютное под дождь", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        )
        "clear" -> if (hour in 7..18) QuickPhrase(
            "Светлое под солнце",
            DotOrbState.Listening,
            QuickAction.Ask("Что-нибудь светлое и солнечное", AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        ) else null
        else -> null
    }
    val hitsOrbit = home.orbit.firstOrNull { it.hint?.kind == "hits" }
    val hitsPhrase = when {
        hitsOrbit != null -> QuickPhrase(
            hitsOrbit.q.trim().replaceFirstChar { it.uppercase() },
            DotOrbState.Weaving,
            QuickAction.Ask(hitsOrbit.q, AsxOptions(intent = "playlist", hint = hitsOrbit.hint), DotOrbState.Weaving),
        )
        !topArtistFallback.isNullOrBlank() -> QuickPhrase(
            "Хиты $topArtistFallback",
            DotOrbState.Weaving,
            QuickAction.Ask("Хиты $topArtistFallback", AsxOptions(intent = "playlist"), DotOrbState.Weaving),
        )
        else -> null
    }
    val simOrbit = home.orbit.firstOrNull { it.hint?.kind == "similar" }
    val secondary = weatherPhrase ?: simOrbit?.let {
        QuickPhrase(
            it.q.trim().replaceFirstChar { ch -> ch.uppercase() },
            DotOrbState.Listening,
            QuickAction.Ask(it.q, AsxOptions(intent = "audio_search", hint = it.hint), DotOrbState.Listening),
        )
    }
    val list = listOfNotNull(moodPhrase, secondary, hitsPhrase).take(3)
    return GreetingData("$day, $part", list)
}

/**
 * Three adaptive quick-action tiles:
 * - When an active or recently played song exists: contextual to that song
 *   («Ещё такого», «Продюсер» / «Сэмплы» / «О песне», «Лучшее артиста»).
 * - When quiet (no active/recent song): listener-level quick actions unrelated to a playing song
 *   («Настроение», «Хиты топ-артиста», «По строчке»).
 */
internal fun buildQuickTiles(
    activeSong: ActiveSongInfo?,
    home: AsxHome,
    hour: Int,
    weather: Weather?,
    topArtistFallback: String? = null,
): List<QuickTile> {
    if (activeSong != null) {
        val middle = when {
            !activeSong.producer.isNullOrBlank() -> QuickTile(
                title = "Продюсер",
                subtitle = activeSong.producer,
                orbState = DotOrbState.Connecting,
                action = QuickAction.Ask(
                    "Песни с продюсером ${activeSong.producer}",
                    AsxOptions(intent = "playlist", hint = AsxHint("producer", name = activeSong.producer)),
                    DotOrbState.Connecting,
                ),
            )
            activeSong.hasSamples -> QuickTile(
                title = "Сэмплы",
                subtitle = "что в бите",
                orbState = DotOrbState.Connecting,
                action = QuickAction.Ask(
                    "Какие сэмплы в «${activeSong.title}»?",
                    AsxOptions(intent = "general", focusKind = "samples", subjectTrackId = activeSong.trackId),
                    DotOrbState.Connecting,
                ),
            )
            else -> QuickTile(
                title = "О песне",
                subtitle = "история",
                orbState = DotOrbState.Searching,
                action = QuickAction.Ask(
                    "Расскажи историю «${activeSong.title}»",
                    AsxOptions(intent = "general", subjectTrackId = activeSong.trackId, hint = AsxHint("about_song", trackId = activeSong.trackId)),
                    DotOrbState.Searching,
                ),
            )
        }
        val primaryArtist = activeSong.artist.split(",", "&", " feat.", " ft.", ignoreCase = true).firstOrNull()?.trim().orEmpty().ifEmpty { activeSong.artist }
        return listOf(
            QuickTile(
                title = "Ещё такого",
                subtitle = "по звуку",
                orbState = DotOrbState.Listening,
                action = QuickAction.Ask(
                    "Похожее по звуку на «${activeSong.title}»",
                    AsxOptions(intent = "audio_search", hint = AsxHint("similar", trackId = activeSong.trackId)),
                    DotOrbState.Listening,
                ),
            ),
            middle,
            QuickTile(
                title = "Лучшее",
                subtitle = primaryArtist,
                orbState = DotOrbState.Weaving,
                action = QuickAction.Ask(
                    "Лучшее $primaryArtist",
                    AsxOptions(intent = "playlist"),
                    DotOrbState.Weaving,
                ),
            ),
        )
    }

    // Quiet mode: no active or recently played song — offer general listener entry points
    val (moodSub, moodQ) = when {
        weather?.kind?.equals("snow", true) == true -> "под снег" to "Что-нибудь атмосферное под снег за окном"
        weather?.kind?.equals("rain", true) == true -> "под дождь" to "Что-нибудь уютное под дождь"
        hour in 5..10 -> "бодрое утро" to "Что-нибудь бодрое для утра"
        hour in 11..16 -> "для работы" to "Ровное и спокойное, чтобы работать"
        hour in 17..22 -> "на вечер" to "Что-нибудь спокойное на вечер"
        else -> "ночной вайб" to "Тихое и ночное"
    }
    val hitsOrbit = home.orbit.firstOrNull { it.hint?.kind == "hits" }
    val hitsArtist = hitsOrbit?.q?.removePrefix("Хиты ")?.trim()?.ifBlank { null } ?: topArtistFallback
    val middleQuiet = if (!hitsArtist.isNullOrBlank()) {
        QuickTile(
            title = "Хиты",
            subtitle = hitsArtist,
            orbState = DotOrbState.Weaving,
            action = QuickAction.Ask(
                hitsOrbit?.q ?: "Хиты $hitsArtist",
                AsxOptions(intent = "playlist", hint = hitsOrbit?.hint),
                DotOrbState.Weaving,
            ),
        )
    } else {
        QuickTile(
            title = "Подборка",
            subtitle = "из любимого",
            orbState = DotOrbState.Weaving,
            action = QuickAction.Ask("Собери подборку из моей любимой музыки", AsxOptions(intent = "playlist"), DotOrbState.Weaving),
        )
    }
    return listOf(
        QuickTile(
            title = "Настроение",
            subtitle = moodSub,
            orbState = DotOrbState.Listening,
            action = QuickAction.Ask(moodQ, AsxOptions(intent = "audio_search", hint = AsxHint("mood")), DotOrbState.Listening),
        ),
        middleQuiet,
        QuickTile(
            title = "По строчке",
            subtitle = "найти трек",
            orbState = DotOrbState.Composing,
            action = QuickAction.FocusMode(AssistantMode.Lyrics),
        ),
    )
}

/**
 * Curates up to 5 varied cards for the swipeable deck from `/assistant/home` and `/assistant/discoveries`.
 * Explicitly drops unwanted kinds (`record`, `producer`, `forgotten`, `story`) per owner's decisions
 * (2026-12-05), keeping the 5 distinct engaging formats: name origin, anniversary, guest, lyric hook, sample.
 */
internal fun buildDeck(home: AsxHome, samples: List<AsxSampleHook>): List<DeckCard> {
    val byKind = linkedMapOf<String, MutableList<DeckCard>>()
    fun add(kind: String, card: DeckCard) { byKind.getOrPut(kind) { mutableListOf() } += card }

    for (c in home.cards) {
        when (c.kind) {
            "name" -> add("name", c.toNameCard())
            "year" -> add("year", c.toYearCard())
            "guest" -> add("guest", c.toGuestCard())
            // Explicitly excluded: "producer" (moved to quick tile), "story" (record/placement), "forgotten"
        }
    }
    // Lyric hook card from `orbit` item where hint.kind == "lyrics"
    val lyricOrbit = home.orbit.firstOrNull { it.hint?.kind == "lyrics" || it.intent == "lyrics_search" }
    if (lyricOrbit != null) {
        val extracted = Regex("«([^»]+)»").find(lyricOrbit.q)?.groupValues?.getOrNull(1) ?: lyricOrbit.q
        add(
            "lyric",
            DeckCard.LyricHook(
                id = "lyric:${extracted.hashCode()}",
                kicker = "Помнишь, где поётся?",
                line = extracted,
                ask = lyricOrbit.q,
                opts = AsxOptions(intent = "lyrics_search", hint = lyricOrbit.hint),
            ),
        )
    }
    // Sample link cards from `/assistant/discoveries`
    for ((idx, s) in samples.take(2).withIndex()) {
        val opts = if (s.kind == "relation" && !s.fact.isNullOrBlank()) {
            AsxOptions(intent = "general", focusFact = s.fact, subjectTrackId = s.trackId)
        } else {
            AsxOptions(intent = s.intent ?: "general", focusKind = "samples", subjectTrackId = s.trackId)
        }
        add(
            "sample",
            DeckCard.SampleLink(
                id = "sample:$idx:${s.trackId ?: s.prompt.hashCode()}",
                kicker = "Что зашито в битах",
                headline = s.headline,
                subline = s.subline,
                badge = s.badge,
                srcTitle = s.srcTitle,
                srcArtist = s.srcArtist,
                srcCover = s.srcCover,
                dstTitle = s.dstTitle,
                dstArtist = s.dstArtist,
                dstCover = s.dstCover,
                ask = s.prompt,
                opts = opts,
            ),
        )
    }
    // Interleave one of each of the 5 approved kinds so the deck has maximal variety
    val order = listOf("name", "year", "guest", "lyric", "sample")
    val out = mutableListOf<DeckCard>()
    var round = 0
    while (out.size < 5) {
        var added = false
        for (k in order) {
            val item = byKind[k]?.getOrNull(round) ?: continue
            out += item
            added = true
            if (out.size >= 5) break
        }
        if (!added) break
        round++
    }
    return out
}

private fun AsxHomeCard.toNameCard(): DeckCard.NameOrigin = DeckCard.NameOrigin(
    id = "name:${title.hashCode()}",
    kicker = kicker.ifBlank { "Откуда название" },
    artistName = title,
    question = line.ifBlank { ask },
    image = image,
    ask = ask,
    opts = AsxOptions(intent = intent ?: "general", subjectArtistSlug = hint?.artistSlug, hint = hint),
)

private fun AsxHomeCard.toYearCard(): DeckCard.Anniversary {
    val relYear = Regex("""\b(19\d{2}|20\d{2})\b""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return DeckCard.Anniversary(
        id = "year:${title.hashCode()}",
        kicker = kicker.ifBlank { "Юбилей в этом году" },
        albumTitle = title,
        artist = artist,
        years = years ?: 10,
        releaseYear = relYear,
        image = image,
        ask = ask,
        opts = AsxOptions(intent = intent ?: "general", subjectArtistSlug = hint?.artistSlug, hint = hint),
    )
}

private fun AsxHomeCard.toGuestCard(): DeckCard.Guest = DeckCard.Guest(
    id = "guest:${title.hashCode()}",
    kicker = kicker.ifBlank { "Гость в твоей музыке" },
    name = title,
    line = line,
    trackCount = n,
    image = image,
    covers = covers,
    ask = ask,
    opts = AsxOptions(intent = intent ?: "playlist", hint = hint),
)

internal fun ruTracks(n: Int): String {
    val m10 = n % 10; val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "трек"
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> "трека"
        else -> "треков"
    }
}

internal fun ruSongs(n: Int): String {
    val m10 = n % 10; val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "песня"
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> "песни"
        else -> "песен"
    }
}

internal fun ruYears(n: Int): String {
    val m10 = n % 10; val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "год"
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> "года"
        else -> "лет"
    }
}

internal fun fmtDuration(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val m = total / 60L
    val s = total % 60L
    return "%d:%02d".format(m, s)
}

internal fun fmtMinutes(ms: Long): String {
    val m = (ms / 60_000L).toInt().coerceAtLeast(1)
    return if (m >= 60) "${m / 60} ч ${m % 60} мин" else "$m мин"
}
