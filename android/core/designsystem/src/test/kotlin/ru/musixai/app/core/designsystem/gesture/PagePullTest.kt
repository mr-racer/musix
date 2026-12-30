package ru.musixai.app.core.designsystem.gesture

import org.junit.Assert.assertEquals
import org.junit.Test

class PagePullTest {
    @Test fun aGrabbedPageGoesOnFromWhereItStands() {
        for (finger in listOf(30f, 240f, 900f, -400f)) {
            val shown = (if (finger < 0) -1 else 1) * rubberBand(kotlin.math.abs(finger), 2000f)
            assertEquals(finger, PagePull.unband(shown, 2000f), .5f)
        }
        assertEquals(0f, PagePull.unband(0f, 2000f), 0f)
    }
}
