package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchField
import com.cyh128.hikari_novel.data.model.SearchPage
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.repository.BiliNovelRepository
import com.cyh128.hikari_novel.data.source.remote.BiliNovelParser
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BiliNovelProvider @Inject constructor(
    private val repository: BiliNovelRepository
) : NovelProvider, RecommendationProvider {
    override suspend fun recommend() = repository.recommend().normalizeSourceFailure()

    override val source = NovelSource.BILINOVEL
    override val searchPageUrl get() = BiliNovelParser.searchUrl()

    override val capabilities = SourceCapabilities(
        searchTitle = true,
        searchAuthor = false,
        paginatedSearch = false,
        remoteBookshelf = false,
        vote = false,
        comments = false,
        chapterDownload = true
    )

    override suspend fun search(query: NovelSearchQuery): Result<SearchPage> {
        if (query.field != SearchField.TITLE || query.page != 1) {
            return Result.failure(
                SourceException(
                    SourceErrorKind.UNSUPPORTED,
                    "哔哩轻小说目前只支持第一页标题搜索"
                )
            )
        }
        return repository.searchNovel(query.keyword).normalizeSourceFailure().map { response ->
            SearchPage(items = response.curPage, nextPage = null)
        }
    }

    override suspend fun getDetail(book: BookKey): Result<NovelInfo> {
        requireSource(book)
        return repository.getNovelInfo(BiliNovelParser.canonicalNovelUrl(book.remoteId))
            .normalizeSourceFailure()
    }

    override suspend fun getCatalog(book: BookKey): Result<List<Volume>> {
        requireSource(book)
        return repository.getCatalog(book.remoteId).normalizeSourceFailure().map { volumes ->
            BiliNovelParser.toReaderVolumes(volumes, book.storageId)
        }
    }

    override suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse> {
        val book = BookKey.fromStorageId(ref.aid)
        requireSource(book)
        return repository.getChapter(repository.chapterUrl(book.storageId, ref.cid))
            .normalizeSourceFailure()
    }

    override suspend fun downloadImage(url: String): Result<ByteArray> =
        runCatching { repository.downloadImage(url) }.normalizeSourceFailure()

    override fun detailUrl(book: BookKey): String =
        BiliNovelParser.canonicalNovelUrl(book.remoteId)

}
