package ru.musixai.app.core.data

import app.musix.api.models.StatsOut
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Witty listening-duration comparisons mirrored from the library Stats hero (`Stats.tsx`).
 * Segments wrapped in `**...**` are rendered as bold/emphasized highlights by the caller.
 */
fun buildListeningComparisons(hours: Double, plays: Int, topArtist: String): List<String> {
    if (!hours.isFinite() || hours < 0.25) return emptyList()
    val ru = Locale("ru", "RU")
    val nf = NumberFormat.getIntegerInstance(ru)
    fun plural(n: Int, one: String, few: String, many: String): String {
        val a = abs(n)
        val d10 = a % 10
        val d100 = a % 100
        return when {
            d10 == 1 && d100 != 11 -> one
            d10 in 2..4 && d100 !in 12..14 -> few
            else -> many
        }
    }
    fun num(x: Double): String = nf.format(x.roundToInt())
    fun dec1(x: Double): String = String.format(ru, "%.1f", (x * 10.0).roundToInt() / 10.0)
    fun nx(n: Double, one: String, few: String, many: String): String {
        val rounded = n.roundToInt().coerceAtLeast(1)
        return "${nf.format(rounded)} ${plural(rounded, one, few, many)}"
    }
    fun times(x: Double): String {
        val r = (x * 2.0).roundToInt() / 2.0
        if (r < 1.0) return "почти целиком"
        return if (r % 1.0 != 0.0) "${floor(r).toInt()},5 раза"
        else "${r.toInt()} ${plural(r.toInt(), "раз", "раза", "раз")}"
    }

    val km = hours * 5.0
    val walk = listOf(
        "до Твери" to 180.0,
        "до Петербурга" to 710.0,
        "до Минска" to 720.0,
        "до Варшавы" to 1260.0,
        "до Берлина" to 1820.0,
        "до Парижа" to 2850.0,
    ).lastOrNull { km > it.second }

    val roundedHours = hours.roundToInt().coerceAtLeast(1)
    val hoursLabel = if (hours < 10.0) "${dec1(hours)} ч" else "${nf.format(roundedHours)} ${plural(roundedHours, "час", "часа", "часов")}"
    val safeTop = topArtist.ifBlank { "любимый артист" }
    val heartBeats = hours * 4200.0
    val heartStr = if (heartBeats >= 1_000_000.0) "${dec1(heartBeats / 1_000_000.0)} млн" else num(heartBeats)
    val heyJudeCount = (hours * 60.0) / 7.18
    val nananaHours = (heyJudeCount * 4.0) / 60.0
    val slothKm = hours * 0.24
    val slothStr = if (slothKm >= 10.0) num(slothKm) else dec1(slothKm)

    return buildList {
        add("Это как **долететь до Луны** ${times(hours / 76.0)}")
        add("Можно было бы сварить **${nx((hours * 60.0) / 8.0, "кастрюлю", "кастрюли", "кастрюль")} пельменей**. По восемь минут, с лавровым листом")
        add("**«Bohemian Rhapsody»** ${nx((hours * 60.0) / 5.92, "раз", "раза", "раз")} подряд. Is this the real life? Да, это твоя статистика")
        add("**«Never Gonna Give You Up»** ${nx((hours * 60.0) / 3.55, "раз", "раза", "раз")} подряд. Тебя бы зарикроллили на всю жизнь вперёд")
        add("«4′33″» Джона Кейджа **${nx((hours * 60.0) / 4.55, "раз", "раза", "раз")}** подряд — и ни одной ноты")
        add(
            if (hours < 264.4) "Ещё **${dec1(264.4 - hours)} ч** — и ты перекроешь рекорд Рэнди Гарднера: 264 часа без сна. Он, правда, обходился без музыки"
            else "Ты перекрыл рекорд Рэнди Гарднера: **264 часа** без сна. Только он не спал, а ты слушал"
        )
        add("Ленивец за это время прополз бы **$slothStr км**. Медленно, но под хороший бит")
        if (hours >= 1.5) add("Это **${nx(hours / 1.5, "пара", "пары", "пар")}** по полтора часа. Целый семестр, только без сессии")
        add("«Сапсан» успел бы сгонять **из Москвы в Петербург** ${times(hours / 3.75)}")
        if (hours >= 20.0) add("Хватило бы на **«Игру престолов»** целиком ${times(hours / 70.0)} — и на то, чтобы ещё раз разочароваться в финале")
        add(
            if (hours < 350.0) "Ещё **${num(350.0 - hours)} ч** — и это был бы испанский до B1. Но $safeTop, видимо, важнее"
            else "За это время можно было выучить **испанский до B1**. Но $safeTop, видимо, важнее"
        )
        add("**«Stayin' Alive»** ${nx((hours * 60.0) / 4.75, "раз", "раза", "раз")} подряд. Под неё делают массаж сердца — так что ты, считай, спас целый город")
        add("Toto пели: «It's gonna take a lot to drag me away from you». **$hoursLabel** — да, тебя не оттащить")
        add("**«bad guy»** Билли Айлиш ${nx((hours * 60.0) / 3.23, "раз", "раза", "раз")} подряд. Duh")
        if (plays > 0) add("«You only get one shot» — у тебя их было **${nf.format(plays)}**. Эминем бы не одобрил")
        add("У Jay-Z «99 Problems», но **$hoursLabel музыки** — явно не одна из них")
        add("**«The Final Countdown»** ${nx((hours * 60.0) / 5.17, "раз", "раза", "раз")} подряд. Самый долгий обратный отсчёт в истории")
        if (nananaHours >= 1.0) {
            add("**«Hey Jude»** ${nx(heyJudeCount, "раз", "раза", "раз")} подряд — и из них ${nx(nananaHours, "час", "часа", "часов")} чистого «на-на-на»")
        }
        add("Твоё сердце за это время ударило около **$heartStr раз**. Надеемся, в ритм")
        if (hours >= 1.5) add("МКС облетела бы Землю **${nx((hours * 60.0) / 92.0, "раз", "раза", "раз")}**")
        add(
            if (walk != null) "Пешком ты прошёл бы **${num(km)} км** — дальше, чем от Москвы ${walk.first}"
            else "Пешком ты прошёл бы **${num(km)} км**"
        )
    }
}

fun StatsOut.listeningComparisons(): List<String> {
    val hours = listening.playedMs / 3_600_000.0
    val totalPlays = rhythm.days.sumOf { it.count }
    val topArtist = extra?.artists?.firstOrNull()?.artist?.name
        ?: listening.topArtist?.artist?.name
        ?: "любимый артист"
    return buildListeningComparisons(hours, totalPlays, topArtist)
}
