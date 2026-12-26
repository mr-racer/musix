package ru.musixai.app.feature.library

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.model.CatalogSearchResults

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PullToSearchTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pullToSearchCurveFillsCirclePastFullThresholdWithinOneThumbSwipe() {
        val density = 3f
        val thresholdPx = 52f * density
        val maxPx = 140f * density

        // Small accidental nudge (~25 dp) does not arm search
        val smallVisual = pullToSearchVisualPx(25f * density, maxPx)
        assertFalse("25 dp pull must not arm search ($smallVisual vs $thresholdPx)", smallVisual >= thresholdPx)

        // Comfortable deliberate thumb pull (~105 dp) reaches >= 100% threshold
        val commitVisual = pullToSearchVisualPx(105f * density, maxPx)
        assertTrue("105 dp pull must reach 100% threshold ($commitVisual vs $thresholdPx)", commitVisual >= thresholdPx)

        // Longer swipe (~180 dp) stretches smoothly past threshold without hitting an early cap
        val deepVisual = pullToSearchVisualPx(180f * density, maxPx)
        assertTrue("180 dp pull continues past threshold ($deepVisual > $commitVisual)", deepVisual > commitVisual)
    }

    @Test
    fun typingCharacterByCharacterKeepsCursorAtEndOfString() {
        val observedQueries = mutableListOf<String>()
        compose.setContent {
            MusixTheme(true) {
                // Deliberately keep results.query lagging behind input, simulating async ViewModel StateFlow
                LibrarySearchOverlay(
                    open = true,
                    results = CatalogSearchResults(query = "", ready = true),
                    onQuery = { observedQueries += it },
                    onAlbum = {},
                    onArtist = {},
                    onTrack = {},
                    onClose = {},
                )
            }
        }
        compose.waitForIdle()

        val input = compose.onNodeWithTag("catalog-search-input")
        input.performTextInput("К")
        compose.waitForIdle()
        input.performTextInput("и")
        compose.waitForIdle()
        input.performTextInput("н")
        compose.waitForIdle()
        input.performTextInput("о")
        compose.waitForIdle()

        val node = input.fetchSemanticsNode()
        val editable = node.config[SemanticsProperties.EditableText].text
        val selection = node.config[SemanticsProperties.TextSelectionRange]
        assertEquals("Кино", editable)
        assertEquals(TextRange(4), selection)
        assertEquals("Кино", observedQueries.last())
    }
}
