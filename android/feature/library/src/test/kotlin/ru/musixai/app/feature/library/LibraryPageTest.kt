package ru.musixai.app.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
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
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import ru.musixai.app.core.data.AlbumSort
import ru.musixai.app.core.designsystem.MusixTheme

/** The library page (2026-12-26): the names of the sections, the shelf, the wall's own heading. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w448dp-h1000dp-xxhdpi")
class LibraryPageTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<Pair<String, Any?>>()

    private fun page(f: FakeLibrary, w: Int = 412, h: Int = 860, dark: Boolean = true): FakeLibrary {
        compose.setContent {
            MusixTheme(dark) {
                Box(Modifier.size(w.dp, h.dp)) {
                    LibraryScreen(f.ui, f, onAlbum = { opened += it to null }, onArtist = {}, onPlaylist = {}, onHistory = {}, onShelfAlbum = { id, from -> opened += id to from }, stats = {})
                }
            }
        }
        compose.waitForIdle()
        return f
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    private fun line(name: String) = compose.onNode(hasContentDescription(name, substring = true) and hasContentDescription("Перейти к группе", substring = true))

    @Test fun top412() { page(FakeLibrary()); shot("library-412") }
    @Test fun top360() { page(FakeLibrary(), w = 360, h = 740); shot("library-360") }
    @Test fun top448Light() { page(FakeLibrary(), w = 448, h = 940, dark = false); shot("library-448-light") }
    @Test fun folded() { page(FakeLibrary(folded = true)); shot("library-folded") }

    @Test fun theShelfOpensOnTheWeatherAlbumAndATapChoosesThenOpens() {
        val f = page(FakeLibrary())
        assertEquals(listOf(1), f.looked)
        compose.onNodeWithText("Под дождь за окном, начни с Ribs").assertIsDisplayed()
        compose.onNodeWithContentDescription("In Rainbows, Radiohead, 2007").performTouchInput { down(centerRight - Offset(6f, 0f)); up() }
        compose.waitForIdle()
        assertTrue("choosing is not opening", opened.isEmpty())
        compose.onNodeWithText("Слышал 4 из 10 песен").assertIsDisplayed()
        compose.onNodeWithContentDescription("In Rainbows, Radiohead, 2007").performTouchInput { down(center); up() }
        compose.waitForIdle()
        assertEquals(listOf<Pair<String, Any?>>("a3" to ShelfCover("a3")), opened)
    }

    @Test fun aFingerSlidesAlongTheShelf() {
        val f = page(FakeLibrary(sky(false)))
        compose.onNodeWithContentDescription("Blonde, Frank Ocean, 2016").performTouchInput { down(center) }
        repeat(28) { compose.onRoot().performTouchInput { moveBy(Offset(30f, 0f)) }; compose.waitForIdle() }
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        assertEquals("every cover on the way was the chosen one", listOf(0, 1, 2, 3, 4), f.looked)
        assertTrue(opened.isEmpty())
    }

    private fun sky(on: Boolean) = LibraryFixtures.shelf(sky = on)

    @Test fun aFoldedShelfUnfolds() {
        page(FakeLibrary(folded = true))
        compose.onNodeWithContentDescription("Развернуть полку", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Под дождь за окном, начни с Ribs").assertIsDisplayed()
    }

    /** The covers come in opaque: none shows through another. */
    @Test fun theShelfComesIn() {
        compose.mainClock.autoAdvance = false
        val f = FakeLibrary()
        compose.setContent {
            MusixTheme(false) {
                Box(Modifier.size(412.dp, 860.dp)) { LibraryScreen(f.ui, f, onAlbum = {}, onArtist = {}, onPlaylist = {}, onHistory = {}, onShelfAlbum = { _, _ -> }, stats = {}) }
            }
        }
        repeat(5) { compose.mainClock.advanceTimeBy(90); shot("shelf-in-$it") }
    }

    /** The same covers fold and unfold; another shelf being gathered veils them at once, its words are places. */
    @Test fun theShelfUnfoldsAndGathersInPlace() {
        compose.mainClock.autoAdvance = false
        val f = FakeLibrary(folded = true)
        compose.setContent {
            MusixTheme(true) {
                Box(Modifier.size(412.dp, 860.dp)) { LibraryScreen(f.ui, f, onAlbum = {}, onArtist = {}, onPlaylist = {}, onHistory = {}, onShelfAlbum = { _, _ -> }, stats = {}) }
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))   // the page was entered a while ago
        f.unfoldShelf(); compose.waitForIdle()
        repeat(4) { compose.mainClock.advanceTimeBy(110); shot("shelf-unfold-$it") }
        compose.mainClock.advanceTimeBy(1_500); shot("shelf-unfold-end")
        f.shelf.value = f.shelf.value.copy(turning = true); compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500); shot("shelf-gathering")
    }

    /** The heading stops under the title; a group chosen in it has its first row right under it. */
    @Test fun aJumpPutsTheGroupUnderTheHeading() {
        val f = page(FakeLibrary())
        val groups = f.ui.albumGroups
        repeat(2) { compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) } }
        compose.waitForIdle()
        shot("library-stuck")
        for (cols in listOf(2, 3, 4)) {
            compose.runOnIdle { f.setAlbumCols(cols) }
            compose.waitForIdle()
            stuckLine().performTouchInput { down(center); up() }
            compose.waitForIdle()
            if (cols == 2) shot("library-groups")
            compose.onNode(hasText(groups[2].name) and isSelectable()).performClick()
            compose.waitForIdle()
            shot("library-jump-$cols")
            line(groups[2].name).assertExists()
            val name = groups[2].items.first().title
            if (cols != 4) {
                val tile = compose.onNodeWithText(name).getBoundsInRoot()
                assertEquals("the first row is right under the heading at $cols", (WallLineStop + WallLineHeight).value, tile.top.value, 1.5f)
            }
        }
    }

    private fun stuckLine() = compose.onAllNodes(hasContentDescription("Перейти к группе", substring = true)).let { it[it.fetchSemanticsNodes().lastIndex] }

    /** Another order while the heading is stuck: the wall starts again under it, the shelf does not come back. */
    @Test fun anotherOrderStartsTheWallUnderItsHeading() {
        val f = page(FakeLibrary())
        repeat(3) { compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) } }
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription("Сортировка и вид")).let { it[it.fetchSemanticsNodes().lastIndex] }.performTouchInput { down(center); up() }
        compose.waitForIdle()
        shot("library-sort")
        compose.onNodeWithText("А–Я").performClick()
        compose.waitForIdle()
        shot("library-az")
        assertEquals(AlbumSort.Title, f.ui.albumSort)
        val first = f.ui.albumGroups.first().items.first().title
        val y = compose.onAllNodesWithText(first).onFirst().getBoundsInRoot().top
        assertTrue("the first album is on the page: $y", y > 100.dp && y < 400.dp)
        assertTrue("the shelf stays away", compose.onAllNodesWithText("Тягучий вечерний соул").fetchSemanticsNodes().isEmpty() ||
            compose.onAllNodesWithText("Тягучий вечерний соул").onFirst().getBoundsInRoot().bottom < 60.dp)
    }

    /** A pinch with the shelf on screen: the shelf stays, the rows end up right under the heading. */
    @Test fun aPinchKeepsTheShelf() {
        val f = page(FakeLibrary())
        compose.onRoot().performTouchInput {
            val y = height * 0.75f
            pinch(Offset(width * 0.1f, y), Offset(width * 0.42f, y), Offset(width * 0.9f, y), Offset(width * 0.58f, y), 300)
        }
        compose.waitForIdle()
        shot("library-pinched")
        assertEquals(3, f.ui.albumCols)
        compose.onNodeWithText("Тягучий вечерний соул").assertIsDisplayed()
        val line = line(f.ui.albumGroups[0].name).getBoundsInRoot()
        val shelf = compose.onNodeWithText("Тягучий вечерний соул").getBoundsInRoot()
        assertTrue("the shelf is over the heading", shelf.bottom < line.top)
        val row = compose.onNodeWithText("Currents").getBoundsInRoot()
        assertEquals("the rows start under the heading", line.bottom.value + 16f, row.top.value, 3f)
    }
}
