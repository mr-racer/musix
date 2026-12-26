package ru.musixai.app.core.designsystem.content

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverStackPlaceTest {
    @Test fun aTapFallsOnTheCoverThatIsSeenThere() {
        // 100 px covers, 60 px apart, the third is chosen and lies over its neighbours
        assertEquals(2, stackAt(125f, 2, 100f, 60f, 5))
        assertEquals(2, stackAt(215f, 2, 100f, 60f, 5))
        assertEquals(1, stackAt(110f, 2, 100f, 60f, 5))
        assertEquals(3, stackAt(250f, 2, 100f, 60f, 5))
        assertEquals(4, stackAt(290f, 2, 100f, 60f, 5))
        assertEquals(4, stackAt(330f, 2, 100f, 60f, 5))
        assertEquals(0, stackAt(40f, 0, 100f, 0f, 1))
    }

    @Test fun aSlidingFingerChoosesTheNearestMiddle() {
        assertEquals(listOf(0, 0, 1, 2, 4, 4), listOf(-20f, 50f, 110f, 170f, 290f, 900f).map { stackUnder(it, 100f, 60f, 5) })
    }
}
