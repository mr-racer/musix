package ru.musixai.app.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.model.HistoryPage
import ru.musixai.app.core.model.Sitting
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w448dp-h1000dp-xxhdpi")
class HistoryTest {
    @get:Rule val compose = createComposeRule()
    private val played = mutableListOf<Pair<Sitting, String?>>()

    private fun page(ui: HistoryUi = HistoryUi(LibraryFixtures.HISTORY), w: Int = 412, h: Int = 860, dark: Boolean = true) {
        compose.setContent {
            MusixTheme(dark) {
                Box(Modifier.size(w.dp, h.dp)) { HistoryScreen(ui, {}, {}, {}, { s, id -> played += s to id }, LibraryFixtures.TODAY, ZoneOffset.UTC) }
            }
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    @Test fun top360() { page(w = 360, h = 740); shot("history-360") }
    @Test fun top448Light() { page(w = 448, h = 940, dark = false); shot("history-448-light") }
    @Test fun nothingYet() { page(HistoryUi(HistoryPage(emptyList(), null, emptyMap()))); shot("history-empty"); compose.onNodeWithText("Здесь будет всё, что ты слушал").assertIsDisplayed() }

    @Test fun aFailureStandsClearOfTheTitle() {
        page(HistoryUi(failed = true)); shot("history-failed")
        val title = compose.onNodeWithText("История").getBoundsInRoot()
        assertTrue(compose.onNodeWithText("История не загрузилась").getBoundsInRoot().top > title.bottom)
    }

    @Test fun aSittingOpensInPlaceAndPlaysFromItsFirstSong() {
        page(w = 448, h = 1000); shot("history-412")
        compose.onNodeWithText("Ещё 4 песни").performClick()
        compose.waitForIdle(); shot("history-open")
        compose.onNodeWithText("Свернуть").assertExists()
        compose.onAllNodesWithContentDescription("Играть этот заход с первой песни")[0].performClick()
        assertEquals(LibraryFixtures.HISTORY.days[0].sittings[0] to null, played.single())
    }

    @Test fun theCapsuleTakesTheDayAndListsTheOthers() {
        page()
        repeat(1) { compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.35f) } }
        compose.waitForIdle(); shot("history-scrolled")
        compose.onNodeWithContentDescription("Выбрать день", substring = true).performClick()
        compose.waitForIdle(); shot("history-days")
        compose.onNode(hasText("20 декабря") and isSelectable()).performClick()
        compose.waitForIdle(); shot("history-jumped")
        compose.onNodeWithContentDescription("20 декабря, 2 ч 5 мин. Выбрать день").assertIsDisplayed()
    }
}
