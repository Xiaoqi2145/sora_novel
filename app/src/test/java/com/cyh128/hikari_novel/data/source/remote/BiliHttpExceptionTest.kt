package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliHttpExceptionTest {
    @Test
    fun accessDenialIsReportedAsANetworkRestrictionNotAParseFailure() {
        val error = BiliHttpException(403)
        assertTrue(error.isAccessDenied)
        assertTrue(error.message!!.contains("403"))
        assertTrue(error.message!!.contains("拒绝访问"))
    }

    @Test
    fun rateLimitKeepsTheServerRetryHint() {
        val error = BiliHttpException(429, retryAfterMillis = 3_000L)
        assertFalse(error.isAccessDenied)
        assertEquals(3_000L, error.retryAfterMillis)
        assertTrue(error.message!!.contains("429"))
    }

    @Test
    fun otherCodesFallBackToThePlainHttpMessage() {
        val error = BiliHttpException(404)
        assertFalse(error.isAccessDenied)
        assertEquals("HTTP 404", error.message)
    }
}
