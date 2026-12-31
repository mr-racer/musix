package ru.musixai.app.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDateTime

/** The assistant's page is fetched again exactly when another one is due. */
class FrontMomentTest {
    private fun at(s: String) = LocalDateTime.parse(s)

    @Test fun aPageLastsUntilThePartOfTheDayTurns() {
        assertEquals(30, FrontMoment.lasts(at("2026-12-31T10:30")).toMinutes())
        assertEquals(60, FrontMoment.lasts(at("2026-12-31T23:00")).toMinutes())
        assertEquals(5 * 60, FrontMoment.lasts(at("2027-01-01T00:00")).toMinutes())
    }

    @Test fun theNextPageIsAnotherOne() {
        var t = at("2026-12-31T06:10")
        repeat(6) {
            val next = t + FrontMoment.lasts(t)
            assertEquals("the same page to the last minute", FrontMoment.at(t, "snow").stamp, FrontMoment.at(next.minusMinutes(1), "snow").stamp)
            assertNotEquals(FrontMoment.at(t, "snow").stamp, FrontMoment.at(next, "snow").stamp)
            t = next
        }
    }
}
