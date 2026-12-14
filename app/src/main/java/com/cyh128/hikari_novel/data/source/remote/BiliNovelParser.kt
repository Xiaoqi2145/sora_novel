package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.model.Chapter
import com.cyh128.hikari_novel.data.model.BookDetails
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelCover
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.model.HomeBlock
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.net.URI

/**
 * Parser for bilinovel.com / linovelib.com.
 *
 * The site serves mobile HTML without requiring JavaScript for the catalog and
 * chapter pages. Chapter bodies may be split over `_2.html` pages; the
 * repository follows the page links and the small restore helpers in this
 * package handle legacy paragraph/character transforms.
 */
object BiliNovelParser {
    const val DOMAIN = "https://www.bilinovel.net"
    private val novelIdPattern = Regex("""(?:linovelib|bilinovel)\.(?:com|net)/(?:novel|download)/(\d+)""")
    private val siteNovelIdPattern = Regex("""/(?:novel|download)/(\d+)(?=[/?#]|$)""")
    private val numericNovelIdPattern = Regex("""\d+""")
    private val pageUrlPattern = Regex("""url_previous:'(.*?)',url_next:'(.*?)'""")
    private val chapterIdPattern = Regex("""chapterid:'(\d+)'""")
    private val restoreSourcePattern = Regex(
        """new window\["\\x52\\x65\\x67\\x45\\x78\\x70"\]\(['"](.*?)['"],['"]\\x67\\x69['"]\),['"](.*?)['"]\)""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val decodeHexPattern = Regex("""\\x([0-9a-fA-F]{2})""")
    private const val MAX_DETAIL_META = 8

    fun supportsUrl(url: String): Boolean =
        novelIdPattern.containsMatchIn(url) || siteNovelIdPattern.containsMatchIn(url)

    fun novelId(url: String): String {
        (novelIdPattern.find(url) ?: siteNovelIdPattern.find(url))?.groupValues?.get(1)
            ?.let { return it }
        return url.trim().takeIf { it.matches(numericNovelIdPattern) }
            ?: throw IllegalArgumentException("Unsupported bilinovel URL: $url")
    }

    fun canonicalNovelUrl(url: String): String = "$DOMAIN/novel/${novelId(url)}.html"

    fun catalogUrl(id: String): String = "$DOMAIN/novel/${novelId(id)}/catalog"

    fun searchUrl(): String = "$DOMAIN/search.html"

    fun chapterIdFromUrl(url: String): String =
        Regex("""/novel/\d+/(\d+)(?:_\d+)?\.html""").find(url)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Unsupported bilinovel chapter URL: $url")

    fun absoluteUrl(base: String, href: String): String {
        val value = href.trim().replace("\\/", "/")
        if (value.startsWith("//")) return "https:$value"
        return URI(base).resolve(value).toString()
    }

    private val homeBookPath = Regex("""/novel/([0-9]+)\.html""")

    fun parseHome(html: String): List<HomeBlock> {
        val blocks = Jsoup.parse(html, DOMAIN).select(".module").mapNotNull { module ->
            val heading = module.selectFirst(".module-title")?.text().orEmpty()
            if (heading.isBlank()) return@mapNotNull null
            val books = module.select("a[href]").mapNotNull book@{ link ->
                val path = link.attr("href").removePrefix(DOMAIN).substringBefore('?')
                val id = homeBookPath.matchEntire(path)?.groupValues?.get(1) ?: return@book null
                if (id.toIntOrNull() == null) return@book null
                val image = link.selectFirst("img") ?: return@book null
                val title = image.attr("alt").trim().ifBlank {
                    link.selectFirst(".module-slide-caption, .book-title")?.text().orEmpty()
                }
                if (title.isBlank()) return@book null
                NovelCover(title, imageUrl(image), canonicalNovelUrl(id), BookKey(NovelSource.BILINOVEL, id))
            }.distinctBy { it.book }
            if (books.isEmpty()) null else HomeBlock(heading, books)
        }
        require(blocks.isNotEmpty()) { "无法识别哔哩轻小说首页书单" }
        return blocks
    }

    fun parseInfo(html: String, requestedUrl: String): NovelInfo {
        val document = Jsoup.parse(html, DOMAIN)
        val root = document.selectFirst("#bookDetailWrapper")
            ?: error("哔哩轻小说详情页结构无法识别")
        val title = root.selectFirst(".book-title")?.text()?.trim().orEmpty()
        val author = root.selectFirst(".book-rand-a .authorname, .book-rand-a a")
            ?.text()?.trim().orEmpty()
        val meta = root.firstDescendantsWithClass("book-meta").map { it.text().trim() }
            .take(MAX_DETAIL_META)
        val status = meta.firstOrNull { it.contains("连载") || it.contains("完结") }
            ?.substringAfterLast('|')?.trim()
            ?: "未知"
        val cover = root.selectFirst(".module-book-cover img, img.book-cover")
            ?.let { imageUrl(it) }.orEmpty()
        val tags = root.firstDescendantsWithClass("tag-small").map { it.text().trim() }
            .filter { it.isNotEmpty() }
        val description = document.selectFirst("#bookSummary content, #bookSummary")
            ?.html()?.trim().orEmpty()
        val lastUpdate = document.firstDescendantWithClass("book-meta-l")?.text()
            ?.removePrefix("最后更新")?.trim().orEmpty()
        val latestChapter = document.firstDescendantWithClass("book-meta-r")?.text()
            ?.trim().orEmpty()
        val heat = meta.firstOrNull { it.contains("人收藏") || it.contains("万字") }
            ?.substringBefore("万字")?.trim().orEmpty()
        return NovelInfo(
            details = BookDetails(
                title = title,
                author = author,
                summaryHtml = description,
                coverUrl = cover,
                status = status,
                lastUpdated = listOf(lastUpdate, latestChapter)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                tags = tags,
                sourceUrl = canonicalNovelUrl(requestedUrl)
            ),
            source = NovelSource.BILINOVEL,
        )
    }

    fun parseCatalog(html: String, id: String): List<Volume> {
        val document = Jsoup.parse(html, DOMAIN)
        val items = document.select(".volume-chapters > li")
        if (items.isEmpty()) error("哔哩轻小说目录为空")

        val volumes = mutableListOf<Volume>()
        var volumeTitle = ""
        var chapters = mutableListOf<Chapter>()
        fun flush() {
            if (chapters.isNotEmpty() || volumeTitle.isNotEmpty()) {
                volumes += Volume(volumeTitle, chapters.toList())
            }
            chapters = mutableListOf()
        }
        items.forEach { item ->
            when {
                item.hasClass("chapter-bar") -> {
                    flush()
                    volumeTitle = item.firstDescendant("h3")?.text()?.trim()
                        ?: item.firstDescendant("a")?.text()?.trim()
                        ?: item.text().trim()
                }
                item.hasClass("volume-cover") -> Unit
                item.hasClass("jsChapter") -> {
                    val link = item.firstDescendant("a")?.takeIf { it.hasAttr("href") }
                        ?: return@forEach
                    val href = link.attr("href")
                    if (href.contains("javascript", ignoreCase = true)) return@forEach
                    val chapterTitle = link.firstDescendantWithClass("chapter-index")?.text()?.trim()
                        ?: link.text().trim()
                    chapters += Chapter(
                        chapterTitle = chapterTitle,
                        url = absoluteUrl(catalogUrl(id), href),
                        cid = chapterIdFromUrl(href)
                    )
                }
            }
        }
        flush()
        if (volumes.none { it.chapters.isNotEmpty() }) {
            val all = items.filter { it.hasClass("jsChapter") }.mapNotNull { item ->
                val link = item.firstDescendant("a")?.takeIf { it.hasAttr("href") }
                    ?: return@mapNotNull null
                Chapter(
                    link.firstDescendantWithClass("chapter-index")?.text()?.trim()
                        ?: link.text().trim(),
                    absoluteUrl(catalogUrl(id), link.attr("href")),
                    chapterIdFromUrl(link.attr("href"))
                )
            }
            if (all.isNotEmpty()) volumes += Volume("", all)
        }
        return volumes
    }

    /**
     * Parses the first result page of bilinovel's search.
     *
     * Paged result URLs are protected by a browser-only guard and currently
     * answer with an empty body. Expose the server-rendered results from the
     * POST response instead of advertising pages that cannot be loaded.
     */
    fun parseSearch(html: String): NovelCoverResponse {
        val document = Jsoup.parse(html, DOMAIN)

        // A single exact hit is served as the novel detail page rather than as
        // a result list. Search for "为美好世界" takes this path.
        val direct = document.selectFirst("#bookDetailWrapper")
            ?.let { root ->
                val id = document.selectFirst("meta[property=og:url]")
                    ?.attr("content")
                    ?.let { href -> Regex("""/novel/(\d+)""").find(href)?.groupValues?.get(1) }
                    ?: return@let null
                val title = root.selectFirst(".book-title")?.text()?.trim()
                    ?: document.selectFirst("meta[property=og:novel:book_name]")
                        ?.attr("content")?.trim().orEmpty()
                if (title.isEmpty()) return@let null
                val cover = root.selectFirst(".module-book-cover img, img.book-cover")
                    ?.let(::imageUrl).orEmpty()
                NovelCover(
                    title = title,
                    img = cover,
                    detailUrl = "$DOMAIN/novel/$id.html",
                    book = BookKey(NovelSource.BILINOVEL, requireNotNull(id.toIntOrNull()).toString())
                )
            }
        if (direct != null) {
            return NovelCoverResponse(maxNum = 1, curPage = listOf(direct))
        }

        val results = document.select("a[href*=/novel/]")
            .mapNotNull { link ->
                val href = link.attr("href")
                val id = Regex("""/novel/(\d+)""").find(href)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                val title = link.firstDescendantWithClass("book-title")?.text()?.trim().orEmpty()
                if (title.isEmpty()) return@mapNotNull null
                NovelCover(
                    title = title,
                    img = link.firstDescendant("img")?.let(::imageUrl).orEmpty(),
                    detailUrl = absoluteUrl(DOMAIN, href),
                    book = BookKey(NovelSource.BILINOVEL, requireNotNull(id.toIntOrNull()).toString())
                )
            }
            .distinctBy { it.aid }
        if (results.isEmpty() && html.isNotBlank() &&
            !document.title().contains("搜索结果") &&
            listOf("没有找到", "未找到", "没有搜索到", "暂无相关").none { document.text().contains(it) }
        ) {
            error("哔哩轻小说返回了无法识别的搜索页面，请在浏览器中检查")
        }
        return NovelCoverResponse(maxNum = 1, curPage = results)
    }

    fun parseChapter(html: String, url: String): BiliChapterPage {
        val document = Jsoup.parse(html, DOMAIN)
        val content = document.selectFirst("#acontent, .bcontent")
            ?: error("哔哩轻小说正文结构无法识别")
        content.select("script, style, ins, iframe, .tp, .bd").remove()
        content.select("br").forEach { it.replaceWith(Element("p")) }
        val title = document.selectFirst("#atitle")?.text()?.trim()
        val navigation = pageUrlPattern.find(document.outerHtml())
        val nextPage = navigation?.groupValues?.get(2)
            ?.takeUnless { it.isBlank() || it.endsWith("/catalog") }
            ?.let { absoluteUrl(url, it) }
        val images = content.select("img").mapNotNull { imageUrl(it).takeIf(String::isNotBlank) }
        val bodyHtml = content.html()
        val text = content.select("p").map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .ifBlank { content.text().trim() }
        return BiliChapterPage(
            title = title,
            content = text,
            contentHtml = bodyHtml,
            images = images,
            nextPageUrl = nextPage,
            chapterId = chapterIdPattern.find(html)?.groupValues?.get(1)
        )
    }

    /** A conservative HTML-to-plain-text conversion for reader content. */
    fun htmlToText(html: String): String {
        val root = Jsoup.parseBodyFragment(html).body()
        root.select("br").forEach { it.replaceWith(TextNode("\n")) }
        root.select("p, div, h1, h2, h3, h4, h5, h6, li").forEach {
            it.appendChild(TextNode("\n"))
        }
        return root.text()
            .replace(Regex("""[ \t\u00A0]+"""), " ")
            .replace(Regex("""\s*\n\s*"""), "\n")
            .trim()
    }

    /**
     * Some old bilinovel pages use a character substitution table rather than
     * paragraph shuffling. It is cheap to apply when present and harmless when
     * absent.
     */
    fun restoreCharacterTable(html: String, content: String): String {
        val script = html.substringAfter("new window", "")
        if (script.isEmpty()) return content
        var result = content
        restoreSourcePattern.findAll(html).forEach { match ->
            val from = decodeJavaScriptString(match.groupValues[1])
            val to = decodeJavaScriptString(match.groupValues[2])
            if (from.isNotEmpty()) result = result.replace(from, to)
        }
        return result
    }

    private fun decodeJavaScriptString(value: String): String =
        decodeHexPattern.replace(value) { match ->
            match.groupValues[1].toInt(16).toChar().toString()
        }

    private fun Element.firstDescendant(tagName: String): Element? {
        var candidate = firstElementChild()
        while (candidate != null) {
            if (candidate.normalName() == tagName) return candidate
            candidate.firstDescendant(tagName)?.let { return it }
            candidate = candidate.nextElementSibling()
        }
        return null
    }

    private fun Element.firstDescendantWithClass(className: String): Element? {
        var candidate = firstElementChild()
        while (candidate != null) {
            if (candidate.hasClass(className)) return candidate
            candidate.firstDescendantWithClass(className)?.let { return it }
            candidate = candidate.nextElementSibling()
        }
        return null
    }

    private fun Element.firstDescendantsWithClass(className: String): List<Element> {
        val matches = mutableListOf<Element>()
        var candidate = firstElementChild()
        while (candidate != null) {
            if (candidate.hasClass(className)) matches.add(candidate)
            matches.addAll(candidate.firstDescendantsWithClass(className))
            candidate = candidate.nextElementSibling()
        }
        return matches
    }

    fun imageUrl(element: Element): String {
        val raw = element.attr("data-original").ifBlank { element.attr("data-src") }
            .ifBlank { element.attr("data-lazy-src") }
            .ifBlank { element.attr("src") }
            .trim()
        if (raw.isBlank() || raw.startsWith("data:")) return raw
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http") -> raw
            else -> absoluteUrl(DOMAIN, raw)
        }
    }

    /**
     * Bili illustrations are stored on readpai hosts. Mirrors the reference
     * downloader's host fallback so one unavailable CDN node does not leave a
     * hole in the chapter.
     *
     * The mirrors are not equally healthy: a live probe found img3 answering
     * while img1 and img2 timed out on the same file. Try the URL the page
     * actually served first, then the remaining mirrors, so a flaky node costs
     * one request instead of an empty illustration.
     */
    fun imageCandidates(url: String): List<String> {
        val uri = runCatching { URI(url) }.getOrNull() ?: return listOf(url)
        if (uri.host?.matches(Regex("""img\d+\.readpai\.com""", RegexOption.IGNORE_CASE)) != true) {
            return listOf(url)
        }
        return listOf(
            url,
            url.replaceFirst(uri.host, "img3.readpai.com"),
            url.replaceFirst(uri.host, "img1.readpai.com"),
            url.replaceFirst(uri.host, "img2.readpai.com")
        ).distinct()
    }

    fun chapterPageToResponse(pages: List<BiliChapterPage>): ChapterContentResponse {
        val content = pages.joinToString("\n\n") { it.content }.trim()
        val html = pages.joinToString("") {
            "<div>${restoreCharacterTable(it.contentHtml, it.contentHtml)}</div>"
        }
        val images = pages.flatMap { it.images }.distinct()
        return ChapterContentResponse(
            content = content,
            image = images,
            contentHtml = html
        )
    }

    /**
     * Replaces the catalog chapter URL with a source-aware reader identifier.
     * Wenku8 keeps its numeric aid; Bili stores the source prefix on the book id.
     */
    fun toReaderVolumes(volumes: List<Volume>, storageId: String): List<Volume> =
        volumes.map { volume ->
            volume.copy(
                chapters = volume.chapters.map { chapter ->
                    chapter.copy(
                        url = "${DOMAIN}/novel/${NovelSource.remoteId(storageId)}/${chapter.cid}.html"
                    )
                }
            )
        }

    data class BiliChapterPage(
        val title: String?,
        val content: String,
        val contentHtml: String,
        val images: List<String>,
        val nextPageUrl: String?,
        val chapterId: String?
    )
}
