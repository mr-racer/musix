package ru.musixai.app.core.designsystem.motion

import org.junit.Assert.assertTrue
import org.junit.Test

class DotOrbEngineTest {
    @Test fun everyStateProducesSortedFiniteFrames() {
        for (state in DotOrbState.entries) {
            for (hero in listOf(false, true)) {
                val dp = if (hero) 160f else 24f
                val resolved = DotOrbEngine.resolve(state, dp, hero)
                val frame = DotOrbEngine.frame(resolved, dp * 2f, 2.35)
                assertTrue("empty dots for $state (hero=$hero)", frame.dots.isNotEmpty())
                for (i in frame.dots.indices) {
                    val d = frame.dots[i]
                    assertTrue("NaN in $state", d.x.isFinite() && d.y.isFinite() && d.z.isFinite() && d.r.isFinite())
                    assertTrue("non-positive radius in $state", d.r > 0f)
                    if (i > 0) assertTrue("not z-sorted in $state", frame.dots[i - 1].z <= d.z)
                }
                for (l in frame.lines) {
                    assertTrue("NaN line in $state", l.x1.isFinite() && l.y1.isFinite() && l.x2.isFinite() && l.y2.isFinite())
                }
            }
        }
    }

    @Test fun connectingProducesEdges() {
        val resolved = DotOrbEngine.resolve(DotOrbState.Connecting, 160f, hero = true)
        val frame = DotOrbEngine.frame(resolved, 320f, 1.5)
        assertTrue("connecting should draw edges", frame.lines.isNotEmpty())
    }
}
