package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.Bookshelf
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.AccountContext
import com.cyh128.hikari_novel.data.source.AccountContextStore
import com.cyh128.hikari_novel.data.source.RemoteBookshelfEntry
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.BookshelfEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The highest shelf index the site exposes; its page also carries the quota. */
private const val LAST_CLASS_ID = 5

/** The Wenku8 shelf operations needed by the complete-snapshot sync. */
interface BookshelfRemote {
    suspend fun getBookshelf(classId: Int): Result<Bookshelf>
    fun currentAccountId(): String?
}

interface BookshelfSnapshotStore {
    suspend fun replaceAll(list: List<BookshelfEntity>)
    fun setMaxCollection(value: Int)
}

interface RemoteBookshelfSnapshotStore {
    suspend fun replace(
        source: NovelSource,
        accountId: String,
        entries: List<RemoteBookshelfEntry>,
        expectedContext: AccountContext? = null
    )
}

class BookshelfSyncException(
    val failedClassIds: List<Int>,
    cause: Throwable? = null
) : Exception(
    "Bookshelf sync failed for class ids ${failedClassIds.joinToString()}; local snapshot kept",
    cause
)

/**
 * Pulls every remote shelf page and atomically replaces the local copy.
 *
 * A shelf page can legitimately be empty, so an empty page is not a failure.
 * A request, login-page, access-denied or parser failure is. The snapshot is
 * committed only after all six pages succeed; replacing with a partial result
 * would delete the books from whichever groups happened to fail.
 *
 * The six pages are fetched concurrently, and the whole operation runs on
 * [Dispatchers.IO] because each page is Jsoup-parsed — that parsing used to
 * happen on the main thread, since both call sites launched from the default
 * dispatcher.
 *
 * Syncs share one [Mutex] so an older request cannot finish after and overwrite
 * a newer snapshot from the same syncer.
 */
@Singleton
class BookshelfSyncer @Inject constructor(
    private val remote: BookshelfRemote,
    private val snapshotStore: BookshelfSnapshotStore,
    private val remoteBookshelfStore: RemoteBookshelfSnapshotStore,
    private val accountContexts: AccountContextStore
) {
    private val syncMutex = Mutex()

    suspend fun sync(): Result<Unit> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val results = (0..LAST_CLASS_ID).map { classId ->
                async { classId to remote.getBookshelf(classId) }
            }.awaitAll()

            val failed = results.mapNotNull { (classId, result) ->
                result.exceptionOrNull()?.let { classId to it }
            }
            if (failed.isNotEmpty()) {
                return@withContext Result.failure(
                    BookshelfSyncException(
                        failedClassIds = failed.map { it.first },
                        cause = failed.first().second
                    )
                )
            }

            val loaded = results.map { (classId, result) -> classId to result.getOrThrow() }

            val rows = loaded.flatMap { (classId, shelf) ->
                shelf.list.map { info ->
                    BookshelfEntity(
                        aid = info.aid,
                        bid = info.bid,
                        detailUrl = info.detailUrl,
                        title = info.title,
                        img = info.img,
                        classId = classId
                    )
                }
            }
            val accountId = remote.currentAccountId()
            val context = accountContexts.capture(NovelSource.WENKU8, accountId)
            if (context != null && accountId != null) {
                remoteBookshelfStore.replace(
                    source = NovelSource.WENKU8,
                    accountId = accountId,
                    expectedContext = context,
                    entries = loaded.flatMap { (classId, shelf) ->
                        shelf.list.map { info ->
                            RemoteBookshelfEntry(
                                book = BookKey(NovelSource.WENKU8, info.aid),
                                sourceEntryId = info.bid,
                                detailUrl = info.detailUrl,
                                title = info.title,
                                coverUrl = info.img,
                                groupId = classId
                            )
                        }
                    }
                )
            }
            snapshotStore.replaceAll(rows)
            snapshotStore.setMaxCollection(
                loaded.first { (classId, _) -> classId == LAST_CLASS_ID }.second.maxNum
            )
            Result.success(Unit)
        }
    }
}
