package com.cyh128.hikari_novel.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BookKeyTest {
    @Test
    fun parsesLegacyWenku8StorageId() {
        assertEquals(
            BookKey(NovelSource.WENKU8, "1234"),
            BookKey.fromStorageId("1234")
        )
    }

    @Test
    fun parsesBiliPrefixedStorageId() {
        assertEquals(
            BookKey(NovelSource.BILINOVEL, "2207"),
            BookKey.fromStorageId("bili:2207")
        )
    }

    @Test
    fun roundTripsStorageId() {
        val key = BookKey(NovelSource.BILINOVEL, "2207")

        assertEquals("bili:2207", key.storageId)
        assertEquals(key, BookKey.fromStorageId(key.storageId))
    }
}
