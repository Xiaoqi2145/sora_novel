package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.SearchPage
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.source.remote.BiliSourceUrlResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceCatalogTest {
    @Test
    fun sourceDescriptionsFollowRegistryOrder() {
        val registry = NovelSourceRegistry(
            setOf(
                FakeProvider(NovelSource.BILINOVEL),
                FakeProvider(NovelSource.WENKU8)
            )
        )
        val catalog = SourceCatalog(registry, setOf(BiliSourceUrlResolver()))

        assertEquals(
            listOf(NovelSource.WENKU8, NovelSource.BILINOVEL),
            catalog.sources.map { it.source }
        )
    }

    @Test
    fun importUrlResolvesOnlyRegisteredBookKeys() {
        val registry = NovelSourceRegistry(
            setOf(
                FakeProvider(NovelSource.BILINOVEL),
                FakeProvider(NovelSource.WENKU8)
            )
        )
        val catalog = SourceCatalog(registry, setOf(BiliSourceUrlResolver()))

        assertEquals(
            "bili:2207",
            catalog.resolveUrl("https://www.bilinovel.net/novel/2207.html")?.storageId
        )
        assertNull(catalog.resolveUrl("https://example.test/2207"))
    }

    private class FakeProvider(
        override val source: NovelSource
    ) : NovelProvider {
        override val capabilities = SourceCapabilities()

        override suspend fun search(query: NovelSearchQuery): Result<SearchPage> =
            error("not used")

        override suspend fun getDetail(book: BookKey): Result<NovelInfo> = error("not used")
        override suspend fun getCatalog(book: BookKey): Result<List<Volume>> = error("not used")
        override suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse> =
            error("not used")
        override suspend fun downloadImage(url: String): Result<ByteArray> = error("not used")
        override fun detailUrl(book: BookKey): String = error("not used")
    }
}
