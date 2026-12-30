package ru.musixai.app.core.designsystem.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.designsystem.content.MeterDay
import ru.musixai.app.core.designsystem.content.runStart

class DeckAndMeterTest {
    @Test fun oneThrowTurnsOneCard() {
        assertEquals(1, deckTarget(0f, 3.4f, 4))
        assertEquals(0, deckTarget(0f, .4f, 4))
        assertEquals(1, deckTarget(2f, -2f, 4))
        assertEquals(0, deckTarget(0f, -3f, 4))
        assertEquals(4, deckTarget(4f, 9f, 4))
    }

    @Test fun pastTheEdgeItOnlyGives() {
        assertTrue(deckGive(-1f, 4) > -.3f)
        assertTrue(deckGive(5f, 4) < 4.3f)
        assertEquals(2.5f, deckGive(2.5f, 4), 0f)
    }

    @Test fun theRunReachesBackToTheLastMissedDay() {
        val week = listOf(6, null, 4, 7, 5, 8, null).map { MeterDay("", it) }
        assertEquals(2, runStart(week))
        assertEquals(6, runStart(listOf(1, 2, 3, 4, 5, null, null).map { MeterDay("", it) }))
        assertEquals(0, runStart(List(7) { MeterDay("", 5) }))
    }
}
