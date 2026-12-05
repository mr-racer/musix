package ru.musixai.app.core.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamTailTest {
    private val head = "Начало ответа. ".repeat(150)   // 2250 chars

    @Test fun `a short frame is the whole answer`() {
        val t = StreamTail()
        assertEquals("Пи", t.join("Пи"))
        assertEquals("Пишу", t.join("Пишу"))
        assertEquals("", t.join(""))   // a withdrawn draft
    }

    @Test fun `tails keep joining even over a repeating stretch`() {
        val full1 = head + "x".repeat(600) + " середина"         // 2859: only its tail ever came
        val full2 = full1 + " и конец ответа, который пришёл позже."
        val t = StreamTail()
        t.join(full1.takeLast(StreamTail.TAIL))
        val grown = full2.length - full1.length
        assertEquals(full2.takeLast(StreamTail.TAIL + grown), t.join(full2.takeLast(StreamTail.TAIL)))
    }

    @Test fun `the beginning survives once the answer outgrows a frame`() {
        val a = head + "y".repeat(500)            // 2750: whole
        val b = a + " — продолжение ответа."      // > 2800: only its tail comes
        val t = StreamTail()
        t.join(a)
        assertEquals(b, t.join(b.takeLast(StreamTail.TAIL)))
    }
}
