package ru.musixai.app.core.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

class RegistrationCheckTest {
    @Test fun registrationUsesTheServerWireFormat() = runTest {
        val token = "test.registration"
        val nonce = registrationNonce(token, 9, 60)
        val digest = MessageDigest.getInstance("SHA-256").digest("$token:$nonce".encodeToByteArray())
        assertEquals(0, digest[0].toInt())
        assertEquals(0, digest[1].toInt() and 128)
    }
}
