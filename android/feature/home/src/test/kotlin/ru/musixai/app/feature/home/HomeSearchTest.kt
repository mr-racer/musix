package ru.musixai.app.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.model.AlbumCard
import ru.musixai.app.core.model.ArtistCard
import ru.musixai.app.core.model.CatalogSearchResults
import ru.musixai.app.core.model.CatalogTrackHit
import ru.musixai.app.core.model.Track

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h820dp-xxhdpi")
class HomeSearchTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun homeSearchMorphsInPlaceShowsProgressiveLoadingAndResultsWithoutLegacyLinks() {
        var results by mutableStateOf(
            CatalogSearchResults(
                query = "",
                loading = false,
                ready = true,
                artists = listOf(ArtistCard("ar1", "Кино", null, 24, 4, null, 80, "RU")),
                albums = listOf(AlbumCard("al1", "Группа крови", "Кино", 1988, 11, 0L, null, 50)),
            ),
        )
        var lastQuery = ""
        var playedTrackId: String? = null

        compose.setContent {
            MusixTheme(true) {
                Box(Modifier.size(411.dp, 740.dp)) {
                    HomeScreen(
                        ui = HomeUi(home = HomeFixtures.HOME, searchResults = results),
                        a = HomeActions(
                            searchQuery = { lastQuery = it },
                            playTrack = { playedTrackId = it.id },
                        ),
                    )
                }
            }
        }
        compose.waitForIdle()

        // Tap search icon in header to morph panel open
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.waitForIdle()

        // Legacy button & AI copy are gone
        assertTrue(compose.onAllNodesWithText("Весь поиск →").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Помнишь строчку", substring = true).fetchSemanticsNodes().isEmpty())

        // Type character-by-character and verify cursor stays at end
        val input = compose.onNodeWithTag("catalog-search-input")
        input.performTextInput("З")
        input.performTextInput("в")
        input.performTextInput("е")
        compose.waitForIdle()

        val node = input.fetchSemanticsNode()
        assertEquals("Зве", node.config[SemanticsProperties.EditableText].text)
        assertEquals(TextRange(3), node.config[SemanticsProperties.TextSelectionRange])
        assertEquals("Зве", lastQuery)

        // Transition to progressive loading skeleton
        results = CatalogSearchResults(query = "Зве", loading = true, ready = false)
        compose.waitForIdle()
        compose.onNodeWithTag("catalog-search-skeleton").assertExists()

        // Deliver results smoothly below input and tap a song
        val hitTrack = Track("tr99", "Звезда по имени Солнце", "Кино", emptyList(), "al1", "Звезда по имени Солнце", 1989, null, 225_000L, 1, 1, null, 0L)
        results = CatalogSearchResults(
            query = "Зве",
            loading = false,
            ready = true,
            tracks = listOf(CatalogTrackHit(hitTrack, null)),
        )
        compose.waitForIdle()
        compose.onNodeWithTag("catalog-search-results").assertExists()
        compose.onNodeWithText("Звезда по имени Солнце").performClick()
        compose.waitForIdle()
        assertEquals("tr99", playedTrackId)
    }
}
