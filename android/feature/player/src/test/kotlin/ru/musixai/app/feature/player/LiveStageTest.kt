package ru.musixai.app.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.model.StageFrames

class LiveStageTest {
    private val stems = listOf("kick", "snare", "hats")

    /** 20 s of frames: [cell] gives a stem's half-dB level and pan (−100…100) at a frame. */
    private fun frames(cell: (Int, Int) -> Pair<Int, Int>): StageFrames {
        val n = 200
        val data = ByteArray(n * stems.size * 2)
        for (f in 0 until n) for (s in stems.indices) {
            val (level, pan) = cell(f, s)
            data[(f * stems.size + s) * 2] = level.toByte()
            data[(f * stems.size + s) * 2 + 1] = pan.toByte()
        }
        return StageFrames(10, stems, n, data)
    }

    private fun part(stem: String) = Part(stem, stem, 0f, 0.3f, 1f, 0, false, "", null, stem)

    /** Plays seconds 5…10 at 60 fps and returns the lowest and the highest place of part [p]. */
    private fun swing(live: LiveStage, p: Int): Pair<Float, Float> {
        var lo = 1f; var hi = -1f
        for (i in 0 until 300) {
            live.step(5f + i / 60f, 1000f / 60, playing = true, nowMs = i * 16L)
            if (i > 60) { lo = minOf(lo, live.pan[p]); hi = maxOf(hi, live.pan[p]) }
        }
        return lo to hi
    }

    @Test fun aSoundAlternatingBetweenTheEarsReachesBothSides() {
        // 0.3 s left, 0.3 s right: the 420 ms follower showed a third of it
        val st = frames { f, s -> if (s == 2) -20 to (if (f / 3 % 2 == 0) -80 else 80) else -10 to 0 }
        val (lo, hi) = swing(LiveStage(st, listOf(part("hats"), part("drums"))), 0)
        assertTrue("$lo…$hi", hi - lo > 1.1f)
    }

    @Test fun theKitStandsWhereItsLouderPieceSounds() {
        val st = frames { _, s -> when (s) { 0 -> 0 to 0; 1 -> -40 to 100; else -> -20 to -90 } }
        val live = LiveStage(st, listOf(part("hats"), part("drums")))
        val (lo, hi) = swing(live, 1)
        assertEquals(0f, lo, 0.05f); assertEquals(0f, hi, 0.05f)   // the quiet snare barely pulls, the hats not at all
    }

    @Test fun quietCymbalsStandOnTheStage() {
        val quiet = FloatArray(200) { -41f }
        assertEquals(null, lifeFromDb(quiet, 10))
        val st = frames { _, s -> if (s == 2) -82 to 0 else 0 to 0 }
        assertTrue(life(st, 2) != null)
    }
}
