package ru.musixai.app.core.designsystem.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The assistant's weather (2026-12-30): what the owner asked of it, as numbers. */
class WeatherEngineTest {
    private fun engine(kind: Falling) = WeatherEngine(Random(7)).apply {
        this.kind = kind; width = 390f; height = 520f
        bar = WeatherBar(20f, 330f, 350f, 56f); ball = WeatherBall(195f, 122f, 62f)
    }
    private fun WeatherEngine.run(seconds: Float, each: (Int) -> Unit = {}) { val n = (seconds * 60).toInt(); for (i in 0 until n) { step(1f / 60, i * 16L); each(i) } }

    @Test fun snowLiesOnTheBarAndDoesNotOutgrowItsDepth() {
        val e = engine(Falling.Snow)
        e.run(120f)
        assertTrue("some snow lies", e.depth.average() > 1.0)
        assertTrue("deepest ${e.depth.max()}", e.depth.max() < e.deep * 1.7f)
        assertTrue("the round ends stay bare", e.depth.first() < .1f && e.depth.last() < .1f)
    }

    @Test fun nothingDisappearsInSight() {
        val e = engine(Falling.Snow)
        e.run(10f)
        var before = emptyList<WeatherEngine.Fall>()
        var lost = 0
        e.run(20f) {
            val now = e.fall.toSet()
            for (p in before) if (p !in now) {
                val bar = e.bar!!
                val lay = p.x in bar.x..bar.x + bar.w && p.y in bar.y - 22..bar.y + 40
                val left = p.y > e.height || p.x < -40 || p.x > e.width + 40
                if (!lay && !left) lost++
            }
            before = e.fall.toList()
        }
        assertEquals(0, lost)
    }

    @Test fun aSwipeClearsThePileAndTheSnowKeepsItsWay() {
        val e = engine(Falling.Snow)
        e.run(60f)
        val pile = e.depth.sum()
        for (i in 0..30) { e.touch(40f + i * 10f, 330f, i * 16L); e.step(1f / 60, i * 16L) }
        val flying = e.bits.filter { it.snow }
        e.lift()
        assertTrue("moved ${e.depth.sum()} of $pile", e.depth.sum() < pile * .7f)
        assertTrue("thrown along the swipe", flying.isNotEmpty() && flying.map { it.vx }.average() > 40)
    }

    @Test fun aClearSkyComesToRest() {
        val e = engine(Falling.Rain)
        e.run(5f)
        e.kind = Falling.None
        e.run(40f)
        assertTrue("falls ${e.fall.size}, bits ${e.bits.size}, beads ${e.beads.size}", e.still)
    }
}
