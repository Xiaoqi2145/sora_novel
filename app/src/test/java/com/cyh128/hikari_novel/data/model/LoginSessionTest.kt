package com.cyh128.hikari_novel.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginSessionTest {
    private val now = 1_000L

    @Test
    fun validUnexpiredSessionCanBeUsed() {
        assertTrue(
            LoginSession.isUsable(
                username = "reader",
                password = "secret",
                cookie = "jieqiUserInfo=session",
                expiresAt = now + 1,
                now = now
            )
        )
    }

    @Test
    fun anonymousAndPartialSessionsAreRejected() {
        assertFalse(LoginSession.isUsable(null, null, null, null, now))
        assertFalse(LoginSession.isUsable("", "secret", "cookie", now + 1, now))
        assertFalse(LoginSession.isUsable("reader", "secret", "", now + 1, now))
    }

    @Test
    fun expiredSessionRequiresLoginAgain() {
        assertFalse(
            LoginSession.isUsable(
                username = "reader",
                password = "secret",
                cookie = "jieqiUserInfo=session",
                expiresAt = now,
                now = now
            )
        )
    }
}
