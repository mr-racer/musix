package ru.musixai.app.feature.imports

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class ImportTest {
    private val active = ImportUi(step = Step.Importing, job = "current", total = 5)
    private fun event(type: String, state: String, job: String = "current") = buildJsonObject {
        put("type", type)
        put("state", state)
        put("job", job)
        put("done", 4)
    }
    @Test fun onlyOurJobCanUpdateTheCount() {
        assertEquals(active, active.event(event("job.progress", "running", "old")))
        assertEquals(4, active.event(event("job.progress", "running")).done)
    }
    @Test fun completionReleasesAnInFlightManualCheck() {
        val checking = active.copy(busy = true, quiet = true)
        val ready = checking.event(event("job.done", "done"))
        assertEquals(Step.Verify, ready.step)
        assertFalse(ready.busy)
        assertFalse(checking.event(event("job.done", "error")).busy)
    }
    @Test fun completionNeedsVerificationAndFailureOffersRetry() {
        assertEquals(Step.Verify, active.event(event("job.done", "done")).step)
        val failed = active.event(event("job.done", "error"))
        assertEquals(Step.Playlists, failed.step)
        assertTrue(failed.error!!.contains("Яндекс"))
    }
}
