package ru.musixai.app.feature.library

import ru.musixai.app.core.model.Shelf
import ru.musixai.app.core.model.ShelfPick
import ru.musixai.app.core.model.ShelfRole
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The shelf's own lines. The server sends roles and numbers; what they mean is said here. */

private const val DAY_MS = 86_400_000L

/** Why this album is here: one line, the same tone for all. */
internal fun Shelf.reason(i: Int, now: Long): String {
    val a = albums[i]
    sky?.takeIf { it.index == i }?.let { s ->
        val under = when (s.kind) { "rain" -> "Под дождь за окном"; "snow" -> "Под снег за окном"; else -> "Под солнце за окном" }
        return "$under, начни с ${s.song}"
    }
    val days = a.lastPlayedAt?.let { ((now - it) / DAY_MS).toInt() } ?: 0
    return when {
        a.role == ShelfRole.Never -> "Ни разу не включал"
        a.role == ShelfRole.Part -> "Слышал ${a.heard} из ${a.songs} ${pluralRu(a.songs, "песни", "песен", "песен")}"
        a.role == ShelfRole.Turn -> "Если захочется свернуть"
        days >= 30 -> "$days ${pluralRu(days, "день", "дня", "дней")} не ставил"
        else -> "Рядом с тем, что играет"
    }
}

/** The line under an album the LLM wrote nothing about (no checked fact, or it is still writing). */
internal fun Shelf.line(i: Int): String {
    val a: ShelfPick = albums[i]
    a.text?.let { return it }
    val song = a.song
    return when {
        sky?.index == i -> "Дальше само пойдёт."
        song == null -> "Включи и посмотри, куда заведёт."
        a.role == ShelfRole.Never -> "Ближе всего к тому, что играет, здесь $song. С неё и начни."
        a.role == ShelfRole.Part -> "До $song ты ещё не добрался. С неё и начни."
        a.songPlays >= 3 -> "Чаще всего ты возвращался здесь к $song."
        else -> "Начни с $song, дальше само пойдёт."
    }
}

internal fun Shelf.title(): String = name ?: "Твоя полка"

internal fun Shelf.after(): String? =
    if (after.isEmpty()) null else (if (recent) "После " else "Рядом с ") + after.joinToString(" и ")

/** When the next shelf comes, for the folded row. */
internal fun Shelf.comes(now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val next = Instant.ofEpochMilli(nextAt).atZone(zone)
    val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), next.toLocalDate())
    val part = when (next.hour) { in 0..11 -> "утром"; in 12..16 -> "днём"; else -> "вечером" }
    return when {
        nextAt <= now -> "Новая полка вот-вот будет"
        days > 0 -> "Новая полка завтра $part"
        else -> "Новая полка сегодня $part"
    }
}
