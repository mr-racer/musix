package ru.musixai.app.core.designsystem.content

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamTextTest {
    private val link = TextLinkStyles(SpanStyle())
    private val code = SpanStyle()

    @Test fun `a half-typed card mark, a lone sign and an open italic wait for the next words`() {
        assertEquals("Первый абзац.", stableTail("Первый абзац. [[1"))
        assertEquals("Первый абзац.", stableTail("Первый абзац.\n\n[["))
        assertEquals("Абзац.", stableTail("Абзац.\n-"))
        assertEquals("Абзац.\n\n> строка", stableTail("Абзац.\n\n> строка\n>"))
        assertEquals("Это", stableTail("Это *курс"))
        assertEquals("Это *курсив* и", stableTail("Это *курсив* и"))
        // a bullet star is not an open italic
        assertEquals("* пункт один", stableTail("* пункт один"))
    }

    @Test fun `cards stand between paragraphs in their own places`() {
        val doc = streamDoc("Подводка.\n\n**Песня A** звучит так же. [[1]]\n\n**Песня B** — с того же альбома.\n[[2]]", streaming = false, slots = 2, link, code)
        val kinds = doc.rows.map { if (it is SlotRow) "slot${it.n}" else (it as TextRow).kind.name }
        assertEquals(listOf("Para", "Para", "slot1", "Para", "slot2"), kinds)
        // the rows follow each other without gaps or overlaps in the reveal's characters
        doc.rows.zipWithNext { a, b -> assertEquals(a.start + a.len, b.start) }
        assertEquals(doc.rows.last().start + SLOT_COST, doc.total)
        // bold is semibold, the asterisks are gone
        val second = doc.rows[1] as TextRow
        assertEquals("Песня A звучит так же.", second.text.text)
        assertTrue(second.text.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold && it.start == 0 && it.end == 7 })
    }

    @Test fun `a mark without its card, or repeated, is dropped`() {
        val doc = streamDoc("A [[1]]\n\nB [[3]]\n\nC [[1]]", streaming = false, slots = 2, link, code)
        assertEquals(1, doc.rows.count { it is SlotRow })
        assertEquals(setOf(1, 3), placedSlots("A [[1]] B [[3]]"))
        assertEquals("A\n\nB", withoutSlots("A [[1]]\n\n\n\nB"))
    }

    @Test fun `the clock uncovers at a reading pace, never past the text, and settles`() {
        val clock = RevealClock(instant = false)
        clock.streaming = true
        clock.retarget(30)
        clock.step(16f); clock.step(16f)
        assertTrue("the start is gentle", clock.cursor in 0.01f..5f)
        assertTrue(clock.progress(0) > 0f && clock.progress(0) < 1f)
        assertEquals(0f, clock.progress(29))
        repeat(400) { clock.step(16f) }
        assertEquals(30f, clock.cursor)
        assertTrue("still streaming", !clock.settled())
        clock.streaming = false
        assertTrue(clock.settled())
        assertEquals(1f, clock.progress(29))
        // a withdrawn draft takes the cursor back with it
        clock.retarget(10)
        assertEquals(10f, clock.cursor)
    }

    @Test fun `a long answer that comes whole is in within a couple of seconds`() {
        val clock = RevealClock(instant = false)
        clock.retarget(1200)
        var ms = 0
        while (clock.cursor < 1200f && ms < 10_000) { clock.step(16f); ms += 16 }
        assertTrue("took $ms ms", ms in 800..2600)
    }
}
