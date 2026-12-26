package ru.musixai.app.core.designsystem.motion

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression test for Player back navigation (`activity-compose` 1.13+): when `playerOpen` turns
 * false (`setBackEnabled(false)`) and `playerShown` unmounts [PredictiveBackHandler] at `p >= 0.999f`,
 * a committed back press (both predictive gesture and 3-button back) must finish folding to 1f
 * instead of triggering `onBackCancelled()` and reopening the player to 0f.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PredictiveBackFoldTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun committedPredictiveBackFoldsAllTheWayToClosedWithoutBouncingBackOpen() {
        var dispatcher: OnBackPressedDispatcher? = null
        val foldP = Animatable(0f) // 0f = open, 1f = folded

        compose.mainClock.autoAdvance = false
        compose.setContent {
            dispatcher = (LocalActivity.current as? ComponentActivity)?.onBackPressedDispatcher
            val foldScope = rememberCoroutineScope()
            var playerOpen by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                snapshotFlow { foldP.targetValue < 0.5f }.collect { playerOpen = it }
            }
            val playerShown by remember { derivedStateOf { foldP.value < 0.999f || foldP.targetValue < 1f } }
            if (playerShown) {
                Box(Modifier.fillMaxSize()) {
                    PredictiveBackHandler(enabled = playerOpen) { progress ->
                        var committed = false
                        try {
                            progress.collect { foldP.snapTo(it.progress * 0.35f) }
                            committed = true
                            foldScope.launch { foldP.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 190f)) }
                        } catch (x: CancellationException) {
                            if (!committed) foldScope.launch { foldP.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 190f)) }
                            throw x
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        val back = dispatcher
        assertNotNull(back)

        // Simulate Android predictive back swipe -> release to commit
        compose.runOnUiThread {
            back!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread {
            back!!.dispatchOnBackProgressed(BackEventCompat(24f, 0f, 0.45f, BackEventCompat.EDGE_LEFT))
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread {
            back!!.onBackPressed()
        }

        // Advance well past the ~1s spring settle and 0.999f unmount threshold
        compose.mainClock.advanceTimeBy(2_000)

        assertEquals("player stays folded at 1f after 2s instead of reopening to 0f", 1f, foldP.value, 0.002f)
    }
}
