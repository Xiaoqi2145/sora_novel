package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.CommentResponse
import com.cyh128.hikari_novel.data.model.HomeBlock
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.ReplyResponse
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchField
import com.cyh128.hikari_novel.data.model.SearchPage
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.UserInfo
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.repository.Wenku8Repository
import com.cyh128.hikari_novel.data.source.AccountContextStore
import com.cyh128.hikari_novel.data.source.remote.Network
import com.cyh128.hikari_novel.util.urlEncode
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Wenku8NovelProvider @Inject constructor(
    private val repository: Wenku8Repository,
    private val network: Network,
    private val accountContexts: AccountContextStore
) : NovelProvider,
    SourceAccount,
    RemoteBookshelfProvider,
    VotingProvider,
    CommentsProvider,
    DiscoveryProvider {
    override val source = NovelSource.WENKU8

    override val capabilities = SourceCapabilities(
        searchTitle = true,
        searchAuthor = true,
        paginatedSearch = true,
        chapterDownload = true
    )

    override suspend fun search(query: NovelSearchQuery): Result<SearchPage> =
        (when (query.field) {
            SearchField.TITLE -> repository.searchNovelByTitle(
                query.keyword.urlEncode(),
                query.page
            )

            SearchField.AUTHOR -> repository.searchNovelByAuthor(
                query.keyword.urlEncode(),
                query.page
            )
        }).normalizeSourceFailure().map { response ->
            SearchPage(
                items = response.curPage,
                nextPage = query.page.takeIf { it < response.maxNum }?.plus(1)
            )
        }

    override suspend fun getDetail(book: BookKey): Result<NovelInfo> {
        requireSource(book)
        return repository.getNovelInfo(
            "https://${repository.getWenku8Node()}/modules/article/articleinfo.php?id=${book.remoteId}"
        ).normalizeSourceFailure()
    }

    override suspend fun getCatalog(book: BookKey): Result<List<Volume>> {
        requireSource(book)
        return repository.getChapter(
            "https://${repository.getWenku8Node()}/modules/article/reader.php?aid=${book.remoteId}"
        ).normalizeSourceFailure()
    }

    override suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse> {
        val book = BookKey.fromStorageId(ref.aid)
        requireSource(book)
        return repository.getNovelContent(book.remoteId, ref.cid).normalizeSourceFailure()
    }

    override suspend fun downloadImage(url: String): Result<ByteArray> =
        runCatching { network.downloadBytes(url) }.normalizeSourceFailure()

    override fun detailUrl(book: BookKey): String =
        "https://${repository.getWenku8Node()}/modules/article/articleinfo.php?id=${book.remoteId}"

    override fun currentAccountId(): String? = repository.username

    override fun isLoggedIn(): Boolean = repository.hasStoredLogin()

    override suspend fun refreshSession(): Result<Boolean> =
        repository.isOnline().normalizeSourceFailure().map { online ->
            if (online && accountContexts.snapshot(source) == null) {
                accountContexts.setAccount(source, currentAccountId())
            }
            online
        }

    override suspend fun getProfile(): Result<UserInfo> =
        repository.getUserInfo().normalizeSourceFailure()

    override suspend fun signIn(): Result<Unit> {
        val context = accountContexts.capture(source, currentAccountId())
            ?: return Result.failure(loginRequired())
        return repository.sign().normalizeSourceFailure()
            .mapCatching {
                accountContexts.requireCurrent(context)
                Unit
            }
    }

    override fun logout() {
        accountContexts.invalidate(source)
        repository.clearLoginInfo()
    }

    private suspend fun findRemoteEntry(book: BookKey): Result<RemoteBookshelfEntry?> =
        repository.getBookshelf(0).normalizeSourceFailure().map { shelf ->
            shelf.list.firstOrNull { it.aid == book.remoteId }?.let {
                RemoteBookshelfEntry(
                    book = book,
                    sourceEntryId = it.bid,
                    detailUrl = it.detailUrl,
                    title = it.title,
                    coverUrl = it.img,
                    groupId = 0
                )
            }
        }

    override suspend fun isMember(book: BookKey): Result<Boolean> =
        findRemoteEntry(book).map { it != null }

    override suspend fun add(book: BookKey): Result<Unit> {
        requireSource(book)
        val context = accountContexts.capture(source, currentAccountId())
            ?: return Result.failure(loginRequired())
        return repository.addNovel(book.remoteId).normalizeSourceFailure().mapCatching { success ->
            if (!success) error("加入远程书架失败")
            accountContexts.requireCurrent(context)
            if (findRemoteEntry(book).getOrElse { throw it } == null) {
                error("加入远程书架后未确认成员关系")
            }
        }
    }

    override suspend fun remove(book: BookKey): Result<Unit> {
        requireSource(book)
        val context = accountContexts.capture(source, currentAccountId())
            ?: return Result.failure(loginRequired())
        return findRemoteEntry(book).mapCatching { entry ->
            entry
                ?: error("远程书架中未找到此书")
            repository.removeNovel(entry.sourceEntryId).normalizeSourceFailure()
                .getOrElse { throw it }
            accountContexts.requireCurrent(context)
        }
    }

    override suspend fun entries(): Result<List<RemoteBookshelfEntry>> {
        val shelves = (0..5).map { groupId ->
            repository.getBookshelf(groupId).normalizeSourceFailure()
                .getOrElse { return Result.failure(it) }
                .list
                .map { entry -> groupId to entry }
        }
        return Result.success(
            shelves.flatten().map { (groupId, entry) ->
                RemoteBookshelfEntry(
                    book = BookKey(source, entry.aid),
                    sourceEntryId = entry.bid,
                    detailUrl = entry.detailUrl,
                    title = entry.title,
                    coverUrl = entry.img,
                    groupId = groupId
                )
            }
        )
    }

    override suspend fun vote(book: BookKey): Result<String> {
        requireSource(book)
        val context = accountContexts.capture(source, currentAccountId())
            ?: return Result.failure(loginRequired())
        return repository.novelVote(book.remoteId).normalizeSourceFailure().mapCatching { message ->
            accountContexts.requireCurrent(context)
            message
        }
    }

    override suspend fun getComments(book: BookKey, page: Int): Result<CommentResponse> {
        requireSource(book)
        return repository.getComment(book.remoteId, page).normalizeSourceFailure()
    }

    override suspend fun getReplies(
        book: BookKey,
        replyUrl: String,
        page: Int
    ): Result<ReplyResponse> {
        requireSource(book)
        return repository.getReply(replyUrl, page).normalizeSourceFailure()
    }

    override suspend fun recommend(): Result<List<HomeBlock>> =
        repository.getRecommend().normalizeSourceFailure()

    override suspend fun category(
        category: String,
        sort: String,
        page: Int
    ): Result<NovelCoverResponse> =
        repository.getNovelByCategory(category, sort, page).normalizeSourceFailure()

    override suspend fun ranking(ranking: String, page: Int): Result<NovelCoverResponse> =
        repository.getNovelByRanking(ranking, page).normalizeSourceFailure()

    override suspend fun completion(page: Int): Result<NovelCoverResponse> =
        repository.getCompletionNovel(page).normalizeSourceFailure()

    private fun loginRequired() = SourceException(
        SourceErrorKind.LOGIN_REQUIRED,
        "此操作需要登录"
    )
}
