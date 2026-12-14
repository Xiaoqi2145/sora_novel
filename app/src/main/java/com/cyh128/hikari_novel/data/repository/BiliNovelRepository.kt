package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.source.remote.BiliHttpException
import com.cyh128.hikari_novel.data.source.remote.BiliNovelParser
import com.cyh128.hikari_novel.data.source.remote.SiteClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BiliNovelRepository @Inject constructor(
    private val network: SiteClient
) {
    private val searchCache = linkedMapOf<String, CachedSearch>()
    private val catalogCache = linkedMapOf<String, CachedCatalog>()

    suspend fun recommend() = request {
        val domain = BiliNovelParser.DOMAIN
        BiliNovelParser.parseHome(retryGet("$domain/", domain))
    }

    suspend fun getNovelInfo(url: String): Result<NovelInfo> = request {
        val canonicalUrl = BiliNovelParser.canonicalNovelUrl(url)
        val html = retryGet(canonicalUrl, BiliNovelParser.DOMAIN)
        val info = BiliNovelParser.parseInfo(html, url)
        info.copy(
            details = info.details.copy(sourceUrl = canonicalUrl)
        )
    }

    suspend fun getCatalog(id: String): Result<List<Volume>> = request {
        val novelId = BiliNovelParser.novelId(id)
        synchronized(catalogCache) {
            catalogCache[novelId]
                ?.takeIf { System.currentTimeMillis() - it.createdAt < CATALOG_CACHE_MS }
                ?.volumes
        } ?: run {
            val catalogUrl = BiliNovelParser.catalogUrl(novelId)
            val html = retryGet(catalogUrl, BiliNovelParser.canonicalNovelUrl(novelId))
            val volumes = BiliNovelParser.parseCatalog(html, novelId)
            synchronized(catalogCache) {
                catalogCache[novelId] = CachedCatalog(volumes, System.currentTimeMillis())
                if (catalogCache.size > MAX_CATALOG_CACHE_ENTRIES) {
                    catalogCache.remove(catalogCache.keys.first())
                }
            }
            volumes
        }
    }

    /** Return an already fetched catalog without another network request. */
    fun cachedCatalog(id: String): List<Volume>? {
        val novelId = BiliNovelParser.novelId(id)
        return synchronized(catalogCache) {
            catalogCache[novelId]
                ?.takeIf { System.currentTimeMillis() - it.createdAt < CATALOG_CACHE_MS }
                ?.volumes
        }
    }

    suspend fun getChapter(url: String): Result<ChapterContentResponse> = request {
        val pages = mutableListOf<BiliNovelParser.BiliChapterPage>()
        var next: String? = url
        var referer = BiliNovelParser.catalogUrl(BiliNovelParser.novelId(url))
        var pageCount = 0
        while (!next.isNullOrBlank()) {
            if (++pageCount > MAX_PAGES_PER_CHAPTER) {
                error("章节分页过多，已停止下载")
            }
            val currentUrl = next
            val html = retryGet(currentUrl, referer)
            val page = BiliNovelParser.parseChapter(html, currentUrl)
            pages += page
            referer = currentUrl
            next = page.nextPageUrl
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
                return network.biliDownload(candidate)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("图片下载失败：$url")
    }

    private suspend fun retryGet(url: String, referer: String): String = try {
        withTimeout(PAGE_TIMEOUT_MS) {
            retry { network.biliGet(url, referer) }
        }
    } catch (error: TimeoutCancellationException) {
        throw IOException("哔哩轻小说请求超时", error)
    }

    private suspend fun <T> retry(block: suspend () -> T): T {
        var last: Throwable? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                return block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                last = error
                // Do not automatically repeat denied requests or interactive challenges.
                if (error is BiliHttpException && error.isAccessDenied) break
                if (attempt == MAX_ATTEMPTS) break
                val waitMillis = if (error is BiliHttpException) {
                    error.retryAfterMillis?.coerceIn(500L, 4_000L)
                        ?: 750L * attempt
                } else {
                    350L * attempt
                }
                kotlinx.coroutines.delay(waitMillis)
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
        const val MAX_ATTEMPTS = 2
        const val PAGE_TIMEOUT_MS = 42_000L
        const val MAX_PAGES_PER_CHAPTER = 20
        const val SEARCH_CACHE_MS = 5 * 60 * 1000L
        const val MAX_SEARCH_CACHE_ENTRIES = 20
        const val CATALOG_CACHE_MS = 5 * 60 * 1000L
        const val MAX_CATALOG_CACHE_ENTRIES = 8
    }

    private data class CachedSearch(
        val response: NovelCoverResponse,
        val createdAt: Long
    )

    private data class CachedCatalog(
        val volumes: List<Volume>,
        val createdAt: Long
    )
}
