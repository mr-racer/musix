package ru.musixai.app.feature.library

import androidx.compose.runtime.Immutable
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.data.ArtistSort
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

enum class LibraryTab(val label: String) {
    Albums("Альбомы"),
    Artists("Артисты"),
    Playlists("Плейлисты"),
    Stats("Статистика"),
}

enum class CollectionView { Grid, Rows }

@Immutable
data class LibraryGroup<T>(
    val key: String,
    val name: String,
    val sub: String? = null,
    val countryCode: String? = null,
    val items: List<T>,
    val fromIndex: Int = 0,
)

private val MONTHS = arrayOf(
    "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
    "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь",
)

private val BANDS_ALBUMS = arrayOf("Заслушаны до дыр", "Часто", "Иногда", "Изредка", "Пару раз", "Ни разу")
private val BANDS_ARTISTS = arrayOf("Слушаю постоянно", "Часто", "Иногда", "Изредка", "Пару раз", "Ни разу")

private val COUNTRIES = mapOf(
    "US" to "США", "GB" to "Великобритания", "CA" to "Канада", "AU" to "Австралия",
    "DE" to "Германия", "FR" to "Франция", "SE" to "Швеция", "RU" to "Россия",
    "IE" to "Ирландия", "NZ" to "Новая Зеландия", "JM" to "Ямайка", "NL" to "Нидерланды",
    "BB" to "Барбадос", "PR" to "Пуэрто-Рико", "KR" to "Южная Корея", "NO" to "Норвегия",
    "IT" to "Италия", "ES" to "Испания", "BE" to "Бельгия", "CO" to "Колумбия",
    "NG" to "Нигерия", "JP" to "Япония", "BR" to "Бразилия", "UA" to "Украина",
    "BY" to "Беларусь", "KZ" to "Казахстан", "FI" to "Финляндия", "DK" to "Дания",
    "IS" to "Исландия", "PL" to "Польша", "MX" to "Мексика",
)

internal fun countryName(cc: String?): String {
    if (cc.isNullOrBlank()) return "Страна не указана"
    val code = cc.uppercase(Locale.ROOT)
    return COUNTRIES[code] ?: runCatching { Locale("", code).getDisplayCountry(Locale("ru")) }.getOrNull()?.takeIf { it.isNotBlank() } ?: code
}

internal fun countryFlag(cc: String?): String {
    if (cc == null || cc.length != 2) return ""
    val u = cc.uppercase(Locale.ROOT)
    val a = Character.codePointAt(u, 0) - 0x41 + 0x1F1E6
    val b = Character.codePointAt(u, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(a)) + String(Character.toChars(b))
}

internal fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val abs = kotlin.math.abs(n)
    val d10 = abs % 10
    val d100 = abs % 100
    return when {
        d10 == 1 && d100 != 11 -> one
        d10 in 2..4 && d100 !in 12..14 -> few
        else -> many
    }
}

private fun timesRu(n: Int) = pluralRu(n, "раз", "раза", "раз")

private fun sortKey(s: String): String =
    s.trim().lowercase(Locale("ru")).removePrefix("the ").removePrefix("a ")

private fun letterOf(s: String): String {
    val norm = Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "")
    val ch = norm.firstOrNull()?.uppercaseChar()?.let { if (it == 'Ё') 'Е' else it } ?: return "#"
    return when {
        ch in 'A'..'Z' || ch in 'А'..'Я' -> ch.toString()
        ch in '0'..'9' -> "0–9"
        else -> "#"
    }
}

private fun letterRank(k: String): Int = when {
    k.length == 1 && k[0] in 'A'..'Z' -> 0
    k.length == 1 && k[0] in 'А'..'Я' -> 1
    k == "0–9" -> 2
    else -> 3
}

private fun <T> withIndices(groups: List<LibraryGroup<T>>): List<LibraryGroup<T>> {
    var idx = 0
    return groups.map { g ->
        val res = g.copy(fromIndex = idx)
        idx += g.items.size
        res
    }
}

internal fun groupAlbums(
    list: List<AlbumCard>,
    sort: AlbumSort,
    clusters: Map<Int, String>,
): List<LibraryGroup<AlbumCard>> {
    if (list.isEmpty()) return emptyList()
    val out = mutableListOf<LibraryGroup<AlbumCard>>()
    when (sort) {
        AlbumSort.Plays -> {
            val played = list.map { it.plays }.filter { it > 0 }.sorted()
            fun q(f: Double) = if (played.isEmpty()) 1 else played[(f * played.size).toInt().coerceIn(0, played.lastIndex)]
            val th = intArrayOf(q(0.8), q(0.6), q(0.4), q(0.2))
            fun band(v: Int) = when {
                v <= 0 -> 5
                v >= th[0] -> 0
                v >= th[1] -> 1
                v >= th[2] -> 2
                v >= th[3] -> 3
                else -> 4
            }
            val buckets = Array(6) { mutableListOf<AlbumCard>() }
            for (x in list) buckets[band(x.plays)].add(x)
            fun range(b: Int): String? {
                if (b == 5) return null
                if (b == 0) return "${th[0]}+ ${timesRu(th[0])}"
                val lo = if (b == 4) 1 else th[b]
                val hi = maxOf(lo, th[b - 1] - 1)
                return if (lo == hi) "$lo ${timesRu(lo)}" else "$lo–$hi ${timesRu(hi)}"
            }
            buckets.forEachIndexed { b, items ->
                if (items.isNotEmpty()) {
                    val sorted = items.sortedWith(compareByDescending<AlbumCard> { it.plays }.thenByDescending { it.lastPlayedAt ?: 0L }.thenByDescending { it.addedAt })
                    out.add(LibraryGroup("b$b", BANDS_ALBUMS[b], sub = range(b), items = sorted))
                }
            }
        }
        AlbumSort.Title -> {
            val sorted = list.sortedBy { sortKey(it.title) }
            val by = linkedMapOf<String, MutableList<AlbumCard>>()
            for (x in sorted) by.getOrPut(letterOf(sortKey(x.title))) { mutableListOf() }.add(x)
            by.entries.sortedWith(compareBy<Map.Entry<String, *>> { letterRank(it.key) }.thenBy { it.key }).forEach { (k, items) ->
                out.add(LibraryGroup("l$k", k, items = items))
            }
        }
        AlbumSort.Added -> {
            val zone = ZoneId.systemDefault()
            val nowYear = Instant.now().atZone(zone).year
            val sorted = list.sortedByDescending { it.addedAt }
            val by = linkedMapOf<String, MutableList<AlbumCard>>()
            for (x in sorted) {
                val zdt = Instant.ofEpochMilli(x.addedAt).atZone(zone)
                val key = "%04d-%02d".format(zdt.year, zdt.monthValue)
                by.getOrPut(key) { mutableListOf() }.add(x)
            }
            for ((k, items) in by) {
                val yr = k.substring(0, 4).toIntOrNull() ?: nowYear
                val mo = (k.substring(5, 7).toIntOrNull() ?: 1).coerceIn(1, 12)
                val label = MONTHS[mo - 1] + if (yr != nowYear) " $yr" else ""
                out.add(LibraryGroup("m$k", label, items = items))
            }
        }
        AlbumSort.Year -> {
            val by = mutableMapOf<Int, MutableList<AlbumCard>>()
            for (x in list) {
                val dec = x.year?.takeIf { it > 0 }?.let { (it / 10) * 10 } ?: 0
                by.getOrPut(dec) { mutableListOf() }.add(x)
            }
            by.entries.sortedByDescending { if (it.key == 0) -1 else it.key }.forEach { (dec, items) ->
                val label = if (dec > 0) "${dec}-е" else "Без года"
                out.add(LibraryGroup("y$dec", label, items = items.sortedWith(compareByDescending<AlbumCard> { it.year ?: 0 }.thenByDescending { it.plays })))
            }
        }
        AlbumSort.Genre -> {
            val by = mutableMapOf<String, MutableList<AlbumCard>>()
            for (x in list) {
                val g = x.genre?.trim()?.takeIf { it.isNotEmpty() } ?: "Другое"
                by.getOrPut(g) { mutableListOf() }.add(x)
            }
            by.entries.sortedWith(compareBy<Map.Entry<String, MutableList<AlbumCard>>> { it.key == "Другое" }.thenByDescending { it.value.size }).forEach { (k, items) ->
                out.add(LibraryGroup("g$k", k, items = items.sortedByDescending { it.plays }))
            }
        }
        AlbumSort.Sound -> {
            val by = mutableMapOf<Int, MutableList<AlbumCard>>()
            for (x in list) {
                val cid = x.clusterId ?: -1
                by.getOrPut(cid) { mutableListOf() }.add(x)
            }
            by.entries.sortedWith(compareBy<Map.Entry<Int, MutableList<AlbumCard>>> { it.key == -1 }.thenByDescending { it.value.size }).forEach { (cid, items) ->
                val name = if (cid == -1) "Без карты звучания" else clusters[cid] ?: "Звучание #$cid"
                out.add(LibraryGroup("s$cid", name, items = items.sortedByDescending { it.plays }))
            }
        }
    }
    return withIndices(out)
}

internal fun groupArtists(
    list: List<ArtistCard>,
    sort: ArtistSort,
): List<LibraryGroup<ArtistCard>> {
    if (list.isEmpty()) return emptyList()
    val out = mutableListOf<LibraryGroup<ArtistCard>>()
    when (sort) {
        ArtistSort.Plays -> {
            val played = list.map { it.plays }.filter { it > 0 }.sorted()
            fun q(f: Double) = if (played.isEmpty()) 1 else played[(f * played.size).toInt().coerceIn(0, played.lastIndex)]
            val th = intArrayOf(q(0.8), q(0.6), q(0.4), q(0.2))
            fun band(v: Int) = when {
                v <= 0 -> 5
                v >= th[0] -> 0
                v >= th[1] -> 1
                v >= th[2] -> 2
                v >= th[3] -> 3
                else -> 4
            }
            val buckets = Array(6) { mutableListOf<ArtistCard>() }
            for (x in list) buckets[band(x.plays)].add(x)
            fun range(b: Int): String? {
                if (b == 5) return null
                if (b == 0) return "${th[0]}+ ${timesRu(th[0])}"
                val lo = if (b == 4) 1 else th[b]
                val hi = maxOf(lo, th[b - 1] - 1)
                return if (lo == hi) "$lo ${timesRu(lo)}" else "$lo–$hi ${timesRu(hi)}"
            }
            buckets.forEachIndexed { b, items ->
                if (items.isNotEmpty()) {
                    out.add(LibraryGroup("b$b", BANDS_ARTISTS[b], sub = range(b), items = items.sortedByDescending { it.plays }))
                }
            }
        }
        ArtistSort.Title -> {
            val sorted = list.sortedBy { sortKey(it.sortName ?: it.name) }
            val by = linkedMapOf<String, MutableList<ArtistCard>>()
            for (x in sorted) by.getOrPut(letterOf(sortKey(x.sortName ?: x.name))) { mutableListOf() }.add(x)
            by.entries.sortedWith(compareBy<Map.Entry<String, *>> { letterRank(it.key) }.thenBy { it.key }).forEach { (k, items) ->
                out.add(LibraryGroup("l$k", k, items = items))
            }
        }
        ArtistSort.Country -> {
            val by = mutableMapOf<String, MutableList<ArtistCard>>()
            for (x in list) {
                val cc = x.countryCode?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: "—"
                by.getOrPut(cc) { mutableListOf() }.add(x)
            }
            by.entries.sortedWith(compareBy<Map.Entry<String, MutableList<ArtistCard>>> { it.key == "—" }.thenByDescending { it.value.size }).forEach { (cc, items) ->
                val isNone = cc == "—"
                out.add(LibraryGroup("c$cc", if (isNone) "Страна не указана" else countryName(cc), countryCode = if (isNone) null else cc, items = items.sortedByDescending { it.plays }))
            }
        }
        ArtistSort.Tracks -> {
            val names = arrayOf("50 песен и больше", "20–49 песен", "10–19 песен", "До 10 песен")
            val buckets = Array(4) { mutableListOf<ArtistCard>() }
            for (x in list) {
                val i = when {
                    x.tracks >= 50 -> 0
                    x.tracks >= 20 -> 1
                    x.tracks >= 10 -> 2
                    else -> 3
                }
                buckets[i].add(x)
            }
            buckets.forEachIndexed { i, items ->
                if (items.isNotEmpty()) out.add(LibraryGroup("t$i", names[i], items = items.sortedByDescending { it.tracks }))
            }
        }
    }
    return withIndices(out)
}
