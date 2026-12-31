package ru.musixai.app.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.model.Maker
import ru.musixai.app.core.model.NearSong
import ru.musixai.app.core.model.PlayerContext
import ru.musixai.app.core.model.Track

/** The lower part of «О песне»: a group opens in the room of all, the sheet keeps its size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h400dp-xxhdpi")
class CreditsTest {
    @get:Rule val compose = createComposeRule()

    private val played = mutableListOf<String>()
    private val opened = mutableListOf<String>()

    private fun song(id: String) = NearSong(id, "Song $id", "Artist $id", Image("i$id", null, 1, 1, null, emptyMap()))
    private fun maker(name: String, n: Int, artist: String? = null) = Maker(name, artist, null, List(n.coerceAtMost(12)) { song("$name$it") })
    private fun ctx(makers: List<Maker>, samples: List<NearSong> = emptyList(), by: List<NearSong> = emptyList()) = PlayerContext(
        Track("t", "T", "A", emptyList(), null, null, null, null, 1, null, null, null, 0), null, null, emptyList(), emptyList(), emptyList(), makers, samples, by, null, null, false, 0)

    private fun show(c: PlayerContext, dark: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MusixTheme(dark) { Box(Modifier.background(MusixTheme.colors.bg).padding(horizontal = 22.dp)) { Credits(c, { opened += it }, { played += it }, Modifier.testTag("credits")) } }
        }
        settle()
    }

    private fun settle() = compose.mainClock.advanceTimeBy(1_500)
    private fun press(text: String) { compose.onNodeWithText(text, useUnmergedTree = true).performClick(); settle() }
    private fun gone(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).assertIsNotDisplayed()
    private fun there(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
    private fun height() = compose.onNodeWithTag("credits").getUnclippedBoundsInRoot().height
    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    private val rich = ctx(
        listOf(maker("Luis Resto", 22), maker("Jeff Bass", 1), maker("Eminem", 112, "e"), maker("Nobody", 0)),
        listOf(song("s1"), NearSong(null, "Abracadabra", "Steve Miller Band", null), song("s3")), listOf(NearSong(null, "Ode", "X", null)),
    )

    @Test fun aGroupOpensInTheRoomOfAllAndTheOthersComeBack() {
        show(rich)
        val h = height()
        shot("credits-shut")
        press("Luis Resto")
        shot("credits-open")
        assertEquals(h, height())
        there("Song Luis Resto0"); gone("Собрана из"); gone("Её взяли в свои песни")
        press("Jeff Bass")
        assertEquals("from name to name nothing moves", h, height())
        there("Song Jeff Bass0"); gone("Song Luis Resto0")
        press("Продюсеры"); shot("credits-back")
        there("Собрана из"); gone("Song Jeff Bass0")
        assertEquals(h, height())
        press("Собрана из")
        shot("credits-samples")
        there("Steve Miller Band · нет в фонотеке"); gone("Продюсеры")
        assertEquals(h, height())
    }

    @Test fun theOthersAreOnTheirWayInTheMiddle() {
        show(rich, dark = false)
        compose.onNodeWithText("Собрана из", useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(130); shot("credits-moving")
        settle(); shot("credits-light")
    }

    @Test fun moreSongsComeInTheSamePlaces() {
        show(rich)
        press("Luis Resto")
        val h = height()
        val fit = (0..11).count { i -> runCatching { there("Song Luis Resto$i") }.isSuccess }
        press("ещё ${12 - fit}")
        gone("Song Luis Resto0"); there("Song Luis Resto$fit")
        assertEquals(h, height())
        press("Song Luis Resto$fit")
        assertEquals(listOf("Luis Resto$fit"), played)
    }

    @Test fun aSecondPressOnAnArtistOfTheLibraryOpensTheirPage() {
        show(rich)
        press("Eminem"); assertTrue(opened.isEmpty())
        press("Eminem"); assertEquals(listOf("e"), opened)
        press("и ещё 1"); there("Nobody")
    }

    @Test fun oneProducerAloneStillShowsThree() {
        show(ctx(listOf(maker("Rich Costey", 33))))
        press("Продюсер")
        shot("credits-one")
        (0..2).forEach { there("Song Rich Costey$it") }
        gone("Song Rich Costey3")
    }

    @Test fun manyProducersKeepToTwoLines() {
        show(ctx(List(23) { maker("Producer $it", if (it < 9) 9 - it else 0) }, listOf(song("s1"), song("s2"))))
        shot("credits-many")
        assertTrue("${height()}", height() <= 170.dp)
    }

    @Test fun theNamesLeaveAPlaceForTheRest() {
        assertEquals(3, namesThatFit(listOf(50, 50, 50), 40, 200, 10, 1))
        assertEquals(2, namesThatFit(listOf(50, 50, 50), 40, 170, 10, 1, hidden = 3))
        assertEquals(1, namesThatFit(listOf(500, 50), 40, 100, 10, 1))
    }

    @Test fun nothingKnownNothingShown() = assertTrue(creditGroups(emptyList(), emptyList(), emptyList()).isEmpty())
}
