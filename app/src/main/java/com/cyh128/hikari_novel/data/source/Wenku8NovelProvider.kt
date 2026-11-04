package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchField
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.source.remote.Network
import com.cyh128.hikari_novel.util.urlEncode
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Wenku8NovelProvider @Inject constructor(
    private val repository: Wenku8Repository,
    private val network: Network
) : NovelProvider {
    override val source = NovelSource.WENKU8

    override val capabilities = SourceCapabilities(
        searchTitle = true,
        searchAuthor = true,
        paginatedSearch = true,
        remoteBookshelf = true,
        vote = true,
        comments = true,
        chapterDownload = true
    )

    override suspend fun search(query: NovelSearchQuery): Result<NovelCoverResponse> =
        when (query.field) {
            SearchField.TITLE -> repository.searchNovelByTitle(
                query.keyword.urlEncode(),
                query.page
            )

            SearchField.AUTHOR -> repository.searchNovelByAuthor(
                query.keyword.urlEncode(),
                query.page
            )
        }

    override suspend fun getDetail(book: BookKey): Result<NovelInfo> {
        requireSource(book)
        return repository.getNovelInfo(
            "https://${repository.getWenku8Node()}/modules/article/articleinfo.php?id=${book.remoteId}"
        )
    }

    override suspend fun getCatalog(book: BookKey): Result<List<Volume>> {
        requireSource(book)
        return repository.getChapter(
            "https://${repository.getWenku8Node()}/modules/article/reader.php?aid=${book.remoteId}"
        )
    }

    override suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse> {
        val book = BookKey.fromStorageId(ref.aid)
        requireSource(book)
        return repository.getNovelContent(book.remoteId, ref.cid)
    }

    override suspend fun downloadImage(url: String): Result<ByteArray> = runCatching {
        network.downloadBytes(url)
    }

    override fun detailUrl(book: BookKey): String =
        "https://${repository.getWenku8Node()}/modules/article/articleinfo.php?id=${book.remoteId}"

}
