package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.model.NovelSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliNovelParserTest {
    @Test
    fun normalEmptyResultsDifferFromUnexpectedPages() {
        assertTrue(BiliNovelParser.parseSearch("<title>搜索结果</title>没有找到").curPage.isEmpty())
        assertTrue(runCatching { BiliNovelParser.parseSearch("<title>Service unavailable</title>") }.isFailure)
    }

    @Test
    fun homeKeepsBookIdentityAndSkipsOtherContent() {
        val blocks = BiliNovelParser.parseHome("""
            <div class="module"><h3 class="module-title">新书</h3>
              <a href="/novel/42.html"><img alt="作品" src="placeholder" data-src="/42.jpg"></a>
              <a href="/novel/42.html"><img alt="重复"></a>
              <a href="/novel/42/2.html"><img alt="章节"></a>
              <a href="/comic/42.html"><img alt="漫画"></a>
            </div>
        """)
        assertEquals("新书", blocks.single().title)
        val cover = blocks.single().list.single()
        assertEquals("bili:42", cover.aid)
        assertEquals("作品", cover.title)
        assertEquals(BiliNovelParser.DOMAIN + "/42.jpg", cover.img)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unrecognizedHomeIsNotAnEmptySuccess() {
        BiliNovelParser.parseHome("<html>unexpected</html>")
    }

    @Test
    fun recognizesBilinovelAndLinovelibUrls() {
        assertTrue(BiliNovelParser.supportsUrl("https://www.bilinovel.com/novel/2207.html"))
        assertTrue(BiliNovelParser.supportsUrl("https://www.bilinovel.net/novel/2207.html"))
        assertTrue(BiliNovelParser.supportsUrl("https://www.linovelib.com/novel/2207/catalog"))
        assertFalse(BiliNovelParser.supportsUrl("https://www.bilibili.com/read/cv123"))
        assertEquals("2207", BiliNovelParser.novelId("https://www.linovelib.com/novel/2207.html"))
        assertEquals("2207", BiliNovelParser.novelId("2207"))
        assertEquals("bili:2207", NovelSource.BILINOVEL.storageId("2207"))
        assertEquals("2207", NovelSource.remoteId("bili:2207"))
    }

    @Test
    fun parsesSearchResultsWithSourceAwareIds() {
        val response = BiliNovelParser.parseSearch(
            """
            <ol class="book-ol book-ol-normal">
              <li class="book-li">
                <a href="/novel/5480.html" class="book-layout">
                  <div class="book-cover">
                    <img src="/placeholder.svg" data-src="/files/article/image/5/5480/5480s.jpg"/>
                  </div>
                  <div class="book-cell">
                    <h4 class="book-title">测试搜索结果</h4>
                  </div>
                </a>
              </li>
            </ol>
            """.trimIndent()
        )
        assertEquals(1, response.maxNum)
        assertEquals("bili:5480", response.curPage.single().aid)
        assertEquals("测试搜索结果", response.curPage.single().title)
        assertEquals(
            "https://www.bilinovel.net/files/article/image/5/5480/5480s.jpg",
            response.curPage.single().img
        )
        assertEquals(NovelSource.BILINOVEL, response.curPage.single().source)
    }

    @Test
    fun exactBilinovelSearchResultIsParsedFromDetailPage() {
        val response = BiliNovelParser.parseSearch(
            """
            <html>
              <head>
                <meta property="og:image" content="https://www.bilinovel.net/files/article/image/2/2044/2044s.jpg"/>
                <meta property="og:novel:book_name" content="为美好的世界献上祝福！"/>
                <meta property="og:url" content="https://www.bilinovel.net/novel/2044.html"/>
              </head>
              <body>
                <div id="bookDetailWrapper">
                  <div class="module-book-cover"><img class="book-cover" src="/files/article/image/2/2044/2044s.jpg"/></div>
                  <h1 class="book-title">为美好的世界献上祝福！</h1>
                </div>
              </body>
            </html>
            """.trimIndent()
        )
        assertEquals("bili:2044", response.curPage.single().aid)
        assertEquals("为美好的世界献上祝福！", response.curPage.single().title)
        assertEquals(
            "https://www.bilinovel.net/files/article/image/2/2044/2044s.jpg",
            response.curPage.single().img
        )
    }

    @Test
    fun parsesInfoAndCatalog() {
        val info = BiliNovelParser.parseInfo(
            """
            <div id="bookDetailWrapper">
              <div class="module-book-cover"><img src="/cover.jpg"/></div>
              <h1 class="book-title">测试书名</h1>
              <div class="book-rand-a"><span class="authorname"><a>作者甲</a></span></div>
              <p class="book-meta">10.9 万字 | 连载</p>
              <span class="tag-small-group"><em class="tag-small">奇幻</em></span>
            </div>
            <section id="bookSummary"><content>简介内容</content></section>
            """.trimIndent(),
            "https://www.linovelib.com/novel/2207.html"
        )
        assertEquals("测试书名", info.details.title)
        assertEquals("作者甲", info.details.author)
        assertEquals(NovelSource.BILINOVEL, info.source)
        assertEquals("https://www.bilinovel.net/novel/2207.html", info.details.sourceUrl)

        val volumes = BiliNovelParser.parseCatalog(
            """
            <ul class="volume-chapters">
              <li class="chapter-bar chapter-li"><h3>第一卷</h3></li>
              <li class="jsChapter"><a href="/novel/2207/100.html"><span>第一章</span></a></li>
              <li class="chapter-bar chapter-li"><h3>第二卷</h3></li>
              <li class="jsChapter"><a href="/novel/2207/101.html"><span>第二章</span></a></li>
            </ul>
            """.trimIndent(),
            "2207"
        )
        assertEquals(2, volumes.size)
        assertEquals("第一卷", volumes[0].volumeTitle)
        assertEquals("100", volumes[0].chapters.single().cid)
        assertEquals("https://www.bilinovel.net/novel/2207/101.html", volumes[1].chapters.single().url)
    }

    @Test
    fun parsesChapterPaginationAndKeepsImageOrder() {
        val page = BiliNovelParser.parseChapter(
            """
            <script>var ReadParams={url_previous:'/novel/2207/catalog',url_next:'/novel/2207/100_2.html'};</script>
            <h1 id="atitle">第一章</h1>
            <div id="acontent">
              <p>第一段</p>
              <img src="/images/one.jpg"/>
              <p>第二段</p>
            </div>
            <script>var x={chapterid:'100'};</script>
            """.trimIndent(),
            "https://www.bilinovel.net/novel/2207/100.html"
        )
        assertEquals("第一章", page.title)
        assertEquals("https://www.bilinovel.net/novel/2207/100_2.html", page.nextPageUrl)
        assertEquals(listOf("https://www.bilinovel.net/images/one.jpg"), page.images)
        assertTrue(page.content.contains("第一段"))
        assertTrue(page.content.contains("第二段"))
    }

    @Test
    fun illustrationCandidatesTryTheServedHostBeforeMirrors() {
        val candidates = BiliNovelParser.imageCandidates(
            "https://img3.readpai.com/2/2083/121098/78438.jpg"
        )
        assertEquals("https://img3.readpai.com/2/2083/121098/78438.jpg", candidates.first())
        // img3 is both the served host and a mirror, so the list stays at three.
        assertEquals(3, candidates.size)
        assertEquals(
            listOf(
                "https://img3.readpai.com/2/2083/121098/78438.jpg",
                "https://img1.readpai.com/2/2083/121098/78438.jpg",
                "https://img2.readpai.com/2/2083/121098/78438.jpg"
            ),
            candidates
        )

        // A node that was not part of the original host still leads with itself.
        val fromOther = BiliNovelParser.imageCandidates(
            "https://img2.readpai.com/2/2083/121098/78439.jpg"
        )
        assertEquals("https://img2.readpai.com/2/2083/121098/78439.jpg", fromOther.first())
        assertEquals(3, fromOther.distinct().size)

        // Non-readpai hosts keep their single URL.
        assertEquals(
            listOf("https://www.bilinovel.net/files/article/image/4/4672/4672s.jpg"),
            BiliNovelParser.imageCandidates(
                "https://www.bilinovel.net/files/article/image/4/4672/4672s.jpg"
            )
        )
    }

    @Test
    fun restoreIsDeterministicAndKeepsFixedPrefix() {
        val params = BiliNovelRestore.ShuffleParams(
            fixedLength = 2,
            seed = 7,
            multiplier = 11,
            increment = 3,
            modulus = 101
        )
        val first = BiliNovelRestore.restoreOrder(8, params)
        val second = BiliNovelRestore.restoreOrder(8, params)
        assertEquals(first, second)
        assertEquals(listOf(0, 1), first.take(2))
        assertEquals((0 until 8).toSet(), first.toSet())
    }
}
