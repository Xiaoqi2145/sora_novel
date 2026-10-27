package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertTrue
import org.junit.Test

class Wenku8TimeoutsTest {

    @Test
    fun readTimeoutStaysBoundedOnHealthySlowConnections() {
        // The site is routinely reachable in about one second. Keep a bounded
        // margin for a slow mobile network without letting one stalled request
        // monopolise the UI for a minute.
        assertTrue(Wenku8Timeouts.READ_SECONDS in 15L..30L)
        assertTrue(Wenku8Timeouts.CALL_SECONDS in 25L..45L)
    }
}
