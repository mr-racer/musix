package ru.musixai.app.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchWallLayoutTest {
    private fun groups(count: Int): List<LibraryGroup<String>> = listOf(
        LibraryGroup(
            key = "g0",
            name = "Rock",
            items = List(count) { "a$it" },
            fromIndex = 0,
        ),
    )

    @Test
    fun pinchPlanFillsViewportEdgesWithoutSidewaysDrift() {
        val w = 1080f
        val pad = 60f
        val d = 3f
        val gs = groups(24)
        val measured = mapOf((0 to 0) to 300f, (0 to 1) to 900f)
        val plan = buildPinchPlan(
            groups = gs,
            fromCols = 2,
            toCols = 3,
            viewportWidthPx = w,
            viewportHeightPx = 2200f,
            topContentPaddingPx = 300f,
            horizontalPaddingPx = pad,
            density = d,
            isArtist = false,
            measuredRowTops = measured,
            centroidX = w / 2f,
            centroidY = 700f,
            itemKey = { it },
        )
        assertNotNull(plan)
        val p = plan!!
        val row0A = p.tiles.filter { it.flatIndex in 0..1 }
        val row0B = p.tiles.filter { it.flatIndex in 0..2 }
        assertEquals(pad, row0A.first().rectA.left, 0.5f)
        assertEquals(w - pad, row0A.last().rectA.right, 0.5f)
        assertEquals(pad, row0B.first().rectB.left, 0.5f)
        assertEquals(w - pad, row0B.last().rectB.right, 0.5f)
        assertTrue("3-col tile must be smaller than 2-col tile", row0B.first().rectB.width < row0A.first().rectA.width)
    }

    @Test
    fun mosaicTargetUsesDense2dpEdges() {
        val w = 1080f
        val d = 3f
        val gs = groups(24)
        val plan = buildPinchPlan(
            groups = gs,
            fromCols = 3,
            toCols = 4,
            viewportWidthPx = w,
            viewportHeightPx = 2200f,
            topContentPaddingPx = 300f,
            horizontalPaddingPx = 60f,
            density = d,
            isArtist = false,
            measuredRowTops = mapOf((0 to 0) to 300f),
            centroidX = w / 2f,
            centroidY = 500f,
            itemKey = { it },
        )!!
        val row0B = plan.tiles.filter { it.flatIndex in 0..3 }
        assertEquals(2f * d, row0B.first().rectB.left, 0.5f)
        assertEquals(w - 2f * d, row0B.last().rectB.right, 0.5f)
        // First item never dips below topContentPaddingPx
        assertTrue(row0B.first().rectB.top <= 300.5f)
    }
}
