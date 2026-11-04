package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.source.AccountContext
import com.cyh128.hikari_novel.data.source.AccountContextStore
import com.cyh128.hikari_novel.data.source.RemoteBookshelfEntry
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.RemoteBookshelfDao
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.RemoteBookshelfEntryEntity
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteBookshelfRepository @Inject constructor(
    private val dao: RemoteBookshelfDao,
    private val accountContexts: AccountContextStore
) : RemoteBookshelfSnapshotStore {
    fun observe(context: AccountContext) =
        dao.observeAccount(context.source.name, context.accountId)

    override suspend fun replace(
        source: com.cyh128.hikari_novel.data.model.NovelSource,
        accountId: String,
        entries: List<RemoteBookshelfEntry>,
        expectedContext: AccountContext?
    ) {
        val context = expectedContext
        require(context != null) { "A current account context is required for remote sync" }
        replace(
            context = context,
            entries = entries
        )
    }

    suspend fun replace(
        context: AccountContext,
        entries: List<RemoteBookshelfEntry>,
        now: Long = System.currentTimeMillis()
    ) {
        accountContexts.requireCurrent(context)
        require(entries.all { it.book.source == context.source }) {
            "Remote bookshelf snapshot contains another source"
        }
        dao.replaceAccountSnapshot(
            source = context.source.name,
            accountId = context.accountId,
            entries = entries.map { entry ->
                RemoteBookshelfEntryEntity(
                    source = context.source.name,
                    accountId = context.accountId,
                    remoteEntryId = entry.sourceEntryId,
                    bookStorageId = entry.book.storageId,
                    remoteGroupId = entry.groupId,
                    detailUrl = entry.detailUrl,
                    title = entry.title,
                    coverUrl = entry.coverUrl,
                    syncedAt = now
                )
            }
        )
    }
}
