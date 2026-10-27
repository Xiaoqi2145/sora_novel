package com.cyh128.hikari_novel.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderNodeHostCandidatesTest {
    @Test
    fun preferredHostComesFirstAndTheOtherHostFollows() {
        assertEquals(
            listOf("www.wenku8.net", "www.wenku8.cc"),
            ReaderNodeHost.candidates(ReaderNodeHost.FALLBACK)
        )
        assertEquals(
            listOf("www.wenku8.cc", "www.wenku8.net"),
            ReaderNodeHost.candidates(ReaderNodeHost.WORKING)
        )
    }

    @Test
    fun emptyPreferenceKeepsTheStoredDefaultFirst() {
        assertEquals(
            listOf("www.wenku8.cc", "www.wenku8.net"),
            ReaderNodeHost.candidates("")
        )
    }
}
