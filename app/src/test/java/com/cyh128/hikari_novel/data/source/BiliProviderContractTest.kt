package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.SearchField
import com.cyh128.hikari_novel.data.repository.BiliNovelRepository
import com.cyh128.hikari_novel.data.source.remote.BiliHttpException
import com.cyh128.hikari_novel.data.source.remote.SiteClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import rxhttp.wrapper.coroutines.CallAwait
import rxhttp.wrapper.entity.KeyValuePair
import rxhttp.wrapper.entity.OkResponse

class BiliProviderContractTest {
    @Test
    fun searchDetailCatalogChapterAndImageUseOneSourceContract() = runBlocking {
        val client = FakeSiteClient()
        val provider = BiliNovelProvider(BiliNovelRepository(client))
        val book = BookKey(NovelSource.BILINOVEL, "2207")

        val page = provider.search(
            NovelSearchQuery("为美好世界", SearchField.TITLE, 1)
        ).getOrThrow()
        assertEquals("bili:2207", page.items.single().book.storageId)
        assertNull(page.nextPage)

        val info = provider.getDetail(book).getOrThrow()
        assertEquals("Book 2207", info.details.title)
        assertEquals(NovelSource.BILINOVEL, info.source)
        assertNull(info.extras.isAnimated)

        val catalog = provider.getCatalog(book).getOrThrow()
        assertEquals("101", catalog.single().chapters.single().cid)

        val chapter = provider.getChapter(
            com.cyh128.hikari_novel.data.model.ChapterRef(
                aid = book.storageId,
                cid = "101",
                volumeIndex = 0,
                chapterIndex = 0,
                title = "Chapter"
            )
        ).getOrThrow()
        assertTrue(chapter.contentHtml!!.contains("first"))
        assertTrue(chapter.image.single().contains("image.jpg"))

        assertTrue(provider.downloadImage("https://example.test/image.jpg").getOrThrow().isNotEmpty())
    }

    @Test
    fun accessDeniedAndCancellationKeepTheirSemantics() {
        runBlocking {
            val client = FakeSiteClient().apply { pageError = BiliHttpException(403) }
            val provider = BiliNovelProvider(BiliNovelRepository(client))

            val error = provider.getDetail(BookKey(NovelSource.BILINOVEL, "2207"))
                .exceptionOrNull() as SourceException
            assertEquals(SourceErrorKind.ACCESS_DENIED, error.kind)
            assertEquals(403, error.httpStatus)

            client.pageError = CancellationException("cancel")
            assertThrows(CancellationException::class.java) {
                runBlocking { provider.getDetail(BookKey(NovelSource.BILINOVEL, "2207")) }
            }
        }
    }

    private class FakeSiteClient : SiteClient {
        var pageError: Throwable? = null

        override suspend fun biliGet(url: String, referer: String): String {
            pageError?.let { throw it }
            return when {
                url.endsWith("/catalog") -> catalogHtml
                url.contains("/101") -> chapterHtml
                else -> detailHtml
            }
        }

        override suspend fun biliSearch(keyword: String): String = searchHtml
        override suspend fun biliDownload(url: String): ByteArray = byteArrayOf(1, 2, 3)
        override suspend fun downloadBytes(url: String): ByteArray = byteArrayOf(1)
        override fun login(
            url: String,
            username: String,
            password: String,
            checkcode: String,
            usecookie: String
        ): CallAwait<OkResponse<ResponseBody?>> = error("not used")
        override fun getFromAppWenku8Com(query: String): CallAwait<String> = error("not used")
        override fun get(url: String, cookie: String): CallAwait<OkResponse<ResponseBody?>> =
            error("not used")
        override fun getReaderPage(
            url: String,
            referer: String
        ): CallAwait<OkResponse<ResponseBody?>> = error("not used")
        override fun post(
            url: String,
            cookie: String,
            pairs: List<KeyValuePair>
        ): CallAwait<OkResponse<ResponseBody?>> = error("not used")

        private val searchHtml = """
            <a href="/novel/2207.html"><span class="book-title">Book 2207</span></a>
        """.trimIndent()

        private val detailHtml = """
            <div id="bookDetailWrapper">
              <h1 class="book-title">Book 2207</h1>
              <div class="book-rand-a"><a class="authorname">Author</a></div>
              <div class="book-meta">连载</div>
              <img class="book-cover" src="https://example.test/cover.jpg">
              <span class="tag-small">奇幻</span>
            </div>
            <div id="bookSummary"><content>Summary</content></div>
        """.trimIndent()

        private val catalogHtml = """
            <div class="volume-chapters">
              <li class="jsChapter"><a href="/novel/2207/101.html">Chapter 101</a></li>
            </div>
        """.trimIndent()

        private val chapterHtml = """
            <div id="acontent"><p>first</p><img src="https://example.test/image.jpg"></div>
        """.trimIndent()
    }
}
