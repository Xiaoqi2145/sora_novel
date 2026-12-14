package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchPage
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.Volume

/**
 * Source-facing contract shared by search, detail and reader flows.
 *
 * Site-specific account or editorial features stay outside this interface and
 * are advertised through [capabilities].
 */
interface NovelProvider {
    val source: NovelSource
    val capabilities: SourceCapabilities

    val searchPageUrl: String? get() = null

    suspend fun search(query: NovelSearchQuery): Result<SearchPage>
    suspend fun getDetail(book: BookKey): Result<NovelInfo>
    suspend fun getCatalog(book: BookKey): Result<List<Volume>>
    suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse>
    suspend fun downloadImage(url: String): Result<ByteArray>

    /**
     * Provider-owned page used by "open source" actions. Keeping this in the
     * contract prevents UI code from rebuilding site-specific URLs.
     */
    fun detailUrl(book: BookKey): String
}

interface NovelProviderRegistry {
    fun get(source: NovelSource): NovelProvider
    fun get(storageId: String): NovelProvider = get(NovelSource.fromStorageId(storageId))
    fun get(book: BookKey): NovelProvider = get(book.source)
    fun all(): List<NovelProvider>
}

/** Validate the book identity before an adapter performs any site-specific work. */
internal fun NovelProvider.requireSource(book: BookKey) {
    require(book.source == source) {
        "${book.source} book routed to $source provider"
    }
}
