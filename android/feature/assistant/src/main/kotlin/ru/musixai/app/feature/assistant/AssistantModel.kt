package ru.musixai.app.feature.assistant

import androidx.compose.ui.graphics.Color
import ru.musixai.app.core.data.AssistantFront
import ru.musixai.app.core.data.AsxHint
import ru.musixai.app.core.data.AsxOptions
import ru.musixai.app.core.data.AsxTurn
import ru.musixai.app.core.data.DayStatus
import ru.musixai.app.core.data.FrontFact
import ru.musixai.app.core.data.FrontMoment
import ru.musixai.app.core.data.PastAnswer
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.surface.DayPart
import ru.musixai.app.core.designsystem.surface.Sky
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** What a typed line is: chosen above the keyboard, so the planner does not have to guess. [key] is the
 *  name of its examples in the page the server sends. */
enum class AssistantMode(val label: String, val intent: String, val key: String, val orb: DotOrbState) {
    Sound("По звуку", "audio_search", "sound", DotOrbState.Listening),
    Playlist("Плейлист", "playlist", "list", DotOrbState.Weaving),
    Ask("Вопрос", "general", "ask", DotOrbState.Searching),
}

/** The dots' colour per orb state (only the dots, no halo behind them). */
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

/** The server names a request's orb by the state's name; an unknown one simply works. */
internal fun orbNamed(name: String): DotOrbState = DotOrbState.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DotOrbState.Weaving

/** The orb at rest takes the light of the hour. */
internal fun restTint(part: DayPart, sky: Sky): Color = when {
    part == DayPart.Night -> Color(0xFF7F9BFF)
    sky == Sky.Clear && part == DayPart.Day -> Color(0xFFFFB35C)
    part == DayPart.Morning -> Color(0xFFE7A8FF)
    else -> Color(0xFFA99BFF)
}

internal val FrontMoment.dayPart: DayPart get() = when (part) { "morning" -> DayPart.Morning; "day" -> DayPart.Day; "evening" -> DayPart.Evening; else -> DayPart.Night }
internal val FrontMoment.light: Sky get() = when (sky) { "rain" -> Sky.Rain; "snow" -> Sky.Snow; "cloudy" -> Sky.Cloudy; else -> Sky.Clear }

/** The greeting's first line, known without the server: the page never opens without words. */
internal fun FrontMoment.title(): String {
    val name = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье")[day.dayOfWeek.value - 1]
    return "$name, " + when (dayPart) { DayPart.Morning -> "утро"; DayPart.Day -> "день"; DayPart.Evening -> "вечер"; DayPart.Night -> "ночь" }
}

/** One question or request and what came of it. */
data class ThreadTurn(
    val id: Long,
    val query: String,
    val opts: AsxOptions = AsxOptions(),
    val intent: String? = opts.intent,
    val turn: AsxTurn? = null,
    /** The answer as it is being written, before [turn] lands. */
    val stream: String? = null,
    /** «Другие» was asked: the songs on the screen stay until the others are here. */
    val changing: Boolean = false,
    /** How many times the songs were changed: the list comes in anew for each. */
    val edition: Int = 0,
    /** Every song this turn has shown: they are not offered again. */
    val shown: List<String> = emptyList(),
    val savedPlaylistId: String? = null,
    val savingPlaylist: Boolean = false,
    val failed: Boolean = false,
    /** False for an answer out of the history: it stands at once, nothing is written out. */
    val live: Boolean = true,
) {
    val ready: Boolean get() = opts.hint?.kind == "ready"
    /** Nothing to show yet: the orb works. */
    val thinking: Boolean get() = turn == null && !failed && stream.isNullOrBlank()
    /** «Спросить ещё» belongs to one's own question and to a playlist one asked for, not to the ready requests. */
    val follows: Boolean get() = !ready && turn != null && !turn.empty && intent in setOf("playlist", "general")
}

data class AssistantUi(
    val moment: FrontMoment,
    val front: AssistantFront? = null,
    /** Which four requests of the page are out. */
    val deal: Int = 0,
    val day: DayStatus? = null,
    val input: String = "",
    val mode: AssistantMode = AssistantMode.Sound,
    val thread: List<ThreadTurn> = emptyList(),
    val stage: String = "",
    val orb: DotOrbState? = null,
    val statsPhrases: List<String> = emptyList(),
    val tipSeed: Int = 0,
    val playingTrackId: String? = null,
    val isPlaying: Boolean = false,
    val past: List<PastAnswer> = emptyList(),
    val pastMore: OffsetDateTime? = null,
    val offline: Boolean = false,
    val asleep: Boolean = false,
) {
    val last: ThreadTurn? get() = thread.lastOrNull()
    val busy: Boolean get() = last?.let { it.thinking || it.changing || (it.turn == null && it.stream != null && !it.failed) } == true
    /** The page for this moment is on its way: its place is kept, so that nothing under it jumps. */
    val waiting: Boolean get() = front == null && !offline && !asleep
    val tiles get() = front?.deals?.takeIf { it.isNotEmpty() }?.let { it[deal % it.size] }.orEmpty()
}

/** What a card of the deck asks when it is touched; a card that is only a number asks nothing. */
internal fun FrontFact.ask(): Pair<String, AsxOptions>? {
    val song = track
    val slug = artistSlug
    return when {
        kind == "line" || kind == "years" -> if (song != null) "«${song.title}»" to AsxOptions("general", subjectTrackId = song.id, hint = AsxHint("about_song", trackId = song.id)) else null
        kind == "artist" && slug != null -> title to AsxOptions("general", subjectArtistSlug = slug, focusFact = text, focusKind = "artist")
        song != null -> title to AsxOptions("general", subjectTrackId = song.id, focusFact = text, focusKind = if (kind == "sample") "samples" else "song")
        else -> null
    }
}

/** «сегодня, 8:10» · «вчера, 21:40» · «28 декабря», with the kind of an answer that is not a list of songs. */
internal fun PastAnswer.whenSaid(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val t = at.atZoneSameInstant(zone)
    val clock = "%d:%02d".format(t.hour, t.minute)
    val day = when (t.toLocalDate()) {
        today -> "сегодня, $clock"
        today.minusDays(1) -> "вчера, $clock"
        else -> "${t.dayOfMonth} ${MONTHS[t.monthValue - 1]}" + if (t.year != today.year) " ${t.year}" else ""
    }
    return if (songs == 0) "$day, вопрос" else day
}

private val MONTHS = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")

internal fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && (m100 < 10 || m100 >= 20) -> few
        else -> many
    }
}

internal fun fmtDuration(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(total / 60L, total % 60L)
}
