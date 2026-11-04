package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.AccountContextStore
import com.cyh128.hikari_novel.data.source.RemoteBookshelfEntry
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.RemoteBookshelfDao
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.RemoteBookshelfEntryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RemoteBookshelfRepositoryTest {
    @Test
    fun replacingOneAccountLeavesAnotherAccountSnapshotIntact() = runBlocking {
        val dao = FakeRemoteBookshelfDao()
        val contexts = AccountContextStore()
        val a = contexts.setAccount(NovelSource.WENKU8, "account-a")!!
        dao.replaceAccountSnapshot(
            NovelSource.WENKU8.name,
            "account-b",
            listOf(row("account-b", "Book B"))
        )
        val repository = RemoteBookshelfRepository(dao, contexts)

        repository.replace(a, listOf(entry("a", "Book A")))

        assertEquals(1, dao.rowsFor("account-a").size)
        assertEquals(1, dao.rowsFor("account-b").size)
        assertEquals("1", dao.rowsFor("account-a").single().bookStorageId)
    }

    @Test
    fun staleContextCannotCommitAfterAccountSwitch() {
        runBlocking {
        val dao = FakeRemoteBookshelfDao()
        val contexts = AccountContextStore()
        val old = contexts.setAccount(NovelSource.WENKU8, "account-a")!!
        contexts.setAccount(NovelSource.WENKU8, "account-b")
        val repository = RemoteBookshelfRepository(dao, contexts)

        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.replace(old, listOf(entry("old", "Old"))) }
        }
        }
    }

    private fun entry(id: String, title: String) = RemoteBookshelfEntry(
        book = BookKey(NovelSource.WENKU8, if (id == "a") "1" else "2"),
        sourceEntryId = id,
        detailUrl = "https://example.test/$id",
        title = title,
        coverUrl = "",
        groupId = 0
    )

    private fun row(accountId: String, title: String) = RemoteBookshelfEntryEntity(
        source = NovelSource.WENKU8.name,
        accountId = accountId,
        remoteEntryId = "row-$accountId",
        bookStorageId = "9",
        remoteGroupId = 0,
        detailUrl = "https://example.test/9",
        title = title,
        coverUrl = "",
        syncedAt = 1
    )

    private class FakeRemoteBookshelfDao : RemoteBookshelfDao {
        private val rows = mutableListOf<RemoteBookshelfEntryEntity>()

        override suspend fun upsertAll(entries: List<RemoteBookshelfEntryEntity>) {
            rows.removeAll { existing ->
                entries.any {
                    it.source == existing.source &&
                        it.accountId == existing.accountId &&
                        it.remoteEntryId == existing.remoteEntryId
                }
            }
            rows += entries
        }

        override suspend fun deleteAccountSnapshot(source: String, accountId: String) {
            rows.removeAll { it.source == source && it.accountId == accountId }
        }

        override suspend fun replaceAccountSnapshot(
            source: String,
            accountId: String,
            entries: List<RemoteBookshelfEntryEntity>
        ) {
            deleteAccountSnapshot(source, accountId)
            upsertAll(entries)
        }

        override fun observeAccount(
            source: String,
            accountId: String
        ): Flow<List<RemoteBookshelfEntryEntity>> =
            flowOf(rowsFor(accountId))

        fun rowsFor(accountId: String) =
            rows.filter { it.source == NovelSource.WENKU8.name && it.accountId == accountId }
    }
}
