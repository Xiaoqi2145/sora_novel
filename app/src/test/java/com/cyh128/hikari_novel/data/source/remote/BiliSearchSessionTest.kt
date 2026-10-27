package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSearchSessionTest {
    @Test
    fun capturesHttpCookieAndJavascriptCookie() {
        val session = BiliSearchSession()

        session.capture("jieqiSearchCss=abc; Path=/; HttpOnly")
        session.captureScript(
            """document.cookie="jieqiSearchJs=def; path=/; secure""""
        )
        session.capture("jieqiSearchTicket=ticket.sig; Path=/; HttpOnly")

        assertTrue(session.has("jieqiSearchCss"))
        assertTrue(session.has("jieqiSearchJs"))
        assertEquals(
            "jieqiSearchCss=abc; jieqiSearchJs=def; jieqiSearchTicket=ticket.sig",
            session.header()
        )
    }

    @Test
    fun expiryRemovesCookie() {
        val session = BiliSearchSession()
        session.capture("jieqiSearchTicket=value; Max-Age=3600")
        session.capture("jieqiSearchTicket=; Max-Age=0")

        assertFalse(session.has("jieqiSearchTicket"))
    }

    @Test
    fun snapshotIsIndependentOfLiveSession() {
        val session = BiliSearchSession()
        session.put("a", "1")
        val snapshot = session.snapshot()

        session.put("a", "2")

        assertEquals("1", snapshot["a"])
    }
}
