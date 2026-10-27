package com.cyh128.hikari_novel.data.source.local.mmkv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSearchConfigTest {
    @Test
    fun cookieHeaderRoundTrips() {
        val cookies = linkedMapOf(
            "night" to "0",
            "jieqiSearchCss" to "css",
            "jieqiSearchJs" to "js",
            "jieqiSearchTicket" to "ticket"
        )

        val header = BiliSearchConfig.encodeCookieHeader(cookies)
        val decoded = BiliSearchConfig.decodeCookieHeader(header)

        assertEquals(cookies, decoded)
    }

    @Test
    fun onlyCompleteSessionsAreReusable() {
        assertFalse(BiliSearchConfig.isReusable(mapOf("jieqiSearchCss" to "css")))
        assertTrue(
            BiliSearchConfig.isReusable(
                mapOf(
                    "jieqiSearchCss" to "css",
                    "jieqiSearchJs" to "js",
                    "jieqiSearchTicket" to "ticket"
                )
            )
        )
    }
}
