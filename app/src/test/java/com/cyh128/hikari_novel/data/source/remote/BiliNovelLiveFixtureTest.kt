package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Optional replay against pages captured from the live site. The fixture is
 * intentionally outside source control, so normal CI skips these checks.
 */
class BiliNovelLiveFixtureTest {
    @Test
    fun parsesHomeWhenFixtureExists() {
        val file = File("..", ".tmp/bili_net_root.html")
        assumeTrue(file.isFile)
        val blocks = BiliNovelParser.parseHome(file.readText())
        assertTrue(blocks.size >= 3)
        assertTrue(blocks.any { it.title == "排行榜" })
        assertTrue(blocks.any { it.title == "人气完本" })
        assertTrue(blocks.flatMap { it.list }.all { it.aid.startsWith("bili:") })
    }

    private val fixtureDir = File("..", ".epubwork/probe")

    @Test
    fun parsesMultiVolumeCatalogWhenFixtureExists() {
        val file = File("..", ".tmp/catalog-control-2906.html")
        assumeTrue(file.isFile)
        val volumes = BiliNovelParser.parseCatalog(file.readText(), "2906")
        assertTrue(volumes.size > 1)
        assertEquals(10, volumes.count { it.volumeTitle.isNotBlank() })
        assertTrue(volumes.sumOf { it.chapters.size } > 70)
    }

    @Test
    fun parsesLiveDetailWhenFixtureExists() {
        val file = File("..", ".tmp/detail-2083.html")
        assumeTrue(file.isFile)
        val info = BiliNovelParser.parseInfo(file.readText(), "2083")
        assertEquals("Death Need Round", info.details.title)
        assertEquals("朝浦", info.details.author)
        assertTrue(info.details.coverUrl.endsWith("2083s.jpg?1676967651"))
    }

    @Test
    fun parsesLiveCatalogWhenFixtureExists() {
        val file = File(fixtureDir, "catalog-live.html")
        assumeTrue(file.isFile)
        val volumes = BiliNovelParser.parseCatalog(file.readText(), "2207")
        assertTrue(volumes.isNotEmpty())
        assertTrue(volumes.sumOf { it.chapters.size } > 0)
        assertTrue(volumes.first().volumeTitle.contains("海波家的付丧神"))
        assertTrue(volumes.first().volumeTitle.contains("1"))
    }

    @Test
    fun parsesLiveChapterWhenFixtureExists() {
        val file = File(fixtureDir, "chapter-live.html")
        assumeTrue(file.isFile)
        val page = BiliNovelParser.parseChapter(
            file.readText(),
            "https://www.bilinovel.net/novel/2207/78533.html"
        )
        assertTrue(page.content.contains("网译版"))
        assertTrue(page.content.length > 100)
        assertEquals("78533", page.nextPageUrl?.substringAfterLast('/')?.substringBefore('_'))
    }
}
