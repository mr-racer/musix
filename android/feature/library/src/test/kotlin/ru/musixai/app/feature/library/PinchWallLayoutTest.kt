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

    /** The shelf and the heading over the rows: they travel with them, and the scroll is told by them. */
    @Test
    fun theItemOverTheRowsTravelsWithThem() {
        val head = 900f
        fun plan(from: Int, to: Int, headTop: Float, cy: Float, shown: Boolean = true) = buildPinchPlan(
            groups = groups(40), fromCols = from, toCols = to, viewportWidthPx = 1080f, viewportHeightPx = 2400f, topContentPaddingPx = 156f,
            horizontalPaddingPx = 60f, density = 3f, isArtist = false,
            measuredRowTops = mapOf((0 to 0) to headTop + head + wallGridMetrics(from, 1080f, 60f, 3f, false).rowGapPx),
            centroidX = 540f, centroidY = cy, itemKey = { it }, headPx = head, headShown = shown, lineBottomPx = 294f,
        )!!
        // at the top of the page: smaller tiles cannot push the shelf down, it stays where it is
        val top = plan(2, 3, headTop = 156f, cy = 1500f)
        assertEquals(PinchCommitTarget(0, 0), top.commitTarget)
        assertEquals(0f, top.headShiftPx, 0.5f)
        // scrolled half-way over the shelf: where the head ends up is where the scroll puts it
        val half = plan(2, 3, headTop = -300f, cy = 1500f)
        assertEquals(0, half.commitTarget.entryIndex)
        assertEquals(156f - (-300f + half.headShiftPx), half.commitTarget.scrollOffsetPx.toFloat(), 1f)
        val row = half.tiles.first { it.flatIndex == 0 }.rectB.top
        assertEquals(-300f + half.headShiftPx + head + 48f, row, 1f)
        // the head is not composed: the rows stop under the stuck heading
        val away = plan(2, 4, headTop = -700f, cy = 400f, shown = false)
        assertTrue(away.tiles.first { it.flatIndex == 0 }.rectB.top <= 294f + 6.5f)
        assertEquals(0f, away.headShiftPx, 0f)
    }
}
