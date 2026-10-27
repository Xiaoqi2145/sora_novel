package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.source.remote.BiliNovelParser
import com.cyh128.hikari_novel.data.source.remote.Network
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BiliNovelRepository @Inject constructor(
    private val network: Network
) {
    private val searchCache = linkedMapOf<String, CachedSearch>()

    suspend fun getNovelInfo(url: String): Result<NovelInfo> = request {
        val html = network.biliGet(BiliNovelParser.canonicalNovelUrl(url))
        BiliNovelParser.parseInfo(html, url).copy(
            source = NovelSource.BILINOVEL,
            sourceUrl = BiliNovelParser.canonicalNovelUrl(url)
        )
    }

    suspend fun getCatalog(id: String): Result<List<Volume>> = request {
        val html = network.biliGet(BiliNovelParser.catalogUrl(BiliNovelParser.novelId(id)))
        BiliNovelParser.parseCatalog(html, BiliNovelParser.novelId(id))
    }

    suspend fun getChapter(url: String): Result<ChapterContentResponse> = request {
        val pages = mutableListOf<BiliNovelParser.BiliChapterPage>()
        var next: String? = url
        var pageCount = 0
        while (!next.isNullOrBlank()) {
            if (++pageCount > MAX_PAGES_PER_CHAPTER) {
                error("章节分页过多，已停止下载")
            }
            val html = retryGet(next)
            val page = BiliNovelParser.parseChapter(html, next)
            pages += page
            next = page.nextPageUrl
            if (next != null) delay(REQUEST_INTERVAL_MS)
        }
        BiliNovelParser.chapterPageToResponse(pages)
    }

    suspend fun searchNovel(keyword: String): Result<NovelCoverResponse> = request {
        val cacheKey = keyword.trim()
        synchronized(searchCache) {
            searchCache[cacheKey]
                ?.takeIf { System.currentTimeMillis() - it.createdAt < SEARCH_CACHE_MS }
                ?.response
        } ?: BiliNovelParser.parseSearch(network.biliSearch(keyword)).also { response ->
            synchronized(searchCache) {
                searchCache[cacheKey] = CachedSearch(
                    response = response,
                    createdAt = System.currentTimeMillis()
                )
                if (searchCache.size > MAX_SEARCH_CACHE_ENTRIES) {
                    searchCache.remove(searchCache.keys.first())
                }
            }
        }
    }

    suspend fun warmSearch() = network.warmBiliSearch()

    /** URL used by the reader for a chapter id in this book. */
    fun chapterUrl(storageId: String, cid: String): String =
        "${BiliNovelParser.DOMAIN}/novel/${NovelSource.remoteId(storageId)}/$cid.html"

    fun supportsNovelUrl(url: String): Boolean = BiliNovelParser.supportsUrl(url)

    fun canonicalNovelUrl(url: String): String = BiliNovelParser.canonicalNovelUrl(url)

    suspend fun downloadImage(url: String): ByteArray {
        if (url.startsWith("file:")) {
            return java.io.File(java.net.URI(url)).readBytes()
        }
        if (url.startsWith("data:image")) {
            val payload = url.substringAfter(',', "")
            return java.util.Base64.getDecoder().decode(payload)
        }
        var last: Throwable? = null
        for (candidate in BiliNovelParser.imageCandidates(url)) {
            try {
                return retry { network.biliDownload(candidate) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("图片下载失败：$url")
    }

    private suspend fun retryGet(url: String): String = retry { network.biliGet(url) }

    private suspend fun <T> retry(block: suspend () -> T): T {
        var last: Throwable? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                return block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                last = error
                if (attempt == MAX_ATTEMPTS) break
                delay(350L * attempt)
            }
        }
        throw last ?: IllegalStateException("哔哩轻小说请求失败")
    }

    private suspend fun <T> request(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val MAX_PAGES_PER_CHAPTER = 20
        const val REQUEST_INTERVAL_MS = 250L
        const val SEARCH_CACHE_MS = 5 * 60 * 1000L
        const val MAX_SEARCH_CACHE_ENTRIES = 20
    }

    private data class CachedSearch(
        val response: NovelCoverResponse,
        val createdAt: Long
    )
}
