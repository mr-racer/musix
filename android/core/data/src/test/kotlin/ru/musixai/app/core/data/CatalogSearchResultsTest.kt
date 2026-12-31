package ru.musixai.app.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard

/** «Чаще всего слушаешь» is only said when there is something to say it by. */
class CatalogSearchResultsTest {
    private fun artist(id: String, plays: Int) = ArtistCard(id, "Артист $id", null, 10, 2, null, plays, null)
    private fun album(id: String, plays: Int) = AlbumCard(id, "Альбом $id", "Артист", 2000, 10, 0L, null, plays)
    private fun offered(artists: List<ArtistCard>, albums: List<AlbumCard>, q: String = "") = buildCatalogSearchResults(q, artists, albums, emptyList(), emptyMap())

    @Test fun aNewAccountIsOfferedNothing() {
        for (n in listOf(0, 3)) {
            val r = offered(listOf(artist("a", n), artist("b", 0)), listOf(album("a", n), album("b", 0)))
            assertTrue("after $n plays: $r", r.artists.isEmpty() && r.albums.isEmpty())
        }
    }

    @Test fun onlyWhatWasPlayedIsOffered() {
        val r = offered(listOf(artist("a", 0), artist("b", 12)), listOf(album("a", 4), album("b", 0), album("c", 8)))
        assertEquals(listOf("b"), r.artists.map { it.id })
        assertEquals(listOf("c", "a"), r.albums.map { it.id })
    }

    @Test fun whatIsTypedIsFoundOnANewAccountToo() =
        assertEquals(listOf("a"), offered(listOf(artist("a", 0)), emptyList(), "артист").artists.map { it.id })
}
