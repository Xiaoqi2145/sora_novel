package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.CommentResponse
import com.cyh128.hikari_novel.data.model.HomeBlock
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.ReplyResponse
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.UserInfo
import kotlinx.coroutines.CancellationException

/** Account operations that are meaningful only for a source with login. */
interface SourceAccount {
    fun currentAccountId(): String?
    fun isLoggedIn(): Boolean
    suspend fun refreshSession(): Result<Boolean>
    suspend fun getProfile(): Result<UserInfo>
    suspend fun signIn(): Result<Unit>
    fun logout()
}

/** Remote bookshelf operations; the implementation owns source-specific ids. */
interface RemoteBookshelfProvider {
    suspend fun isMember(book: BookKey): Result<Boolean>
    suspend fun add(book: BookKey): Result<Unit>
    suspend fun remove(book: BookKey): Result<Unit>
    /**
     * Site-defined membership snapshot used by compatibility views. A source
     * may return an empty list when it has no grouped remote bookshelf.
     */
    suspend fun entries(): Result<List<RemoteBookshelfEntry>>
}

data class RemoteBookshelfEntry(
    val book: BookKey,
    val sourceEntryId: String,
    val detailUrl: String,
    val title: String,
    val coverUrl: String,
    val groupId: Int?
)

interface VotingProvider {
    suspend fun vote(book: BookKey): Result<String>
}

interface CommentsProvider {
    suspend fun getComments(book: BookKey, page: Int): Result<CommentResponse>
    suspend fun getReplies(book: BookKey, replyUrl: String, page: Int): Result<ReplyResponse>
}

interface RecommendationProvider {
    suspend fun recommend(): Result<List<HomeBlock>>
}

interface DiscoveryProvider : RecommendationProvider {
    suspend fun category(category: String, sort: String, page: Int): Result<NovelCoverResponse>
    suspend fun ranking(ranking: String, page: Int): Result<NovelCoverResponse>
    suspend fun completion(page: Int): Result<NovelCoverResponse>
}

/**
 * Capabilities and callable implementations are published together, so a
 * boolean cannot disagree with the object that performs the operation.
 */
data class ProviderFeatures(
    val source: NovelSource,
    val account: SourceAccount? = null,
    val remoteBookshelf: RemoteBookshelfProvider? = null,
    val voting: VotingProvider? = null,
    val comments: CommentsProvider? = null,
    val discovery: DiscoveryProvider? = null,
    val contentCapabilities: SourceCapabilities = SourceCapabilities(),
    val recommendations: RecommendationProvider? = discovery
) {
    val capabilities: SourceCapabilities
        get() = SourceCapabilities(
            searchTitle = contentCapabilities.searchTitle,
            searchAuthor = contentCapabilities.searchAuthor,
            paginatedSearch = contentCapabilities.paginatedSearch,
            remoteBookshelf = remoteBookshelf != null,
            vote = voting != null,
            comments = comments != null,
            chapterDownload = contentCapabilities.chapterDownload
        )

    val hasDiscovery: Boolean get() = recommendations != null || discovery != null
}

interface ProviderFeatureRegistry {
    fun features(source: NovelSource): ProviderFeatures
    fun capabilities(source: NovelSource): SourceCapabilities = features(source).capabilities
    fun features(book: BookKey): ProviderFeatures = features(book.source)
}

internal fun <T> Result<T>.normalizeSourceFailure(): Result<T> = fold(
    onSuccess = { Result.success(it) },
    onFailure = { error ->
        if (error is CancellationException) throw error
        Result.failure(error.toSourceException())
    }
)
