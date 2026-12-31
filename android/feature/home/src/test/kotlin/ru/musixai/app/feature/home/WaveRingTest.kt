package ru.musixai.app.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The ring as a thing: it follows the finger, runs on, falls into a place, and says each choice once. */
class WaveRingTest {
    private val chosen = mutableListOf<Pair<Int, Int>>()
    private val felt = mutableListOf<RingFeel>()
    private var closed = 0
    private var now = 0L

    private fun ring(reduced: Boolean = false) = WaveRing(reduced, 1, 0).apply {
        place = RingPlace(200f, 300f, 1f, listOf(50f, 140f, 230f, 330f).map { RingPlace.Word(it, 60f) })
        onChoose = { w, m -> chosen += w to m }
        onFeel = { felt += it }
        onAway = { closed++ }
        open(true)
        rest(this)
    }

    private fun rest(r: WaveRing): Int { var n = 0; while (r.step(1 / 60f) && n < 1200) n++; return n }

    /** Around the band from [from], by [by] radians, in [ms]. */
    private fun turn(r: WaveRing, from: Double, by: Double, ms: Int, radius: Float = 110f) {
        fun x(a: Double) = 200f + radius * cos(a).toFloat()
        fun y(a: Double) = 300f + radius * sin(a).toFloat()
        r.down(x(from), y(from))
        val steps = ms / 16
        for (i in 1..steps) { now += 16; r.move(x(from + by * i / steps), y(from + by * i / steps), now, 6f); r.step(1 / 60f) }
        r.up(now)
    }

    @Test fun aSlowQuarterToTheLeftBringsTheNextName() {
        val r = ring()
        turn(r, -PI / 2, -PI / 2, 900)
        rest(r)
        assertEquals(listOf(2 to 0), chosen)
        assertEquals(2f, r.what.x, .001f)
        assertTrue("it was felt: $felt", RingFeel.Detent in felt && RingFeel.Notch in felt)
    }

    @Test fun aThrowRunsOnAndFallsIntoAPlace() {
        val r = ring()
        turn(r, -PI / 2, -2.2, 96)
        val let = r.what.x
        val frames = rest(r)
        assertTrue("it ran on for $frames frames", frames > 45)
        assertEquals("whole places only", r.what.x, Math.round(r.what.x).toFloat(), .001f)
        assertTrue("within its four: ${r.what.x}", r.what.x in 0f..3f)
        assertEquals(r.chosenWhat, r.what.x.toInt())
        assertTrue("one word a throw: $chosen, let go at $let", chosen.size <= 1)
    }

    @Test fun aTapOnANameBringsItToTheWindow() {
        val r = ring()
        r.down(310f, 300f); r.up(10)  // on the right: the next one
        rest(r)
        assertEquals(listOf(2 to 0), chosen)
        r.down(200f, 410f); r.up(400)  // at the bottom: the one across
        rest(r)
        assertEquals(0, r.chosenWhat)
    }

    @Test fun aFingerStopsARunningRing() {
        val r = ring()
        turn(r, -PI / 2, -2.6, 80)
        repeat(4) { r.step(1 / 60f) }
        assertTrue(abs(r.what.v) > 1f)
        r.down(200f, 190f); r.up(now + 30)
        rest(r)
        assertEquals(r.chosenWhat, r.what.x.toInt())
    }

    @Test fun theMoodIsTappedOrLedAndStaysWithinItsWords() {
        val r = ring()
        r.down(230f, 355f + 125f); r.up(5)
        rest(r)
        assertEquals(listOf(1 to 2), chosen)
        r.down(230f, 480f)
        for (i in 1..10) { now += 16; r.move(230f + i * 40f, 480f, now, 6f); r.step(1 / 60f); assertTrue("${r.mood.x}", r.mood.x < 3.4f) }
        r.up(now)
        rest(r)
        assertEquals(1 to 3, chosen.last())
        assertEquals(3f, r.mood.x, .001f)
    }

    @Test fun anEmptyPlaceClosesAndADragOverItDoesNot() {
        val r = ring()
        r.down(20f, 40f); r.up(5)
        assertEquals(1, closed)
        r.down(20f, 40f); r.move(90f, 60f, 20, 6f); r.up(40)
        assertEquals(1, closed)
    }

    @Test fun aChoiceMadeElsewhereTurnsItSilently() {
        val r = ring()
        r.show(3, 1)
        rest(r)
        assertEquals(3f, wrap(r.what.x, 4), .001f)
        assertEquals(1f, r.mood.x, .001f)
        assertTrue(chosen.isEmpty()); assertTrue(felt.isEmpty())
    }

    @Test fun withoutMotionItIsThereAtOnce() {
        val r = ring(reduced = true)
        r.pickWhat(0); r.pickMood(3)
        assertEquals(0f, wrap(r.what.x, 4), .001f); assertEquals(3f, r.mood.x, .001f)
        rest(r)
        assertFalse(r.step(1 / 60f))
    }
}
