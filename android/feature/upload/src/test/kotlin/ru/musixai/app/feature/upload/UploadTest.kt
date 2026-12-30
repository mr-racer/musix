package ru.musixai.app.feature.upload

import org.junit.Assert.*
import org.junit.Test
import ru.musixai.app.core.data.UploadStatus

class UploadTest {
    private val pending = Song("music.flac", 100, phase = Phase.Sound, upload = "pending", percent = 100)

    @Test fun allBytesSentDoesNotMeanIndexed() {
        assertFalse(pending.ready)
        assertFalse(pending.apply(UploadStatus("pending", "sound", null)).ready)
        assertTrue(pending.apply(UploadStatus("pending", "facts", null)).ready)
        assertTrue(pending.apply(UploadStatus("pending", "done", null)).ready)
        assertTrue(pending.copy(phase = Phase.Duplicate).ready)
    }

    @Test fun processingErrorsAreActionable() {
        val failure = pending.apply(UploadStatus("pending", "error", "mismatch"))
        assertFalse(failure.ready)
        assertEquals(Phase.Error, failure.phase)
        assertTrue(failure.label.contains("заново"))
    }
}
