package ru.musixai.app.feature.library

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.musixai.app.core.model.Shelf

@OptIn(ExperimentalCoroutinesApi::class)
class ShelfVisitsTest {
    private class Source(var made: () -> Shelf? = { null }) : ShelfSource {
        override var done = 0
        var seen = 0
        override fun markSeen(id: Int) { seen = id }
        override fun markDone(id: Int) { done = id }
        override suspend fun refresh() = Unit
        override suspend fun next() = made()
    }

    private val one = LibraryFixtures.shelf(1)
    private val two = LibraryFixtures.shelf(2)
    private fun TestScope.visits(s: Source) = ShelfVisits(s, backgroundScope)

    @Test fun aNewShelfWaitsWhileTheListenerReads() = runTest {
        val v = visits(Source())
        v.arrived(one); v.enter()
        advanceTimeBy(1_000); v.arrived(two)
        assertEquals("the first seconds may still take it", 2, v.ui.value.shelf?.id)
        advanceTimeBy(5_000); v.arrived(LibraryFixtures.shelf(3))
        assertEquals("then it stays", 2, v.ui.value.shelf?.id)
        v.leave(); v.enter()
        assertEquals("the next visit has it", 3, v.ui.value.shelf?.id)
    }

    @Test fun textsComeIntoTheSameShelf() = runTest {
        val v = visits(Source())
        v.arrived(LibraryFixtures.shelf(1, texts = false)); v.enter(); advanceTimeBy(5_000)
        v.arrived(one)
        assertFalse(v.ui.value.shelf!!.writing)
    }

    @Test fun lookedThroughItFoldsFromTheNextVisit() = runTest {
        val s = Source()
        val v = visits(s)
        v.arrived(one); v.enter()
        v.looked(0)
        assertEquals(1, s.seen); assertEquals(0, s.done)
        (1..4).forEach(v::looked)
        assertEquals(1, s.done)
        assertFalse("not under the eyes", v.ui.value.folded)
        v.leave(); v.enter()
        assertTrue(v.ui.value.folded)
        v.unfold(); assertFalse(v.ui.value.folded)
        v.leave(); v.arrived(two); v.enter()
        assertFalse("a new shelf stands open", v.ui.value.folded)
    }

    @Test fun anAskedForShelfComesAtOnceAndAFailureKeepsTheOld() = runTest {
        val s = Source { two }
        val v = visits(s)
        v.arrived(one); v.enter(); advanceTimeBy(5_000)
        v.next {}; assertTrue(v.ui.value.turning); runCurrent()
        assertEquals(2, v.ui.value.shelf?.id); assertFalse(v.ui.value.turning)
        s.made = { error("offline") }
        var failed = false
        v.next { failed = true }; runCurrent()
        assertTrue(failed); assertEquals(2, v.ui.value.shelf?.id); assertFalse(v.ui.value.turning)
    }
}
