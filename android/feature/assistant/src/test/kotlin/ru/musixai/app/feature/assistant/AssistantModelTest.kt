package ru.musixai.app.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.data.AsxHint
import ru.musixai.app.core.data.AsxHome
import ru.musixai.app.core.data.AsxHomeCard
import ru.musixai.app.core.data.AsxOrbitItem
import ru.musixai.app.core.data.AsxSampleHook
import ru.musixai.app.core.model.Weather
import ru.musixai.app.core.player.PlayerState

class AssistantModelTest {
    @Test fun activeSongDetectionDistinguishesPlayingRecentAndStale() {
        val now = 10_000_000L
        assertFalse(PlayerState(trackId = null).hasActiveSong(now))
        assertTrue(PlayerState(trackId = "t1", isPlaying = true, lastActiveAtMs = 0L).hasActiveSong(now))
        // Paused 10 minutes ago → still active
        assertTrue(PlayerState(trackId = "t1", isPlaying = false, lastActiveAtMs = now - 10 * 60_000L).hasActiveSong(now))
        // Paused 45 minutes ago → quiet mode
        assertFalse(PlayerState(trackId = "t1", isPlaying = false, lastActiveAtMs = now - 45 * 60_000L).hasActiveSong(now))
        // Restored cold session (never played) → quiet mode
        assertFalse(PlayerState(trackId = "t1", isPlaying = false, lastActiveAtMs = 0L).hasActiveSong(now))
    }

    @Test fun quickTilesAdaptToActiveSongVsQuiet() {
        val home = AsxHome(
            orbit = listOf(AsxOrbitItem("Хиты Jay-Z", "playlist", AsxHint("hits", artistSlug = "jay-z"))),
        )
        val active = buildQuickTiles(
            activeSong = ActiveSongInfo("t1", "Power", "Kanye West", isPlaying = true, producer = "S1"),
            home = home, hour = 15, weather = Weather("snow", -2.0),
        )
        assertEquals(listOf("Ещё такого", "Продюсер", "Лучшее"), active.map { it.title })
        assertEquals("S1", active[1].subtitle)

        val noProducer = buildQuickTiles(
            activeSong = ActiveSongInfo("t1", "Stronger", "Kanye West", isPlaying = true, producer = null, hasSamples = true),
            home = home, hour = 15, weather = null,
        )
        assertEquals("Сэмплы", noProducer[1].title)

        val quiet = buildQuickTiles(
            activeSong = null, home = home, hour = 15, weather = Weather("snow", -2.0),
        )
        assertEquals(listOf("Настроение", "Хиты", "По строчке"), quiet.map { it.title })
        assertEquals("под снег", quiet[0].subtitle)
        assertEquals("Jay-Z", quiet[1].subtitle)
        assertTrue(quiet[2].action is QuickAction.FocusMode)
    }

    @Test fun deckDropsExcludedKindsAndInterleavesFiveFormats() {
        val home = AsxHome(
            orbit = listOf(AsxOrbitItem("Песня, где поётся «waking up to ash and dust»", "lyrics_search", AsxHint("lyrics"))),
            cards = listOf(
                AsxHomeCard("producer", "Продюсер", "Max Martin", "x", null, null, 5, 3, null, emptyList(), "a", "playlist", null),
                AsxHomeCard("story", "Рекорд", "Bad", "record", null, null, null, null, null, emptyList(), "a", "general", null),
                AsxHomeCard("forgotten", "Давно не звучит", "Muse", "30", null, null, null, null, null, emptyList(), "a", "playlist", null),
                AsxHomeCard("name", "Откуда название", "Fall Out Boy", "Откуда название Fall Out Boy?", null, null, null, null, null, emptyList(), "Откуда название Fall Out Boy?", "general", AsxHint("about_artist", artistSlug = "fall-out-boy")),
                AsxHomeCard("year", "Юбилей в этом году", "The Blueprint", "25 лет · 2001", "Jay-Z", 25, null, null, null, emptyList(), "История The Blueprint", "general", null),
                AsxHomeCard("guest", "Гость", "Lil Wayne", "на фитах", null, null, 5, 4, null, emptyList(), "Песни Lil Wayne", "playlist", null),
            ),
        )
        val samples = listOf(
            AsxSampleHook("relation", "объясни: x", "fact", "Stronger сэмплирует Daft Punk", null, "сэмплирует", "general", "t1", "Stronger", "Kanye", null, "HBFS", "Daft Punk", null),
        )
        val deck = buildDeck(home, samples)
        assertEquals(5, deck.size)
        assertTrue(deck[0] is DeckCard.NameOrigin)
        assertTrue(deck[1] is DeckCard.Anniversary)
        assertTrue(deck[2] is DeckCard.Guest)
        assertTrue(deck[3] is DeckCard.LyricHook)
        assertTrue(deck[4] is DeckCard.SampleLink)
    }
}
