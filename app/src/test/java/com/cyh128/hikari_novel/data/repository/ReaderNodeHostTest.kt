package com.cyh128.hikari_novel.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderNodeHostTest {

    @Test
    fun theDefaultHostIsLeftAlone() {
        assertEquals(ReaderNodeHost.WORKING, ReaderNodeHost.migrate(ReaderNodeHost.WORKING))
    }

    @Test
    fun theOldSlowDefaultMovesToTheFastHost() {
        assertEquals(ReaderNodeHost.WORKING, ReaderNodeHost.migrateDefault(ReaderNodeHost.FALLBACK))
        assertEquals(ReaderNodeHost.WORKING, ReaderNodeHost.migrateDefault(""))
        assertEquals(
            "www.example.invalid",
            ReaderNodeHost.migrateDefault("www.example.invalid")
        )
    }

    @Test
    fun anUnknownHostIsNotRewritten() {
        // A host typed in by hand is the user's own choice; the migration only
        // recognises the one value the old rewrite produced.
        assertEquals("www.example.invalid", ReaderNodeHost.migrate("www.example.invalid"))
    }

    @Test
    fun aMissingHostStaysMissingForTheDefaultToHandle() {
        assertEquals("", ReaderNodeHost.migrate(null))
        assertEquals("", ReaderNodeHost.migrate(""))
    }

    @Test
    fun theDefaultHostIsTheOneThatServesRequests() {
        assertTrue(ReaderNodeHost.isWorking(ReaderNodeHost.WORKING))
        assertFalse(ReaderNodeHost.isWorking(ReaderNodeHost.FALLBACK))
        assertFalse(ReaderNodeHost.isWorking(null))
    }
}
