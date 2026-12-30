package ru.musixai.app.feature.auth

import org.junit.Assert.*
import org.junit.Test
import ru.musixai.app.core.data.Registration

class LoginTest {
    private val open = AuthUi(register = true, registration = Registration.Open, checking = false,
        email = "test@example.com", password = "abcdefgh")

    @Test fun openRegistrationNeedsNoCode() {
        assertNull(open.problem())
        assertFalse(open.needsInvite)
        assertNotNull(open.copy(password = "short").problem())
        assertNotNull(open.copy(email = "test@").problem())
    }

    @Test fun invitationIsOnlyForRegistration() {
        val invite = open.copy(registration = Registration.Invite)
        assertTrue(invite.needsInvite)
        assertNotNull(invite.problem())
        assertNull(invite.copy(invite = "aBcd0123-_ef").problem())
        assertNull(invite.copy(register = false, password = "short").problem())
    }
}
