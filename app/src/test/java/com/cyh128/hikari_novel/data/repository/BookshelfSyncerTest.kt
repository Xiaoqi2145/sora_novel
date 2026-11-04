package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.Bookshelf
import com.cyh128.hikari_novel.data.model.BookshelfNovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.BookshelfEntity
import com.cyh128.hikari_novel.data.source.AccountContextStore
import com.cyh128.hikari_novel.data.source.AccountContext
import com.cyh128.hikari_novel.data.source.RemoteBookshelfEntry
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfSyncerTest {
    @Test
    fun partialFailureKeepsPreviousSnapshot() = runBlocking {
        val store = FakeSnapshotStore(previousRows())
        val remote = FakeBookshelfRemote(
            outcomes = allShelves().toMutableMap().apply {
                this[3] = Result.failure(IllegalStateException("shelf 3 failed"))
            }
        )

        val result = syncer(remote, store).sync()

        assertTrue(result.isFailure)
        assertEquals(listOf(3), (result.exceptionOrNull() as BookshelfSyncException).failedClassIds)
        assertEquals(previousRows(), store.rows)
        assertEquals(0, store.commitCount)
    }

    @Test
    fun allPagesFailingKeepsPreviousSnapshot() = runBlocking {
        val store = FakeSnapshotStore(previousRows())
        val remote = FakeBookshelfRemote(
            outcomes = (0..5).associateWith {
                Result.failure(IllegalStateException("offline"))
            }
        )

        val result = syncer(remote, store).sync()

        assertTrue(result.isFailure)
        assertEquals(
            (0..5).toList(),
            (result.exceptionOrNull() as BookshelfSyncException).failedClassIds
        )
        assertEquals(previousRows(), store.rows)
        assertEquals(0, store.commitCount)
    }

    @Test
    fun validEmptyShelvesReplaceSnapshot() = runBlocking {
        val store = FakeSnapshotStore(previousRows())
        val remote = FakeBookshelfRemote(
            outcomes = (0..5).associateWith {
                Result.success(Bookshelf(emptyList(), maxNum = 20 + it))
            }
        )

        val result = syncer(remote, store).sync()

        assertTrue(result.isSuccess)
        assertEquals(emptyList<BookshelfEntity>(), store.rows)
        assertEquals(25, store.storedMaxCollection)
        assertEquals(1, store.commitCount)
    }

    @Test
    fun parserFailureIsNotTreatedAsEmptyShelf() = runBlocking {
        val store = FakeSnapshotStore(previousRows())
        val remote = FakeBookshelfRemote(
            outcomes = allShelves().toMutableMap().apply {
                this[0] = Result.failure(IllegalStateException("login page"))
            }
        )

        val result = syncer(remote, store).sync()

        assertTrue(result.isFailure)
        assertEquals(listOf(0), (result.exceptionOrNull() as BookshelfSyncException).failedClassIds)
        assertEquals(previousRows(), store.rows)
        assertEquals(0, store.commitCount)
    }

    @Test
    fun overlappingSyncsAreSerializedBeforeCommit() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = AtomicInteger()
        val remote = object : BookshelfRemote {
            override suspend fun getBookshelf(classId: Int): Result<Bookshelf> {
                started.incrementAndGet()
                gate.await()
                return Result.success(Bookshelf(emptyList(), maxNum = classId))
            }

            override fun currentAccountId() = "test-account"
        }
        val store = FakeSnapshotStore()
        val syncer = syncer(remote, store)

        val older = launch { syncer.sync() }
        while (started.get() < 6) delay(1)
        val newer = launch { syncer.sync() }
        delay(50)
        assertEquals(6, started.get())

        gate.complete(Unit)
        older.join()
        newer.join()

        assertEquals(12, started.get())
        assertEquals(2, store.commitCount)
    }

    private fun previousRows() = listOf(
        BookshelfEntity(
            aid = "old-aid",
            bid = "old-bid",
            detailUrl = "https://example.test/old",
            title = "Old book",
            img = "https://example.test/old.jpg",
            classId = 0
        )
    )

    private fun allShelves(): Map<Int, Result<Bookshelf>> =
        (0..5).associateWith { classId ->
            Result.success(
                Bookshelf(
                    list = listOf(
                        BookshelfNovelInfo(
                            bid = "bid-$classId",
                            aid = "aid-$classId",
                            detailUrl = "https://example.test/$classId",
                            title = "Book $classId",
                            img = "https://example.test/$classId.jpg"
                        )
                    ),
                    maxNum = 30
                )
            )
        }

    private class FakeBookshelfRemote(
        private val outcomes: Map<Int, Result<Bookshelf>>
    ) : BookshelfRemote {
        override suspend fun getBookshelf(classId: Int): Result<Bookshelf> =
            outcomes.getValue(classId)

        override fun currentAccountId() = "test-account"
    }

    private class FakeSnapshotStore(
        var rows: List<BookshelfEntity> = emptyList()
    ) : BookshelfSnapshotStore {
        var storedMaxCollection = -1
        var commitCount = 0

        override suspend fun replaceAll(list: List<BookshelfEntity>) {
            rows = list
            commitCount++
        }

        override fun setMaxCollection(value: Int) {
            storedMaxCollection = value
        }
    }

    private fun syncer(remote: BookshelfRemote, store: BookshelfSnapshotStore): BookshelfSyncer {
        val contexts = AccountContextStore()
        contexts.setAccount(NovelSource.WENKU8, "test-account")
        return BookshelfSyncer(
            remote = remote,
            snapshotStore = store,
            remoteBookshelfStore = object : RemoteBookshelfSnapshotStore {
                override suspend fun replace(
                    source: NovelSource,
                    accountId: String,
                    entries: List<RemoteBookshelfEntry>,
                    expectedContext: AccountContext?
                ) {
                    contexts.requireCurrent(requireNotNull(expectedContext))
                }
            },
            accountContexts = contexts
        )
    }
}
