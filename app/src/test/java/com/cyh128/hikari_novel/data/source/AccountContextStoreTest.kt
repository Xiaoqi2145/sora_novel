package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.NovelSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountContextStoreTest {
    @Test
    fun logoutAndAccountSwitchInvalidateOlderContexts() {
        val store = AccountContextStore()
        val a = store.setAccount(NovelSource.WENKU8, "account-a")!!
        assertTrue(store.isCurrent(a))

        store.setAccount(NovelSource.WENKU8, "account-b")
        assertFalse(store.isCurrent(a))
        assertThrows(IllegalStateException::class.java) { store.requireCurrent(a) }

        store.invalidate(NovelSource.WENKU8)
        assertNull(store.snapshot(NovelSource.WENKU8))
    }

    @Test
    fun sourcesHaveIndependentAccountContexts() {
        val store = AccountContextStore()
        store.setAccount(NovelSource.WENKU8, "wenku-user")
        val bili = store.capture(NovelSource.BILINOVEL, "bili-user")

        assertEquals("wenku-user", store.snapshot(NovelSource.WENKU8)?.accountId)
        assertEquals(NovelSource.BILINOVEL, bili?.source)
    }

    @Test
    fun sameAccountLoginCreatesANewGeneration() {
        val store = AccountContextStore()
        val first = store.setAccount(NovelSource.WENKU8, "same-user")!!
        val second = store.setAccount(NovelSource.WENKU8, "same-user")!!

        assertEquals(first.accountId, second.accountId)
        assertTrue(second.generation > first.generation)
        assertFalse(store.isCurrent(first))
    }
}
