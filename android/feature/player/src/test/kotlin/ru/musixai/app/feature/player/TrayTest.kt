package ru.musixai.app.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.player.PlayerState
import ru.musixai.app.core.player.QueueEntry

/** «Далее»: while the next songs are being chosen their places stand; the songs take them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h140dp-xxhdpi")
class TrayTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    private fun q(n: Int) = List(n) { QueueEntry(it, "t$it", "Song $it", "Artist", null) }

    @Test fun thePlacesStandWhileTheSongsAreChosen() {
        var p by mutableStateOf(PlayerState(queue = q(1), index = 0, refilling = true))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MusixTheme(true) { Box(Modifier.background(MusixTheme.colors.bg).padding(16.dp)) { Tray(p, emptyMap(), {}, Modifier.fillMaxWidth()) } }
        }
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithContentDescription("Песни подбираются", useUnmergedTree = true).assertExists()
        shot("tray-waiting")
        p = p.copy(queue = q(6), refilling = false); Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Song 1 · Artist", useUnmergedTree = true).assertExists()
        shot("tray-songs")
        p = p.copy(index = 1); Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(160); shot("tray-moving")
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Song 2 · Artist", useUnmergedTree = true).assertExists()
    }
}
