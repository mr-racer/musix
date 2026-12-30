package ru.musixai.app.feature.quiz

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.musixai.app.core.data.DayOption
import ru.musixai.app.core.data.DayQuestion
import ru.musixai.app.core.data.DayReveal

class GameTest {
    private fun ask(kind: String, vararg o: String) = DayQuestion(0, kind, "?", null, o.map { DayOption(it, null, null) }, null, 4, 32, null)
    private fun got(ok: Boolean, right: Int? = null, value: Int? = null, rightValue: Int? = null) =
        DayReveal(0, ok, null, value, right, rightValue, null, null, null, null, null)

    @Test fun theVerdictNamesWhatWasRight() {
        val q = ask("choice", "Muse", "R.E.M.", "Who Are You?")
        assertEquals("Точно.", verdict(q, got(true, 0)))
        assertEquals("Это Muse.", verdict(q, got(false, 0)))
        assertEquals("Это R.E.M.", verdict(q, got(false, 1)))
        assertEquals("Это Who Are You?", verdict(q, got(false, 2)))
    }

    @Test fun aYearOffIsCountedAndSaidHonestly() {
        val q = ask("years")
        assertEquals("Точно.", verdict(q, got(true, value = 24, rightValue = 24)))
        assertEquals("Почти, ему 24 года.", verdict(q, got(true, value = 23, rightValue = 24)))
        assertEquals("На самом деле 21 год.", verdict(q, got(false, value = 10, rightValue = 21)))
        assertEquals(18, q.middle())
    }

    @Test fun barsLandOneAfterAnother() {
        assertEquals(0, BarFlight.landed(0f, 7))
        assertEquals(1, BarFlight.landed((BarFlight.WAIT + BarFlight.WAY).toFloat(), 7))
        assertEquals(7, BarFlight.landed(BarFlight.whole(7).toFloat(), 7))
        assertEquals(0, BarFlight.landed(BarFlight.whole(10).toFloat(), 0))
        assertEquals(1f, BarFlight.way(BarFlight.whole(3).toFloat(), 2), 0f)
    }

    @Test fun praiseNeverScolds() {
        assertEquals("Почти без промахов", praise(9, 10))
        assertEquals("Крепкая середина", praise(4, 10))
        assertEquals("Завтра будет легче", praise(0, 10))
    }
}
