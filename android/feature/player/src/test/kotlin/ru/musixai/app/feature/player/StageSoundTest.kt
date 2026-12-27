package ru.musixai.app.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.player.QueueEntry

/** The «Звук» side answers as the cover does: a tap anywhere pauses, a swipe turns the song. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class StageSoundTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `a tap pauses and is marked, a swipe turns, a short screen keeps the full width`() {
        val said = ArrayList<String>()
        val queue = listOf(entry(0, "a"), entry(1, "b"))
        compose.setContent {
            MusixTheme(true) {
                val scope = rememberCoroutineScope()
                val turn = remember { PageTurn(scope) }
                val light = remember { PlayerLight() }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Stage(
                        StageInput(queue, 0, playing = true, side = Side.Sound, blocked = false), turn, 260.dp, light,
                        onToggle = { said += "toggle" }, onChange = { said += "song $it" }, onFold = noFold,
                        faceWidth = 336.dp, onFaceTap = { said += "tap" }, back = {},
                        soundFace = { Box(Modifier.fillMaxSize().testTag("face")) }, overlay = {},
                    )
                }
            }
        }
        val face = compose.onNodeWithTag("face")
        face.assertWidthIsEqualTo(336.dp)
        face.performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(listOf("tap", "toggle"), said)
        face.performTouchInput { swipeLeft(startX = centerX + 100, endX = centerX - 200) }
        compose.waitForIdle()
        assertEquals(listOf("tap", "toggle", "song 1"), said)
    }

    private fun entry(i: Int, id: String) = QueueEntry(i, id, id, "", null)

    private val noFold = object : FoldDrag {
        override fun grab() = Unit
        override fun drag(dy: Float) = Unit
        override fun release(vy: Float, cancel: Boolean) = Unit
    }
}
