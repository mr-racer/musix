package ru.musixai.app.feature.player

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.model.FieldPart
import ru.musixai.app.core.model.SoundField
import ru.musixai.app.core.model.SoundRatings
import ru.musixai.app.core.model.SoundTag
import ru.musixai.app.core.model.TrackSound

internal val FIELD_SOUND = TrackSound(
    sections = emptyList(), moments = emptyList(), stems = emptyList(), instruments = emptyList(), drums = null, vocals = null,
    echo = SoundTag("little", ""), width = null, feel = null, pace = null, ratings = SoundRatings(50, 60, 20, emptyMap()), hasStage = true, hasField = true,
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w427dp-h952dp-xxhdpi")
class FieldFaceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `the parts are read out, and the screen stays on only while the open side plays`() {
        val n = 20 * 60
        val part = FieldPart("vocals", "voice", "голос", true, 0.5f, floatArrayOf(0f, 60f), floatArrayOf())
        val field = SoundField(20, n, listOf(part), ByteArray(6 * n) { 120 })
        var playing by mutableStateOf(true)
        var open by mutableStateOf(true)
        lateinit var view: View
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            MusixTheme(true) {
                val clock = rememberClock({ 5_000L }, playing, false)
                Box(Modifier.size(403.dp)) { FieldFace(FIELD_SOUND, field, clock, Color.Cyan, 403.dp, playing, open, taps = 0) }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Где звучит каждая партия: голос").assertIsDisplayed()
        compose.onNodeWithText("Простор").assertIsDisplayed()
        assertEquals(true, view.keepScreenOn)
        playing = false
        compose.mainClock.advanceTimeBy(100)
        assertEquals(false, view.keepScreenOn)
        playing = true
        open = false
        compose.mainClock.advanceTimeBy(100)
        assertEquals(false, view.keepScreenOn)
    }
}
