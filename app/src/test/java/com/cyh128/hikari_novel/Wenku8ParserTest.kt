package com.cyh128.hikari_novel

import com.cyh128.hikari_novel.util.Wenku8Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.nio.charset.Charset
import org.junit.Test

class Wenku8ParserTest {
    @Test fun parsesGbkStaticCatalogInVolumeOrderWithNumericChapterIds() {
        val html = """
            <meta http-equiv="Content-Type" content="text/html; charset=gbk">
            <table class="css">
              <tr><td class="vcss" colspan="4">第一卷</td></tr>
              <tr><td class="ccss"><a href="117211.htm">序章</a></td>
                  <td class="ccss"><a href="./117212.htm">第一章</a></td>
                  <td class="ccss"><a href="https://example.org/12.htm">无效链接</a></td></tr>
              <tr><td class="vcss" colspan="4">空卷</td></tr>
              <tr><td class="ccss">&nbsp;</td></tr>
              <tr><td class="vcss" colspan="4">第二卷</td></tr>
              <tr><td class="ccss"><a href="117300.htm">末章</a></td></tr>
            </table>
        """.trimIndent().toByteArray(Charset.forName("GBK"))

        val volumes = html.inputStream().use { Wenku8Parser.parseStaticCatalog(it, null) }

        assertEquals(listOf("第一卷", "第二卷"), volumes.map { it.volumeTitle })
        assertEquals(listOf("117211", "117212", "117300"), volumes.flatMap { it.chapters }.map { it.cid })
        assertEquals(listOf("序章", "第一章", "末章"), volumes.flatMap { it.chapters }.map { it.chapterTitle })
    }

    @Test fun nonCatalogPageDoesNotInventAnEmptyVolume() {
        val page = "<html><title>Welcome</title><p>No catalog</p></html>"
        val volumes = page.byteInputStream().use { Wenku8Parser.parseStaticCatalog(it, null) }

        assertTrue(volumes.isEmpty())
    }

    @Test fun parsesReaderTextFixture() {
        val html = javaClass.getResourceAsStream("/fixtures/reader_simple.html")!!
            .bufferedReader().readText()
        val content = Wenku8Parser.parseReaderPage(html)
        assertTrue(content.contains("这是第一段"))
        assertTrue(content.contains("这是第二段"))
    }

    @Test fun parsesReaderImagesFixture() {
        val html = javaClass.getResourceAsStream("/fixtures/reader_images.html")!!
            .bufferedReader().readText()
        assertTrue(Wenku8Parser.getImagesFromReaderPage(html).isNotEmpty())
    }
}
