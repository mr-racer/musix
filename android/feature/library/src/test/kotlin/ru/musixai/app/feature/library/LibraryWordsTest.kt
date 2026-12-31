package ru.musixai.app.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.model.HistoryPage
import ru.musixai.app.core.model.ShelfRole
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class LibraryWordsTest {
    private val shelf = LibraryFixtures.shelf()

    @Test fun everyAlbumSaysWhyItIsHere() {
        val now = System.currentTimeMillis()
        assertEquals(
            listOf("Рядом с тем, что играет", "Под дождь за окном, начни с Ribs", "Ни разу не включал", "Слышал 4 из 10 песен", "Если захочется свернуть"),
            shelf.copy(albums = shelf.albums.map { if (it.role == ShelfRole.Hit) it.copy(lastPlayedAt = now) else it }).let { s -> s.albums.indices.map { s.reason(it, now) } },
        )
        assertEquals("73 дня не ставил", shelf.copy(sky = null).reason(1, now))
        assertEquals("Чаще всего ты возвращался здесь к Ribs.", shelf.copy(sky = null).line(1))
        assertTrue(shelf.albums.indices.all { shelf.line(it).isNotBlank() })
    }

    @Test fun theShelfHasANameWhateverComes() {
        assertEquals("После Sampha и Little Simz", shelf.after())
        assertEquals("Рядом с Sampha", shelf.copy(recent = false, after = listOf("Sampha")).after())
        assertNull(shelf.copy(after = emptyList()).after())
        assertEquals("Твоя полка", shelf.copy(name = null).title())
    }

    @Test fun theNextShelfIsNamedByItsPartOfTheDay() {
        fun ms(d: Int, h: Int) = LocalDateTime.of(2026, 12, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals("Новая полка сегодня вечером", shelf.copy(nextAt = ms(26, 18)).comes(ms(26, 13), ZoneOffset.UTC))
        assertEquals("Новая полка завтра утром", shelf.copy(nextAt = ms(27, 7)).comes(ms(26, 23), ZoneOffset.UTC))
        assertEquals("Новая полка вот-вот будет", shelf.copy(nextAt = ms(26, 12)).comes(ms(26, 13), ZoneOffset.UTC))
    }

    @Test fun aSittingShowsItsLastFiveAndCountsRepeats() {
        val s = LibraryFixtures.HISTORY.days[0].sittings[1]
        val songs = s.songs()
        assertEquals(9, songs.size)
        assertEquals("t11", songs.first().track.id)
        assertEquals(2, songs.single { it.track.id == "t4" }.times)
        assertEquals("the last time it began", s.at[7], songs.single { it.track.id == "t4" }.at)
        assertEquals("a page saved before the times", null, s.copy(at = emptyList()).songs().first().at)
        assertEquals("t3", s.playOrder().first())
        val closed = historyLines(LibraryFixtures.HISTORY.days, emptySet())
        assertEquals(4, closed.filterIsInstance<HistoryLine.More>().single().rest.size)
        assertEquals("six songs are all shown", 6, closed.count { it is HistoryLine.Song && it.day == 1 })
        assertEquals(closed.size + 4, historyLines(LibraryFixtures.HISTORY.days, setOf(s.from)).size)
        assertEquals(closed.size, closed.map { it.key }.toSet().size)
    }

    @Test fun daysAndTimesReadAsSpoken() {
        val t = LibraryFixtures.TODAY
        assertEquals(listOf("Сегодня", "Вчера", "20 декабря", "3 января 2025"), listOf(t, t.minusDays(1), t.minusDays(6), LocalDate.of(2025, 1, 3)).map { dayName(it, t) })
        assertEquals("суббота, 13 песен", daySub(t, 13))
        assertEquals(listOf("41 мин", "2 ч", "2 ч 5 мин"), listOf(41, 120, 125).map(::listenedRu))
        assertEquals("21:32 – 21:42", LibraryFixtures.HISTORY.days[0].sittings[0].time(ZoneOffset.UTC))
        assertEquals("Поток, 3 песни", LibraryFixtures.HISTORY.days[0].sittings[0].sub())
    }

    @Test fun olderPagesStandUnderARefreshedNewest() {
        val days = LibraryFixtures.HISTORY.days
        val a = HistoryPage(days.take(2), days[1].day, emptyMap())
        val b = HistoryPage(days.drop(1), null, emptyMap())
        val all = joinPages(a, listOf(b))!!
        assertEquals(days.map { it.day }, all.days.map { it.day })
        assertNull(all.next)
        assertNull(joinPages(null, listOf(b)))
    }
}
