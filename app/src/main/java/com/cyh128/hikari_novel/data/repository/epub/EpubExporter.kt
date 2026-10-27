package com.cyh128.hikari_novel.data.repository.epub

import android.content.Context
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.Novel
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.repository.BiliNovelRepository
import com.cyh128.hikari_novel.data.repository.ReaderRepository
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.source.remote.BiliNovelParser
import com.cyh128.hikari_novel.data.source.remote.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds a standards-compliant EPUB 3 archive from a novel catalog.
 *
 * EPUB is a ZIP whose first entry is an uncompressed `mimetype`. Every chapter
 * is resolved through [ReaderRepository], so a full export works even when the
 * user has not pre-downloaded the book. Bili chapters keep their original HTML
 * so illustrations stay between the correct paragraphs.
 */
@Singleton
class EpubExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val readerRepository: ReaderRepository,
    private val biliNovelRepository: BiliNovelRepository,
    private val network: Network,
    private val wenku8Repository: Wenku8Repository
) {
    suspend fun export(
        novel: Novel,
        info: NovelInfo,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val refs = novel.volume.flatMapIndexed { volumeIndex, volume ->
                volume.chapters.mapIndexed { chapterIndex, chapter ->
                    ChapterRef(novel.aid, chapter.cid, volumeIndex, chapterIndex, chapter.chapterTitle)
                }
            }
            require(refs.isNotEmpty()) { "目录为空，无法导出 EPUB" }

            val outputDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "epub")
                .apply { mkdirs() }
            val output = File(outputDir, "${safeFileName(info.title.ifBlank { novel.title })}.epub")
            val temporary = File(outputDir, output.name + ".tmp")
            temporary.delete()

            val bookId = "urn:uuid:${UUID.randomUUID()}"
            val modified = isoTime()
            val chapters = mutableListOf<RenderedChapter>()
            refs.forEachIndexed { index, ref ->
                ensureActive()
                val loaded = readerRepository.load(ref).getOrElse { error ->
                    throw IllegalStateException("第 ${index + 1} 章加载失败：${error.message}", error)
                }.first
                chapters += RenderedChapter(
                    ref = ref,
                    html = toXhtmlBody(loaded.contentHtml, loaded.content),
                    images = loaded.images
                )
                onProgress(index + 1, refs.size)
            }

            ZipOutputStream(FileOutputStream(temporary).buffered()).use { zip ->
                zip.putNextEntryStored("mimetype")
                zip.write("application/epub+zip".toByteArray(StandardCharsets.US_ASCII))
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                zip.closeEntry()

                val manifest = StringBuilder()
                val spine = StringBuilder()
                val navItems = StringBuilder()
                val ncxItems = StringBuilder()
                val resources = linkedMapOf<String, ByteArray>()
                var imageCounter = 0
                var navCounter = 0
                val coverHref = downloadCover(info.imgUrl, info.source)?.let { (extension, bytes) ->
                    val href = "images/cover.$extension"
                    resources[href] = bytes
                    manifest.appendLine(
                        """<item id="cover-image" href="$href" media-type="${mediaType(extension)}" properties="cover-image"/>"""
                    )
                    href
                }

                chapters.forEachIndexed { chapterIndex, chapter ->
                    ensureActive()
                    val fileName = "chapter_${chapterIndex + 1}.xhtml"
                    val body = replaceImages(chapter.html, chapter.images) { _, url ->
                        runCatching {
                            val extension = extensionFor(url)
                            val href = "images/chapter_${chapterIndex + 1}_${++imageCounter}.$extension"
                            resources[href] = downloadImage(url, info.source)
                            href
                        }.getOrNull()
                    }
                    zip.putNextEntry(ZipEntry("OEBPS/$fileName"))
                    zip.write(
                        xhtmlDocument(
                            title = chapter.ref.title,
                            body = """<h1>${escape(chapter.ref.title)}</h1>$body""",
                            css = "../styles/book.css"
                        ).toByteArray(StandardCharsets.UTF_8)
                    )
                    zip.closeEntry()
                    manifest.appendLine(
                        """<item id="chapter-${chapterIndex + 1}" href="$fileName" media-type="application/xhtml+xml"/>"""
                    )
                    spine.appendLine("""<itemref idref="chapter-${chapterIndex + 1}"/>""")
                    navItems.appendLine(
                        """<li><a href="$fileName">${escape(chapter.ref.title)}</a></li>"""
                    )
                    ncxItems.appendLine(
                        """<navPoint id="navPoint-${++navCounter}" playOrder="$navCounter"><navLabel><text>${escape(chapter.ref.title)}</text></navLabel><content src="$fileName"/></navPoint>"""
                    )
                }

                zip.putNextEntry(ZipEntry("OEBPS/styles/book.css"))
                zip.write(BOOK_CSS.toByteArray(StandardCharsets.UTF_8))
                zip.closeEntry()
                manifest.appendLine("""<item id="book-css" href="styles/book.css" media-type="text/css"/>""")

                zip.putNextEntry(ZipEntry("OEBPS/nav.xhtml"))
                zip.write(
                    xhtmlDocument(
                        title = "目录",
                        body = """<nav epub:type="toc" id="toc"><h1>目录</h1><ol>$navItems</ol></nav>""",
                        css = "styles/book.css",
                        extraNamespaces = """xmlns:epub="http://www.idpf.org/2007/ops""""
                    ).toByteArray(StandardCharsets.UTF_8)
                )
                zip.closeEntry()
                manifest.appendLine("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")

                zip.putNextEntry(ZipEntry("OEBPS/toc.ncx"))
                zip.write(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                      <head><meta name="dtb:uid" content="$bookId"/><meta name="dtb:depth" content="1"/><meta name="dtb:totalPageCount" content="0"/><meta name="dtb:maxPageNumber" content="0"/></head>
                      <docTitle><text>${escape(info.title)}</text></docTitle>
                      <navMap>$ncxItems</navMap>
                    </ncx>
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                zip.closeEntry()
                manifest.appendLine("""<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""")

                resources.forEach { (href, _) ->
                    val extension = href.substringAfterLast('.', "jpg")
                    manifest.appendLine(
                        """<item id="image-${href.replace(Regex("[^A-Za-z0-9]"), "_")}" href="$href" media-type="${mediaType(extension)}"/>"""
                    )
                }

                zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zip.write(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:identifier id="book-id">$bookId</dc:identifier>
                        <dc:title>${escape(info.title)}</dc:title>
                        <dc:creator>${escape(info.author)}</dc:creator>
                        <dc:language>zh-CN</dc:language>
                        <dc:source>${escape(info.sourceUrl)}</dc:source>
                        <dc:description>${escape(BiliNovelParser.htmlToText(info.descriptionHtml))}</dc:description>
                        <meta property="dcterms:modified">$modified</meta>
                        ${if (coverHref != null) """<meta name="cover" content="cover-image"/>""" else ""}
                      </metadata>
                      <manifest>$manifest</manifest>
                      <spine toc="ncx">$spine</spine>
                    </package>
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                zip.closeEntry()

                resources.forEach { (href, bytes) ->
                    zip.putNextEntry(ZipEntry("OEBPS/$href"))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
            if (output.exists()) output.delete()
            check(temporary.renameTo(output)) { "无法保存 EPUB 文件" }
            Result.success(output)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private suspend fun downloadCover(url: String, source: NovelSource): Pair<String, ByteArray>? {
        if (url.isBlank()) return null
        return runCatching {
            val extension = extensionFor(url)
            extension to downloadImage(url, source)
        }.getOrNull()
    }

    private suspend fun downloadImage(url: String, source: NovelSource): ByteArray {
        if (url.startsWith("file:")) {
            return File(java.net.URI(url)).readBytes()
        }
        if (url.startsWith("data:image")) {
            return java.util.Base64.getDecoder().decode(url.substringAfter(',', ""))
        }
        return if (source == NovelSource.BILINOVEL) {
            biliNovelRepository.downloadImage(url)
        } else {
            network.downloadBytes(url, "https://${wenku8Repository.getWenku8Node()}/")
        }
    }

    private suspend fun replaceImages(
        html: String,
        images: List<String>,
        resolve: suspend (index: Int, url: String) -> String?
    ): String {
        val document = Jsoup.parseBodyFragment(html)
        document.select("img").forEachIndexed { index, image ->
            val source = image.attr("src").ifBlank { images.getOrNull(index).orEmpty() }
            if (source.isBlank()) {
                image.remove()
            } else {
                val href = resolve(index, source)
                if (href == null) image.remove() else image.attr("src", href)
            }
        }
        document.select("img").forEach { image ->
            image.removeAttr("loading")
            image.removeAttr("decoding")
            image.removeAttr("data-src")
            image.removeAttr("data-original")
        }
        return document.body().html()
    }

    private fun toXhtmlBody(html: String?, plainText: String): String {
            val body = if (html.isNullOrBlank()) {
            plainText.split('\n').joinToString("") { "<p>${escape(it)}</p>" }
        } else {
            sanitizeXhtml(Jsoup.parseBodyFragment(html).body())
        }
        return body.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "<br/>")
    }

    private fun sanitizeXhtml(body: Element): String {
        body.select("script, style, iframe, object, embed").remove()
        body.select("[contenteditable], [onclick], [onload], [onerror]").forEach {
            it.removeAttr("contenteditable")
            it.removeAttr("onclick")
            it.removeAttr("onload")
            it.removeAttr("onerror")
        }
        body.select("img").forEach { image ->
            image.removeAttr("loading")
            image.removeAttr("decoding")
            image.removeAttr("data-src")
            image.removeAttr("data-original")
            image.attr("alt", image.attr("alt").ifBlank { "" })
        }
        return body.html()
    }

    private fun xhtmlDocument(
        title: String,
        body: String,
        css: String,
        extraNamespaces: String = ""
    ): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE html>
        <html xmlns="http://www.w3.org/1999/xhtml" $extraNamespaces xml:lang="zh-CN" lang="zh-CN">
          <head>
            <meta charset="UTF-8"/>
            <title>${escape(title)}</title>
            <link rel="stylesheet" type="text/css" href="$css"/>
          </head>
          <body>$body</body>
        </html>
    """.trimIndent()

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun safeFileName(value: String): String =
        value.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(120)
            .ifBlank { "novel" }

    internal fun extensionFor(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        return clean.substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("jpg", "jpeg", "png", "gif", "webp", "svg") }
            ?: "jpg"
    }

    internal fun mediaType(extension: String): String = when (extension) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        else -> "image/jpeg"
    }

    internal fun isoTime(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

    private fun ZipOutputStream.putNextEntryStored(name: String) {
        val entry = ZipEntry(name)
        entry.method = ZipEntry.STORED
        entry.size = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII).size.toLong()
        entry.compressedSize = entry.size
        entry.crc = CRC32().apply {
            update("application/epub+zip".toByteArray(StandardCharsets.US_ASCII))
        }.value
        putNextEntry(entry)
    }

    private data class RenderedChapter(
        val ref: ChapterRef,
        val html: String,
        val images: List<String>
    )

    private companion object {
        const val BOOK_CSS = """
            body { font-family: serif; line-height: 1.75; margin: 1em; }
            h1 { font-size: 1.4em; margin: 1.2em 0; }
            p { margin: 0.45em 0; text-indent: 2em; }
            img { display: block; max-width: 100%; height: auto; margin: 1em auto; }
        """
    }
}
