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
    fun guardCookiesCanBeReusedWithoutConsumedTicket() {
        assertFalse(BiliSearchConfig.isReusable(mapOf("jieqiSearchCss" to "css")))
        assertTrue(
            BiliSearchConfig.isReusable(
                mapOf(
                    "jieqiSearchCss" to "css",
                    "jieqiSearchJs" to "js"
                )
            )
        )
    }

    @Test
    fun persistenceDropsSingleUseTicket() {
        val cookies = mapOf(
            "night" to "0",
            "jieqiSearchCss" to "css",
            "jieqiSearchJs" to "js",
            "jieqiSearchTicket" to "ticket"
        )

        val reusable = BiliSearchConfig.reusableCookies(cookies)

        assertEquals(mapOf("night" to "0", "jieqiSearchCss" to "css", "jieqiSearchJs" to "js"), reusable)
        assertFalse(reusable.containsKey("jieqiSearchTicket"))
    }

    @Test
    fun legacyPersistedTicketIsIgnoredWhenRestoring() {
        val restored = BiliSearchConfig.decodeReusableCookieHeader(
            "night=0; jieqiSearchCss=css; jieqiSearchJs=js; jieqiSearchTicket=stale"
        )

        assertEquals(mapOf("night" to "0", "jieqiSearchCss" to "css", "jieqiSearchJs" to "js"), restored)
    }
}
