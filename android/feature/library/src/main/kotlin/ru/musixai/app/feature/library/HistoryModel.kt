package ru.musixai.app.feature.library

import ru.musixai.app.core.model.HistoryDay
import ru.musixai.app.core.model.HistoryPage
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Sitting
import ru.musixai.app.core.model.Track
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** How many songs of a sitting are shown before it is opened; one more is not worth a tap. */
internal const val SITTING_SHOWN = 5

/** A song of a sitting: how many times it was played in it and when it began the last time. */
internal data class HeardSong(val track: Track, val times: Int, val at: Long? = null)

/** The songs of a sitting, the last played first; a repeat counts, it does not take a row of its own. */
internal fun Sitting.songs(): List<HeardSong> {
    val times = tracks.groupingBy { it.id }.eachCount()
    val last = tracks.withIndex().associate { (i, t) -> t.id to at.getOrNull(i) }
    return tracks.asReversed().distinctBy { it.id }.map { HeardSong(it, times.getValue(it.id), last[it.id]) }
}

/** The songs in the order they first sounded: what «ещё раз» plays. */
internal fun Sitting.playOrder(): List<String> = tracks.map { it.id }.distinct()

/** A line of the page, flat for the list. */
internal sealed interface HistoryLine {
    val day: Int
    val key: String

    data class Day(override val day: Int, val date: LocalDate, val songs: Int) : HistoryLine { override val key get() = "d$date" }
    data class Head(override val day: Int, val sitting: Sitting, val first: Boolean) : HistoryLine { override val key get() = "s${sitting.from}" }
    data class Song(override val day: Int, val sitting: Sitting, val song: HeardSong) : HistoryLine { override val key get() = "t${sitting.from}_${song.track.id}" }
    data class More(override val day: Int, val sitting: Sitting, val rest: List<HeardSong>, val open: Boolean) : HistoryLine { override val key get() = "m${sitting.from}" }
}

internal fun historyLines(days: List<HistoryDay>, open: Set<Long>): List<HistoryLine> = buildList {
    days.forEachIndexed { d, day ->
        add(HistoryLine.Day(d, day.day, day.sittings.sumOf { it.tracks.size }))
        day.sittings.forEachIndexed { i, s ->
            add(HistoryLine.Head(d, s, first = i == 0))
            val songs = s.songs()
            val folds = songs.size > SITTING_SHOWN + 1
            val isOpen = s.from in open
            (if (folds && !isOpen) songs.take(SITTING_SHOWN) else songs).forEach { add(HistoryLine.Song(d, s, it)) }
            if (folds) add(HistoryLine.More(d, s, songs.drop(SITTING_SHOWN), isOpen))
        }
    }
}

/** The pages as one history: the newest page is refreshed under the older ones already read. */
internal fun joinPages(newest: HistoryPage?, older: List<HistoryPage>): HistoryPage? {
    newest ?: return null
    val days = (newest.days + older.flatMap { it.days }).filter { d -> d.sittings.any { it.tracks.isNotEmpty() } }
        .distinctBy { it.day }.sortedByDescending { it.day }
    return HistoryPage(days, if (older.isEmpty()) newest.next else older.last().next, older.fold(newest.images) { a, p -> a + p.images })
}

private val RU: Locale = Locale.forLanguageTag("ru")
private val DAY = DateTimeFormatter.ofPattern("d MMMM", RU)
private val DAY_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", RU)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", RU)

internal fun dayName(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Сегодня"
    today.minusDays(1) -> "Вчера"
    else -> day.format(if (day.year == today.year) DAY else DAY_YEAR)
}

internal fun daySub(day: LocalDate, songs: Int): String =
    "${day.dayOfWeek.getDisplayName(TextStyle.FULL, RU)}, ${songsRu(songs)}"

internal fun songsRu(n: Int): String = "$n ${pluralRu(n, "песня", "песни", "песен")}"

/** «1 ч 20 мин», for the capsule of the day. */
internal fun listenedRu(min: Int): String = when {
    min < 1 -> "меньше минуты"
    min < 60 -> "$min мин"
    min % 60 == 0 -> "${min / 60} ч"
    else -> "${min / 60} ч ${min % 60} мин"
}

internal fun clock(at: Long, zone: ZoneId): String = Instant.ofEpochMilli(at).atZone(zone).format(TIME)

/** Under the title: who, and how many times when it was not once. */
internal fun HeardSong.sub(): String = if (times > 1) "${track.artist} · ×$times" else track.artist

internal fun Sitting.time(zone: ZoneId): String {
    val a = clock(from, zone)
    val b = clock(to, zone)
    return if (a == b) a else "$a – $b"
}

internal fun Sitting.sub(): String {
    val where = when (source) {
        "stream" -> "Поток"
        "album" -> "Альбом"
        "playlist" -> "Плейлист"
        "artist" -> "Артист"
        "search" -> "Поиск"
        "queue" -> "Очередь"
        "assistant" -> "Ассистент"
        else -> null
    }
    return listOfNotNull(where, songsRu(tracks.size)).joinToString(", ")
}

internal fun HistoryPage.cover(t: Track): Image? = t.coverImageId?.let { images[it] }
