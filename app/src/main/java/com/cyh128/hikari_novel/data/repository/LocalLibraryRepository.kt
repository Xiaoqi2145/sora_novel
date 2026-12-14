package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.LocalLibraryDao
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.LocalLibraryEntity
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalLibraryRepository @Inject constructor(
    private val dao: LocalLibraryDao
) {
    fun observeAll(source: NovelSource? = null) =
        dao.observeAll(source?.let { it.storagePrefix.orEmpty() })

    fun observe(book: BookKey) = dao.observeByBook(book.storageId)

    suspend fun add(
        book: BookKey,
        info: NovelInfo,
        detailUrl: String,
        now: Long = System.currentTimeMillis()
    ) {
        require(book.source == info.source) {
            "Book and details came from different sources"
        }
        dao.upsert(
            LocalLibraryEntity(
                bookStorageId = book.storageId,
                title = info.details.title,
                coverUrl = info.details.coverUrl,
                detailUrl = detailUrl,
                addedAt = now
            )
        )
    }

    suspend fun remove(book: BookKey) = dao.delete(book.storageId)
}
