package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.BookDetails
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.LocalLibraryDao
import com.cyh128.hikari_novel.data.source.local.database.bookshelf.LocalLibraryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalLibraryRepositoryTest {
    @Test
    fun sameRemoteIdInDifferentSourcesDoNotOverwriteEachOther() = runBlocking {
        val dao = FakeLocalLibraryDao()
        val repository = LocalLibraryRepository(dao)

        repository.add(
            BookKey(NovelSource.WENKU8, "2207"),
            info(NovelSource.WENKU8),
            "https://wenku.test/2207"
        )
        repository.add(
            BookKey(NovelSource.BILINOVEL, "2207"),
            info(NovelSource.BILINOVEL),
            "https://bili.test/2207"
        )

        assertEquals(setOf("2207", "bili:2207"), dao.entries.keys)
    }

    @Test
    fun removingFavoriteDoesNotTouchAnotherSource() = runBlocking {
        val dao = FakeLocalLibraryDao()
        val repository = LocalLibraryRepository(dao)
        repository.add(
            BookKey(NovelSource.WENKU8, "1"),
            info(NovelSource.WENKU8),
            "https://wenku.test/1"
        )
        repository.add(
            BookKey(NovelSource.BILINOVEL, "1"),
            info(NovelSource.BILINOVEL),
            "https://bili.test/1"
        )

        repository.remove(BookKey(NovelSource.BILINOVEL, "1"))

        assertEquals(setOf("1"), dao.entries.keys)
    }

    @Test
    fun bookAndDetailsMustComeFromTheSameSource() {
        val repository = LocalLibraryRepository(FakeLocalLibraryDao())

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                repository.add(
                    BookKey(NovelSource.WENKU8, "1"),
                    info(NovelSource.BILINOVEL),
                    "https://example.test/1"
                )
            }
        }
    }

    private fun info(source: NovelSource) = NovelInfo(
        details = BookDetails(
            title = "Book",
            author = "Author",
            summaryHtml = "",
            coverUrl = "https://example.test/cover.jpg",
            status = "连载",
            lastUpdated = "",
            tags = emptyList(),
            sourceUrl = ""
        ),
        source = source
    )

    private class FakeLocalLibraryDao : LocalLibraryDao {
        val entries = linkedMapOf<String, LocalLibraryEntity>()

        override suspend fun upsert(entry: LocalLibraryEntity) {
            entries[entry.bookStorageId] = entry
        }

        override suspend fun upsertAll(entries: List<LocalLibraryEntity>) {
            entries.forEach { upsert(it) }
        }

        override suspend fun delete(bookStorageId: String) {
            entries.remove(bookStorageId)
        }

        override fun observeByBook(bookStorageId: String): Flow<LocalLibraryEntity?> =
            flowOf(entries[bookStorageId])

        override fun observeAll(sourcePrefix: String?): Flow<List<LocalLibraryEntity>> =
            flowOf(entries.values.filter { sourcePrefix == null || it.bookStorageId.startsWith(sourcePrefix) })
    }
}
