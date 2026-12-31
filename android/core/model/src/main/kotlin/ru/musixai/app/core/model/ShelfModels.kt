package ru.musixai.app.core.model

import java.time.LocalDate

/** Why an album stands on the shelf (`ShelfItem.role`). */
enum class ShelfRole {
    /** Played a lot and lately, sounds like now. */ Hit,
    /** Played a lot and left for over a month. */ Left,
    /** Never played. */ Never,
    /** Half of it at most has been heard. */ Part,
    /** Another mood of these days. */ Turn;

    companion object {
        fun of(value: String): ShelfRole = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: Hit
    }
}

/** An album of the shelf; the numbers stand as the shelf was made. */
data class ShelfPick(
    val id: String,
    val title: String,
    val artist: String?,
    val year: Int?,
    val image: Image?,
    val role: ShelfRole,
    val plays: Int,
    val songs: Int,
    val heard: Int,
    val lastPlayedAt: Long?,
    /** The most played song; for [ShelfRole.Never] and [ShelfRole.Part] the nearest one not heard yet. */
    val song: String?,
    val songPlays: Int,
    /** One checked fact said by the LLM; null — the client writes its own line. */
    val text: String?,
)

/** The window has been the same all day (rain | clear | snow) and the album [index] suits it. */
data class ShelfSky(val kind: String, val index: Int, val song: String)

/** «Полка»: five albums for what is playing now, renewed a few times a day. */
data class Shelf(
    val id: Int,
    val nextAt: Long,
    val name: String?,
    val after: List<String>,
    /** [after] is what has just been playing; else what the vibe is made of. */
    val recent: Boolean,
    val albums: List<ShelfPick>,
    val sky: ShelfSky?,
    /** The texts are still on their way. */
    val writing: Boolean,
)

/** One listening: from the first song to half an hour of quiet. [tracks] as played, repeats included. */
data class Sitting(
    val from: Long, val to: Long, val source: String?, val tracks: List<Track>,
    /** When each of [tracks] began; empty from a server or a saved page that does not say. */
    val at: List<Long> = emptyList(),
)

data class HistoryDay(val day: LocalDate, val listenedMin: Int, val sittings: List<Sitting>)

/** A page of «История», the newest first; [next] asks for the page after it. */
data class HistoryPage(val days: List<HistoryDay>, val next: LocalDate?, val images: Map<String, Image>)
