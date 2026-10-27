package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSearchRetryPolicyTest {
    @Test
    fun blankSearchResultRestartsTheSearchSession() {
        assertTrue(BiliSearchRetryPolicy.shouldRestartSessionAfterBlankResult())
    }
}
