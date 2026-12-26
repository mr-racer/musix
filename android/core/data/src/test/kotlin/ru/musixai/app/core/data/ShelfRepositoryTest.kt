package ru.musixai.app.core.data

import app.musix.api.models.HistoryOut
import app.musix.api.models.ShelfOut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.musixai.app.core.model.ShelfRole
import ru.musixai.app.core.network.ApiJson

/** The answers of `GET /library/shelf` and `GET /history` as the app reads them. */
class ShelfRepositoryTest {
    @Test fun aShelfIsReadWithItsRolesAndWeather() {
        val s = ApiJson.decodeFromString(ShelfOut.serializer(), """{"id":4,"madeAt":"2026-12-26T18:00:00Z","nextAt":"2026-12-26T23:00:00Z","name":null,"after":["Sampha"],"recent":true,
            "items":[{"album":{"id":"11111111-1111-1111-1111-111111111111","title":"Pure Heroine","titleKey":"pure heroine","albumArtist":null,"year":2013,"originalYear":null,"trackCount":10,"durationMs":2300000,"coverImageId":null},
            "role":"part","plays":9,"songs":10,"heard":4,"lastPlayedAt":null,"song":"Ribs","songPlays":0,"text":null}],
            "sky":{"kind":"rain","index":0,"song":"Ribs"},"writing":true,"images":{}}""").model()
        assertEquals(ShelfRole.Part, s.albums.single().role)
        assertEquals(2013, s.albums.single().year)
        assertEquals("rain", s.sky?.kind)
        assertNull(s.name)
        assertEquals("an unknown role is the plainest one", ShelfRole.Hit, ShelfRole.of("something new"))
    }

    @Test fun aSittingWithoutAKnownSourceIsStillRead() {
        val h = ApiJson.decodeFromString(HistoryOut.serializer(), """{"days":[{"day":"2026-12-26","listenedMin":12,"sittings":[{"startedAt":"2026-12-26T18:00:00Z","endedAt":"2026-12-26T18:12:00Z","source":null,"trackIds":["22222222-2222-2222-2222-222222222222"]}]}],"next":"2026-12-20","tracks":{},"images":{}}""").model()
        assertNull(h.days.single().sittings.single().source)
        assertEquals("a song gone from the library drops out", 0, h.days.single().sittings.single().tracks.size)
        assertEquals("2026-12-20", h.next.toString())
    }
}
