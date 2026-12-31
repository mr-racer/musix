package ru.musixai.app.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.data.ArtistSort
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.HistoryDay
import ru.musixai.app.core.model.HistoryPage
import ru.musixai.app.core.model.Shelf
import ru.musixai.app.core.model.ShelfPick
import ru.musixai.app.core.model.ShelfRole
import ru.musixai.app.core.model.ShelfSky
import ru.musixai.app.core.model.Sitting
import ru.musixai.app.core.model.Track
import java.time.LocalDate
import java.time.ZoneOffset

internal object LibraryFixtures {
    private val NAMES = listOf("Currents", "Pure Heroine", "Discovery", "In Rainbows", "Blonde", "Melodrama", "Random Access Memories", "Demon Days", "AM", "Vespertine")
    private val BY = listOf("Tame Impala", "Lorde", "Daft Punk", "Radiohead", "Frank Ocean", "Lorde", "Daft Punk", "Gorillaz", "Arctic Monkeys", "Björk")

    val ALBUMS = List(90) { i ->
        AlbumCard(id = "a$i", title = NAMES[i % 10] + if (i > 9) " ${i / 10 + 1}" else "", artist = BY[i % 10], year = 1990 + i % 34, tracks = 12, image = null, plays = (90 - i) * 3, addedAt = 0L)
    }

    fun shelf(id: Int = 7, sky: Boolean = true, texts: Boolean = true) = Shelf(
        id = id, nextAt = System.currentTimeMillis() + 3 * 3_600_000, name = "Тягучий вечерний соул", after = listOf("Sampha", "Little Simz"), recent = true,
        albums = listOf(
            ShelfPick("a4", "Blonde", "Frank Ocean", 2016, null, ShelfRole.Hit, 64, 17, 17, 0, "Nights", 21, if (texts) "Посередине Nights бит меняется ровно на половине альбома. Дождись этого места." else null),
            ShelfPick("a1", "Pure Heroine", "Lorde", 2013, null, ShelfRole.Left, 40, 10, 10, System.currentTimeMillis() - 73L * 86_400_000, "Ribs", 12, null),
            ShelfPick("a9", "Vespertine", "Björk", 2001, null, ShelfRole.Never, 0, 12, 0, null, "Hidden Place", 0, null),
            ShelfPick("a3", "In Rainbows", "Radiohead", 2007, null, ShelfRole.Part, 9, 10, 4, 0, "Reckoner", 0, null),
            ShelfPick("a2", "Discovery", "Daft Punk", 2001, null, ShelfRole.Turn, 30, 14, 14, 0, "Digital Love", 9, null),
        ),
        sky = if (sky) ShelfSky("rain", 1, "Ribs") else null, writing = !texts,
    )

    private fun track(i: Int) = Track(
        id = "t$i", title = listOf("Nights", "Ribs", "Hidden Place", "Reckoner", "Digital Love", "Let It Happen", "Pink + White", "Team")[i % 8] + if (i > 7) " ${i / 8 + 1}" else "",
        artist = BY[i % 10], artists = emptyList(), albumId = "a${i % 10}", album = NAMES[i % 10], year = 2015, genre = null, durationMs = 200_000, trackNo = 1, discNo = 1, coverImageId = null, addedAt = 0,
    )

    val TODAY: LocalDate = LocalDate.of(2026, 12, 26)
    private fun at(day: LocalDate, h: Int, m: Int) = day.atTime(h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun sitting(day: LocalDate, h: Int, m: Int, min: Int, source: String?, vararg ids: Int) =
        Sitting(at(day, h, m), at(day, h, m) + min * 60_000L, source, ids.map(::track), List(ids.size) { at(day, h, m) + it * (min * 60_000L / ids.size) })

    val HISTORY = HistoryPage(
        days = listOf(
            HistoryDay(TODAY, 84, listOf(sitting(TODAY, 21, 32, 10, "stream", 0, 1, 2), sitting(TODAY, 14, 5, 62, "album", 3, 4, 5, 6, 7, 8, 9, 4, 10, 11))),
            HistoryDay(TODAY.minusDays(1), 41, listOf(sitting(TODAY.minusDays(1), 23, 50, 41, "assistant", 12, 13, 14, 15, 16, 17))),
            HistoryDay(TODAY.minusDays(6), 125, List(5) { sitting(TODAY.minusDays(6), 20 - it * 3, 10, 25, "playlist", 20 + it, 30 + it, 40 + it) }),
        ),
        next = null, images = emptyMap(),
    )
}

/** The library page with state of its own instead of the view model. */
internal class FakeLibrary(shelf: Shelf? = LibraryFixtures.shelf(), folded: Boolean = false, cols: Int = 2) : LibraryActions {
    override val look = ShelfLook()
    override val shelf = MutableStateFlow(ShelfUi(shelf, folded))
    val looked = mutableListOf<Int>()
    var nexts = 0
    var ui by mutableStateOf(build(AlbumSort.Plays, cols))

    private fun build(sort: AlbumSort, cols: Int) = groupAlbums(LibraryFixtures.ALBUMS, sort, emptyMap()).let { g ->
        LibraryUi(albumGroups = g, albums = g.flatMap { it.items }, albumSort = sort, artistSort = ArtistSort.Plays, albumCols = cols, loaded = true)
    }

    override fun setAlbumCols(cols: Int) { ui = ui.copy(albumCols = cols) }
    override fun setAlbumSort(sort: AlbumSort) { ui = build(sort, ui.albumCols) }
    override fun looked(i: Int) { looked += i }
    override fun unfoldShelf() { shelf.value = shelf.value.copy(folded = false) }
    override fun nextShelf(onFail: () -> Unit) { nexts++ }
}
