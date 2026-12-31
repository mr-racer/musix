package ru.musixai.app.core.designsystem.motion

import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A finger wakes the loop on every frame. On a phone what a frame resumes runs a little later than the frame itself, which
 * the v2 rule repeats here (the plain one runs it at once, and so hid the fault of 2.12.0: the wave's ring buzzed
 * under the finger and stood still on the screen).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ParkingLoopTest {
    @get:Rule val compose = createComposeRule()

    /** [every] ms between the touches, for half a second: a touch screen is faster than the picture, or as fast. */
    private fun drag(every: Long): Pair<Int, Int> {
        var steps = 0
        lateinit var loop: ParkingLoop
        compose.setContent { loop = rememberParkingLoop { steps++; true } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        var t = 0L
        while (t < 500) { compose.runOnUiThread { loop.wake() }; compose.mainClock.advanceTimeBy(every, ignoreFrameDuration = true); t += every }
        return steps to loop.frame
    }

    private fun check(r: Pair<Int, Int>) {
        assertTrue("${r.first} steps in 31 frames, ${r.second} drawn", r.first >= 25 && r.second >= r.first - 1)
    }

    @Test fun touchesAsOftenAsFrames() = check(drag(16))
    @Test fun touchesTwiceAFrame() = check(drag(8))
    @Test fun touchesFourTimesAFrame() = check(drag(4))
    @Test fun touchesOutOfStepWithTheFrames() = check(drag(11))

    @Test fun atRestItAsksForNoFrameAndWakesAgain() {
        var steps = 0
        var left = 5
        lateinit var loop: ParkingLoop
        compose.setContent { loop = rememberParkingLoop { steps++; --left > 0 } }
        compose.waitForIdle()
        assertEquals("nothing woke it", 0, steps)
        compose.runOnUiThread { loop.wake() }
        compose.waitForIdle()
        assertEquals(5, steps)
        left = 3
        compose.runOnUiThread { loop.wake() }
        compose.waitForIdle()
        assertEquals(8, steps)
        assertEquals(8, loop.frame)
    }
}
