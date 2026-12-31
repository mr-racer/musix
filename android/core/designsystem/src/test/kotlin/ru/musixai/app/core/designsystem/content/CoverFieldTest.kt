package ru.musixai.app.core.designsystem.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's own field behind an album follows the server's recipe: soft, and never glaring. */
class CoverFieldTest {
    private fun ch(p: Int, c: Int) = (p shr (16 - 8 * c)) and 0xFF

    @Test fun aWhiteCoverBecomesAMidTone() {
        val px = IntArray(32 * 32) { 0xFFFFFFFF.toInt() }
        softField(px, 32)
        // 0.30 + 0.70 × 0.18 = 0.426 of white, everywhere the same and opaque
        for (p in px) { assertEquals(0xFF, p ushr 24); for (c in 0..2) assertEquals(109, ch(p, c), 1) }
    }

    @Test fun aHardEdgeIsBlurredAndADarkColourKeepsItsHue() {
        val side = 96
        val px = IntArray(side * side) { if (it % side < side / 2) 0xFF000000.toInt() else 0xFF401010.toInt() }
        softField(px, side)
        val row = IntArray(side) { ch(px[10 * side + it], 0) }
        assertTrue("no step is left: ${row.toList()}", (1 until side).all { kotlin.math.abs(row[it] - row[it - 1]) < 14 })
        assertTrue(ch(px[side - 1], 0) > 3 * ch(px[side - 1], 1))
    }

    private fun assertEquals(want: Int, got: Int, within: Int) = assertTrue("want $want, got $got", kotlin.math.abs(want - got) <= within)
}
