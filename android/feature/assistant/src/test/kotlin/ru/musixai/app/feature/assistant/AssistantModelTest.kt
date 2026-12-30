package ru.musixai.app.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.data.AsxHint
import ru.musixai.app.core.data.AsxOptions
import ru.musixai.app.core.data.FrontFact
import ru.musixai.app.core.data.FrontMoment
import ru.musixai.app.core.data.PastAnswer
import ru.musixai.app.core.designsystem.motion.DotOrbState
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

class AssistantModelTest {
    private val day = LocalDate.of(2026, 12, 30)

    @Test fun theGreetingIsKnownWithoutTheServer() {
        assertEquals("Среда, вечер", FrontMoment(day, 19, "snow").title())
        assertEquals("Среда, утро", FrontMoment(day, 8, "clear").title())
        assertEquals("Четверг, ночь", FrontMoment(day.plusDays(1), 2, "clear").title())
    }

    @Test fun aPastAnswerSaysWhenAndThatItIsNoList() {
        fun said(at: OffsetDateTime, songs: Int) = PastAnswer("t", "Под снег", "playlist", null, at, songs, emptyList(), null).whenSaid(day, ZoneOffset.UTC)
        assertEquals("сегодня, 8:05", said(OffsetDateTime.of(2026, 12, 30, 8, 5, 0, 0, ZoneOffset.UTC), 20))
        assertEquals("вчера, 21:40, вопрос", said(OffsetDateTime.of(2026, 12, 29, 21, 40, 0, 0, ZoneOffset.UTC), 0))
        assertEquals("2 ноября", said(OffsetDateTime.of(2026, 11, 2, 12, 0, 0, 0, ZoneOffset.UTC), 20))
        assertEquals("31 декабря 2025", said(OffsetDateTime.of(2025, 12, 31, 12, 0, 0, 0, ZoneOffset.UTC), 20))
    }

    @Test fun aRequestThinksUntilThereIsSomethingToShow() {
        val asked = ThreadTurn(1, "Под снег", AsxOptions(hint = AsxHint("ready", name = "snow")))
        assertTrue(asked.ready)
        assertTrue(asked.thinking)
        assertFalse(asked.copy(stream = "Имя").thinking)
        assertFalse(asked.copy(failed = true).thinking)
        assertFalse("a ready request is not a talk", asked.follows)
    }

    @Test fun aCardAsksAboutItsSubjectOrNothing() {
        val artist = FrontFact("artist", "Muse", "x", null, null, "muse", emptyList(), emptyList())
        assertEquals("muse", artist.ask()?.second?.subjectArtistSlug)
        assertNull(FrontFact("years", "По годам", "x", null, null, null, emptyList(), emptyList()).ask())
    }

    @Test fun anUnknownOrbStillWorks() {
        assertEquals(DotOrbState.Listening, orbNamed("listening"))
        assertEquals(DotOrbState.Weaving, orbNamed("something new"))
    }
}
