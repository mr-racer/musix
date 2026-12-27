package ru.musixai.app.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.model.FieldPart
import ru.musixai.app.core.model.SoundField

class LiveFieldTest {
    private val fps = 20
    private val n = fps * 60

    private fun part(kind: String, y: Float, vararg lanes: Float, hits: FloatArray = floatArrayOf()) = FieldPart(kind, kind, kind, true, y, lanes, hits)

    /** A minute in which every part is lit while its lanes stand, all of it in [zone]. */
    private fun song(vararg parts: FieldPart, zone: Int = 2): SoundField {
        val light = ByteArray(parts.size * 6 * n)
        parts.forEachIndexed { i, p ->
            for (j in 0 until p.lanes.size step 2) for (f in (p.lanes[j] * fps).toInt() until (p.lanes[j + 1] * fps).toInt()) light[i * 6 * n + f] = 200.toByte()
            for (f in 0 until n) light[(i * 6 + 1 + zone) * n + f] = 255.toByte()
        }
        return SoundField(fps, n, parts.toList(), light)
    }

    private fun LiveField.on() = rows.filter { it.vis > 0.5f }.map { it.part.kind }

    @Test fun `a part stands exactly while its lane does, low to high`() {
        val l = LiveField(song(part("vocals", 0.6f, 10f, 20f), part("bass", 0.1f, 0f, 60f)), 94f)
        l.step(5f, 16f, 300f)
        assertEquals(listOf("bass"), l.on())
        l.step(15f, 16f, 300f)
        assertEquals(listOf("bass", "vocals"), l.on())
        assertTrue(l.rows[1].row.x > l.rows[0].row.x)
        l.step(30f, 16f, 300f)
        assertEquals(listOf("bass"), l.on())
    }

    @Test fun `two parts stay one group in the middle, seven fit the height`() {
        val two = LiveField(song(part("bass", 0.1f, 0f, 60f), part("vocals", 0.9f, 0f, 60f)), 94f)
        two.step(5f, 16f, 280f)
        assertEquals(94f, two.step.x, 0.01f)
        assertEquals(0f, two.rows[0].row.x + two.rows[1].row.x, 0.01f)
        val seven = LiveField(song(*Array(7) { part("p$it", it / 7f, 0f, 60f) }), 94f)
        seven.step(5f, 16f, 280f)
        assertEquals(280f, (seven.rows.last().row.x - seven.rows.first().row.x) * seven.step.x, 1f)
        seven.rows.zipWithNext { a, b -> assertTrue((b.row.x - a.row.x) * seven.step.x > 35f) }
    }

    @Test fun `the sound is loudest where it is heard`() {
        val out = FloatArray(Bells.N + 1)
        for ((zone, from, to) in listOf(Triple(0, 0, 20), Triple(2, 30, 42), Triple(4, 52, 72))) {
            val l = LiveField(song(part("guitar", 0.5f, 0f, 60f), zone = zone), 94f)
            l.step(5f, 16f, 300f)
            val peak = Bells.ring(l.rows[0].zones, out)
            assertTrue(out.indexOfFirst { it == peak } in from..to)
            assertTrue(peak > 0.5f)
        }
    }

    @Test fun `a hit is an accent, a seek over it is not, and the paused field comes to rest`() {
        val f = song(part("snare", 0.5f, 0f, 60f, hits = floatArrayOf(5.01f, 1f, 9f, 0.5f)))
        val l = LiveField(f, 94f)
        l.step(5f, 16f, 300f)
        l.step(5.016f, 16f, 300f)
        assertEquals(1f, l.rows[0].hot, 0.01f)
        var left = 600
        while (left > 0 && l.step(5.016f, 16f, 300f)) left--
        assertTrue(left > 400)
        l.step(20f, 16f, 300f)
        assertEquals(0f, l.rows[0].hot, 0.01f)
    }

    @Test fun `reduced motion holds a still picture`() {
        val l = LiveField(song(part("snare", 0.5f, 0f, 60f, hits = floatArrayOf(5.01f, 1f))), 94f)
        l.step(5f, 0f, 300f, still = true)
        val lit = l.rows[0].lit
        assertFalse(l.step(5.02f, 0f, 300f, still = true))
        assertEquals(lit, l.rows[0].lit, 0.001f)
        assertEquals(0f, l.rows[0].hot, 0f)
        assertEquals(1f, l.rows[0].vis, 0f)
    }

    @Test fun `the very end and an empty song do not break it`() {
        val l = LiveField(song(part("bass", 0.1f, 0f, 60f)), 94f)
        l.step(61f, 16f, 300f)
        l.step(-1f, 16f, 300f)
        assertFalse(LiveField(SoundField(20, 0, emptyList(), ByteArray(0)), 94f).step(1f, 16f, 300f))
    }
}
