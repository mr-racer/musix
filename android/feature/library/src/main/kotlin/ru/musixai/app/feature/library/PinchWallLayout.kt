package ru.musixai.app.feature.library

import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Pure geometry engine for Apple-Photos-style pinch morphing between 2, 3, and 4 columns.
 *
 * Every tile travels along a straight line from its exact on-screen rect in layout A ([colsA])
 * to its target rect in layout B ([colsB]), anchored vertically on the tile under the user's
 * fingers so the wall never drifts sideways and both edges stay filled all the way.
 */
internal data class WallGridMetrics(
    val cols: Int,
    val padHPx: Float,
    val colGapPx: Float,
    val rowGapPx: Float,
    val tileSizePx: Float,
    val rowHeightPx: Float,
    val headingHeightPx: Float,
    val groupSepPx: Float,
)

internal data class PinchTileMorph<T>(
    val item: T,
    val key: String,
    val flatIndex: Int,
    val rectA: Rect,
    val rectB: Rect,
)

internal data class PinchCommitTarget(
    val entryIndex: Int,
    val scrollOffsetPx: Int,
)

internal data class PinchPlan<T>(
    val fromCols: Int,
    val toCols: Int,
    val tiles: List<PinchTileMorph<T>>,
    val commitTarget: PinchCommitTarget,
)

internal fun wallGridMetrics(
    cols: Int,
    viewportWidthPx: Float,
    horizontalPaddingPx: Float,
    density: Float,
    isArtist: Boolean,
): WallGridMetrics {
    val c = cols.coerceIn(2, 4)
    val padH = if (c == 4) 2f * density else horizontalPaddingPx
    val colGap = when (c) {
        4 -> 2f * density
        3 -> 10f * density
        else -> 14f * density
    }
    val rowGap = when (c) {
        4 -> 2f * density
        3 -> 16f * density
        else -> 20f * density
    }
    val tileW = ((viewportWidthPx - padH * 2f - colGap * (c - 1)) / c).coerceAtLeast(1f)
    val textH = when {
        c == 4 -> 0f
        isArtist && c == 2 -> 44f * density
        isArtist -> 38f * density
        c == 2 -> 56f * density
        else -> 48f * density
    }
    return WallGridMetrics(
        cols = c,
        padHPx = padH,
        colGapPx = colGap,
        rowGapPx = rowGap,
        tileSizePx = tileW,
        rowHeightPx = tileW + textH,
        headingHeightPx = 30f * density,
        groupSepPx = 16f * density,
    )
}

/**
 * Computes pure stacked coordinates for every flat item across all [groups] at a given [cols].
 * Returns:
 * - itemTops: Y offset from wall top (0f) for each flat item index
 * - itemCols: column index (0 until cols) for each flat item index
 * - entryIndexByFlat: the LazyColumn [WallEntry] index of the row containing each flat item
 */
internal data class FlatWallLayout(
    val metrics: WallGridMetrics,
    val itemTops: FloatArray,
    val itemCols: IntArray,
    val entryIndexByFlat: IntArray,
)

internal fun <T> computeFlatWallLayout(
    groups: List<LibraryGroup<T>>,
    cols: Int,
    viewportWidthPx: Float,
    horizontalPaddingPx: Float,
    density: Float,
    isArtist: Boolean,
): FlatWallLayout {
    val m = wallGridMetrics(cols, viewportWidthPx, horizontalPaddingPx, density, isArtist)
    val total = groups.sumOf { it.items.size }
    val tops = FloatArray(total)
    val colIdx = IntArray(total)
    val entryIdx = IntArray(total)
    val showHeadings = groups.size > 1

    var y = 0f
    var flat = 0
    var entry = 0
    groups.forEachIndexed { gi, g ->
        if (showHeadings) {
            if (gi > 0) y += m.groupSepPx
            y += m.headingHeightPx + m.rowGapPx
            entry++
        }
        val rows = ceil(g.items.size / m.cols.toFloat()).toInt()
        for (ri in 0 until rows) {
            val start = ri * m.cols
            val end = minOf(start + m.cols, g.items.size)
            for (ci in start until end) {
                tops[flat] = y
                colIdx[flat] = ci - start
                entryIdx[flat] = entry
                flat++
            }
            y += m.rowHeightPx + m.rowGapPx
            entry++
        }
    }
    return FlatWallLayout(m, tops, colIdx, entryIdx)
}

/**
 * Builds a [PinchPlan] interpolating visible + buffer tiles from [fromCols] to [toCols].
 *
 * [measuredRowTops] maps `(groupIndex, rowIndex)` -> actual screen-relative top Y inside the
 * LazyColumn viewport (from `listState.layoutInfo.visibleItemsInfo`), so every visible tile
 * starts at its exact current pixel on screen with zero jump.
 */
internal fun <T> buildPinchPlan(
    groups: List<LibraryGroup<T>>,
    fromCols: Int,
    toCols: Int,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    topContentPaddingPx: Float,
    horizontalPaddingPx: Float,
    density: Float,
    isArtist: Boolean,
    measuredRowTops: Map<Pair<Int, Int>, Float>,
    centroidX: Float,
    centroidY: Float,
    itemKey: (T) -> String,
): PinchPlan<T>? {
    val allItems = groups.flatMap { it.items }
    if (allItems.isEmpty() || fromCols == toCols) return null

    val layoutA = computeFlatWallLayout(groups, fromCols, viewportWidthPx, horizontalPaddingPx, density, isArtist)
    val layoutB = computeFlatWallLayout(groups, toCols, viewportWidthPx, horizontalPaddingPx, density, isArtist)

    // Calibrate layout A's virtual Y to actual on-screen Y using the first measured visible row
    var flatCursor = 0
    var calibrationDelta = topContentPaddingPx
    var calibrated = false
    val flatMeasuredTop = FloatArray(allItems.size) { Float.NaN }
    groups.forEachIndexed { gi, g ->
        g.items.indices.forEach { idxInGroup ->
            val ri = idxInGroup / fromCols
            val measuredY = measuredRowTops[gi to ri]
            if (measuredY != null) {
                flatMeasuredTop[flatCursor] = measuredY
                if (!calibrated) {
                    calibrationDelta = measuredY - layoutA.itemTops[flatCursor]
                    calibrated = true
                }
            }
            flatCursor++
        }
    }

    fun screenRectA(flatIdx: Int): Rect {
        val m = layoutA.metrics
        val x = m.padHPx + layoutA.itemCols[flatIdx] * (m.tileSizePx + m.colGapPx)
        val y = if (!flatMeasuredTop[flatIdx].isNaN()) flatMeasuredTop[flatIdx] else layoutA.itemTops[flatIdx] + calibrationDelta
        return Rect(x, y, x + m.tileSizePx, y + m.tileSizePx)
    }

    // Find the tile closest to the pinch centroid to serve as the vertical anchor
    var anchorFlat = 0
    var bestDist = Float.MAX_VALUE
    for (i in allItems.indices) {
        val r = screenRectA(i)
        if (r.bottom < -mOrZero(layoutA.metrics.rowHeightPx) || r.top > viewportHeightPx + layoutA.metrics.rowHeightPx) continue
        val dx = r.center.x - centroidX
        val dy = r.center.y - centroidY
        val d2 = dx * dx + dy * dy
        if (d2 < bestDist) {
            bestDist = d2
            anchorFlat = i
        }
    }

    val anchorRectA = screenRectA(anchorFlat)
    val scaleRatio = layoutB.metrics.tileSizePx / layoutA.metrics.tileSizePx
    // Keep the point under the user's fingers vertically steady (matching Apple Photos & library.js)
    val rawAnchorTopB = anchorRectA.top + (centroidY - anchorRectA.top) * (1f - scaleRatio)
    val rawShiftB = rawAnchorTopB - layoutB.itemTops[anchorFlat]
    // Never leave empty space above item 0 past topContentPaddingPx
    val maxShiftB = topContentPaddingPx - layoutB.itemTops[0]
    val shiftB = rawShiftB.coerceAtMost(maxShiftB)

    fun screenRectB(flatIdx: Int): Rect {
        val m = layoutB.metrics
        val x = m.padHPx + layoutB.itemCols[flatIdx] * (m.tileSizePx + m.colGapPx)
        val y = layoutB.itemTops[flatIdx] + shiftB
        return Rect(x, y, x + m.tileSizePx, y + m.tileSizePx)
    }

    // Include every tile visible in EITHER layout A or layout B (plus a modest vertical margin)
    // so zooming out (2->3->4) smoothly brings incoming rows in from top/bottom with no voids.
    val padY = maxOf(layoutA.metrics.rowHeightPx, layoutB.metrics.rowHeightPx) * 1.15f
    val minY = -padY
    val maxY = viewportHeightPx + padY
    val tiles = ArrayList<PinchTileMorph<T>>(48)
    for (i in allItems.indices) {
        val ra = screenRectA(i)
        val rb = screenRectB(i)
        val inA = ra.bottom >= minY && ra.top <= maxY
        val inB = rb.bottom >= minY && rb.top <= maxY
        if (inA || inB) {
            tiles.add(
                PinchTileMorph(
                    item = allItems[i],
                    key = itemKey(allItems[i]),
                    flatIndex = i,
                    rectA = ra,
                    rectB = rb,
                )
            )
        }
    }

    // Compute exact LazyColumn scroll target in layout B so the handoff at progress == 1f is seamless
    var commitEntry = layoutB.entryIndexByFlat[anchorFlat]
    var commitOffset = (topContentPaddingPx - (layoutB.itemTops[anchorFlat] + shiftB)).toInt()
    if (commitOffset < 0) {
        // Walk back until we find the entry sitting at or just above topContentPaddingPx
        var bestFlat = anchorFlat
        for (i in anchorFlat downTo 0) {
            val yB = layoutB.itemTops[i] + shiftB
            if (yB <= topContentPaddingPx) {
                bestFlat = i
                break
            }
            bestFlat = i
        }
        commitEntry = layoutB.entryIndexByFlat[bestFlat]
        commitOffset = (topContentPaddingPx - (layoutB.itemTops[bestFlat] + shiftB)).toInt().coerceAtLeast(0)
        if (bestFlat == 0 && (layoutB.itemTops[0] + shiftB) >= topContentPaddingPx - 2f) {
            commitEntry = 0
            commitOffset = 0
        }
    }

    return PinchPlan(
        fromCols = fromCols,
        toCols = toCols,
        tiles = tiles,
        commitTarget = PinchCommitTarget(commitEntry, commitOffset),
    )
}

private fun mOrZero(v: Float): Float = abs(v)
