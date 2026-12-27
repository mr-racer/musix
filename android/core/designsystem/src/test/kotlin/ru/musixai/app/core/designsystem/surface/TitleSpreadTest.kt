package ru.musixai.app.core.designsystem.surface

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleSpreadTest {
    private val w = intArrayOf(420, 410, 500, 560)

    @Test fun theOpenSectionIsLargeAndTheStripNeverCutsTheLast() {
        val first = titleSpread(w, 0f, 0f, 900f, 60f, 51f)
        assertEquals(1f, first.scale[0], 0f)
        assertEquals(0.56f, first.scale[1], 0.001f)
        assertEquals(0f, first.scroll, 0f)
        val last = titleSpread(w, 3f, 0f, 900f, 60f, 51f)
        assertEquals(900f - 60f, last.x[3] - last.scroll + w[3] * last.scale[3], 0.5f)
    }

    @Test fun halfWayBothNamesAreTheSame() {
        val s = titleSpread(w, 0.5f, 0f, 900f, 60f, 51f)
        assertEquals(s.scale[0], s.scale[1], 0.001f)
        assertTrue(titleSpread(w, 0f, 1f, 900f, 60f, 51f).scale[0] < 0.75f)
    }
}
