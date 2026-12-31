package ru.musixai.app.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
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
import ru.musixai.app.core.designsystem.LocalBottomChromeHeight
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.model.CatalogSearchResults
import kotlin.math.abs

/** The home as it loads (the owner, 2026-12-31: «появляются вразнобой и резко»): the places are held, nothing jumps. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h915dp-xxhdpi")
class HomeArrivalTest {
    @get:Rule val compose = createComposeRule()

    private var ui by mutableStateOf(HomeUi())

    private fun show(chrome: Int = 0, actions: HomeActions = HomeActions()) = compose.setContent {
        MusixTheme(true) { Box(Modifier.size(411.dp, 880.dp)) { CompositionLocalProvider(LocalBottomChromeHeight provides chrome.dp) { HomeScreen(ui, actions) } } }
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/home-arrival-$name.png")
    private fun orb() = compose.onNodeWithTag("home-orb").getBoundsInRoot().let { (it.top + it.bottom).value / 2 }

    @Test fun theOrbStaysWhereItIsWhileTheHomeLands() {
        compose.mainClock.autoAdvance = false
        show(chrome = 150)
        compose.mainClock.advanceTimeBy(700)
        shot("waiting")
        val before = orb()
        ui = HomeUi(home = HomeFixtures.HOME)
        var was = before
        for (i in 0 until 60) {
            compose.mainClock.advanceTimeBy(32)
            if (i == 5) shot("landing")
            val now = orb()
            assertTrue("a step of ${now - was} dp at frame $i", abs(now - was) < 4f)
            was = now
        }
        shot("landed")
        assertTrue("the orb moved from $before to $was", abs(was - before) < 24f)
        assertEquals(1, compose.onAllNodesWithTag("home-ticket").fetchSemanticsNodes().size)
    }

    /** The ring opens around the orb and the home stays: nothing of it goes under the bars, a touch does what it lands on. */
    @Test fun theRingOpensAroundTheOrbAndTheHomeStays() {
        val done = mutableListOf<String>()
        ui = HomeUi(home = HomeFixtures.HOME)
        show(chrome = 150, HomeActions(orb = { done += "orb" }, tune = { ui = ui.copy(tune = ui.tune.copy(open = true)) },
            closeTune = { ui = ui.copy(tune = ui.tune.copy(open = false)); done += "close" },
            wave = { f, m -> ui = ui.copy(tune = ui.tune.copy(familiarity = f, sound = m)); done += "$f/$m" }))
        compose.onNodeWithTag("home-capsule").performClick()
        compose.waitForIdle()
        shot("ring")
        val band = compose.onNodeWithTag("wave-band").getBoundsInRoot()
        val words = compose.onNodeWithText("Живой звук").getBoundsInRoot()
        val vibes = compose.onNodeWithTag("home-vibes").getBoundsInRoot()
        val hero = compose.onNodeWithTag("home-hero").getBoundsInRoot()
        assertTrue("the ring $band and the words $words stand in the hero $hero", band.top >= hero.top - 1.dp && words.bottom <= vibes.top + 14.dp)
        assertTrue("it stays large enough: ${band.right - band.left}", band.right - band.left > 190.dp)

        fun tap(x: Dp, y: Dp) { compose.onNodeWithTag("wave-ring").performTouchInput { click(Offset(x.toPx(), y.toPx())) }; compose.waitForIdle() }
        val x = (band.left + band.right) / 2
        val y = (band.top + band.bottom) / 2
        val b = compose.onNodeWithText("Бодрое").getBoundsInRoot()
        tap((b.left + b.right) / 2, (b.top + b.bottom) / 2)
        assertEquals(listOf("mix/energetic"), done)
        tap(band.right - 14.dp, y)  // the next name on the band
        assertEquals("rediscover/energetic", done.last())
        shot("ring-set")
        tap(x, y)  // through the ring's hole: the orb itself
        assertEquals("orb", done.last())
        tap(40.dp, 640.dp)  // over the ticket: an empty place
        assertEquals("close", done.last())
        shot("ring-closed")
        assertEquals(0, compose.onAllNodesWithTag("wave-band").fetchSemanticsNodes().size)
    }

    /** A small phone: the hero is too low for the ring, the neighbours give it their room. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
    fun onASmallPhoneTheRingTakesTheRoomItNeeds() {
        ui = HomeUi(home = HomeFixtures.HOME, tune = Tune(open = true, familiarity = "unfamiliar", sound = "live"))
        compose.setContent { MusixTheme(false) { Box(Modifier.size(360.dp, 640.dp)) { CompositionLocalProvider(LocalBottomChromeHeight provides 142.dp) { HomeScreen(ui, HomeActions()) } } } }
        compose.waitForIdle()
        shot("ring-small")
        val band = compose.onNodeWithTag("wave-band").getBoundsInRoot()
        val words = compose.onNodeWithText("Живой звук").getBoundsInRoot()
        assertTrue("$band", band.right - band.left > 185.dp && band.left >= 0.dp && band.top >= 40.dp)
        assertTrue("the words end at ${words.bottom}, the bars begin at 498", words.bottom <= 498.dp)
        assertTrue("${words.right}", words.right <= 360.dp)
    }

    @Test fun theLibraryIsATabAndANewAccountIsOfferedNothing() {
        ui = HomeUi(home = HomeFixtures.HOME, searchResults = CatalogSearchResults(ready = true))
        show()
        assertEquals(0, compose.onAllNodesWithContentDescription("Библиотека").fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.waitForIdle()
        shot("search-new")
        assertEquals(0, compose.onAllNodesWithText("ЧАЩЕ ВСЕГО СЛУШАЕШЬ").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithTag("catalog-search-results").fetchSemanticsNodes().size)
    }
}
