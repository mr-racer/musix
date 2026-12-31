package ru.musixai.app.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.musixai.app.core.player.QueueEntry

class UpNextTest {
    private fun q(vararg ids: String) = ids.mapIndexed { i, id -> QueueEntry(i, id, id, "", null) }

    /** A removed song leaves the keys of the others as they were: their rows and covers stay. */
    @Test fun keysOutliveARemoval() {
        val all = upNext(q("a", "b", "a", "c")).map { it.key }
        assertEquals(4, all.toSet().size)
        assertEquals(all - all[1], upNext(q("a", "a", "c")).map { it.key })
    }
}
