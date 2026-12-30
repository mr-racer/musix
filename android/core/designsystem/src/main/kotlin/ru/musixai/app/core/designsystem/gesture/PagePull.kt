package ru.musixai.app.core.designsystem.gesture

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.motion.MusixSprings
import kotlin.math.abs
import kotlin.math.sign

/**
 * «Резинка страницы»: past its edge a page gives ([rubberBand]) and comes back on a spring without a
 * bounce. Unlike the system's stretch it is one number, [over] (px, + pulled down at the top, − pulled up
 * at the bottom), so all that stands over the page — a field, an orb, the light — moves by it together and
 * nothing is torn apart. Give it to `nestedScroll`, switch the scroll's own overscroll off.
 */
@Stable
class PagePull internal constructor(private val scope: CoroutineScope) : NestedScrollConnection {
    /** The page's height, px: how far the give reaches. */
    var height = 0f
    var over by mutableFloatStateOf(0f)
        private set
    private var raw = 0f
    private var back: Job? = null

    private fun grab() {
        if (back?.isActive == true) { back?.cancel(); raw = unband(over, height) }
        back = null
    }

    private fun put(v: Float) { raw = v; over = sign(v) * rubberBand(abs(v), height) }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f || over == 0f) return Offset.Zero
        grab()
        if (raw == 0f || sign(available.y) == sign(raw)) return Offset.Zero
        // on the way back the page returns to its edge before it scrolls
        val was = raw
        val now = was + available.y
        put(if (was > 0f) now.coerceAtLeast(0f) else now.coerceAtMost(0f))
        return Offset(0f, raw - was)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f || height <= 0f) return Offset.Zero
        grab()
        put(raw + available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (over == 0f) return Velocity.Zero
        settle(0f)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (over == 0f && abs(available.y) > 300f) settle((available.y * .22f).coerceIn(-1400f, 1400f))
        return available
    }

    private fun settle(velocity: Float) {
        raw = 0f
        back?.cancel()
        back = scope.launch { animate(over, 0f, velocity, MusixSprings.of(.42f)) { v, _ -> over = v } }
    }

    companion object {
        /** The finger's way that [rubberBand] turned into [y]. */
        internal fun unband(y: Float, dimension: Float, c: Float = 0.55f): Float {
            val k = abs(y)
            if (k <= 0f || dimension <= 0f || k >= dimension) return 0f
            return sign(y) * (dimension / c) * (1f / (1f - k / dimension) - 1f)
        }
    }
}

@Composable
fun rememberPagePull(): PagePull {
    val scope = rememberCoroutineScope()
    return remember(scope) { PagePull(scope) }
}
