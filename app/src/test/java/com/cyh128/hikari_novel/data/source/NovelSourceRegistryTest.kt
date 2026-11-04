package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.ChapterRef
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.NovelSearchQuery
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SourceCapabilities
import com.cyh128.hikari_novel.data.model.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelSourceRegistryTest {
    private val wenku8 = FakeProvider(NovelSource.WENKU8)
    private val bili = FakeProvider(NovelSource.BILINOVEL)
    private val registry = NovelSourceRegistry(setOf(wenku8, bili))

    @Test
    fun routesBySourceAndStorageId() {
        assertEquals(wenku8, registry.get(NovelSource.WENKU8))
        assertEquals(bili, registry.get("bili:2207"))
    }

    @Test
    fun exposesProvidersInStableSourceOrder() {
        assertEquals(listOf(wenku8, bili), registry.all())
    }

    @Test
    fun capabilitiesComeFromRegisteredFeatureObjects() {
        val provider = FullFakeProvider(NovelSource.WENKU8)
        val sourceRegistry = NovelSourceRegistry(setOf(provider, bili))

        val features = sourceRegistry.features(NovelSource.WENKU8)
        assertTrue(features.account != null)
        assertTrue(features.capabilities.remoteBookshelf)
        assertTrue(features.capabilities.vote)
        assertTrue(features.capabilities.comments)
        assertEquals(
            false,
            sourceRegistry.features(NovelSource.BILINOVEL).capabilities.remoteBookshelf
        )
    }

    @Test
    fun rejectsDuplicateProviders() {
        assertEquals(
            "Only one NovelProvider may be registered per source",
            runCatching {
                NovelSourceRegistry(setOf(wenku8, FakeProvider(NovelSource.WENKU8)))
            }.exceptionOrNull()?.message
        )
    }

    @Test
    fun rejectsAnUnregisteredSource() {
        val error = runCatching { NovelSourceRegistry(setOf(wenku8)) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    private class FakeProvider(
        override val source: NovelSource
    ) : NovelProvider {
        override val capabilities = SourceCapabilities()

        override suspend fun search(query: NovelSearchQuery): Result<NovelCoverResponse> =
            error("not used")

        override suspend fun getDetail(book: BookKey): Result<NovelInfo> =
            error("not used")

        override suspend fun getCatalog(book: BookKey): Result<List<Volume>> =
            error("not used")

        override suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse> =
            error("not used")

        override suspend fun downloadImage(url: String): Result<ByteArray> =
            error("not used")

        override fun detailUrl(book: BookKey): String = error("not used")
    }

    private class FullFakeProvider(
        override val source: NovelSource
    ) : NovelProvider,
        SourceAccount,
        RemoteBookshelfProvider,
        VotingProvider,
        CommentsProvider {
        override val capabilities = SourceCapabilities()

        override suspend fun search(query: NovelSearchQuery): Result<NovelCoverResponse> =
            error("not used")

        override suspend fun getDetail(book: BookKey): Result<NovelInfo> =
            error("not used")

        override suspend fun getCatalog(book: BookKey): Result<List<Volume>> =
            error("not used")

        override suspend fun getChapter(ref: ChapterRef): Result<ChapterContentResponse> =
            error("not used")

        override suspend fun downloadImage(url: String): Result<ByteArray> =
            error("not used")

        override fun detailUrl(book: BookKey): String = error("not used")

        override fun currentAccountId() = "u1"
        override fun isLoggedIn() = true
        override suspend fun refreshSession() = Result.success(true)
        override suspend fun getProfile() = error("not used")
        override suspend fun signIn(): Result<Unit> = error("not used")
        override fun logout() = Unit
        override suspend fun isMember(book: BookKey) = error("not used")
        override suspend fun add(book: BookKey) = error("not used")
        override suspend fun remove(book: BookKey) = error("not used")
        override suspend fun entries() = error("not used")
        override suspend fun vote(book: BookKey) = error("not used")
        override suspend fun getComments(book: BookKey, page: Int) = error("not used")
        override suspend fun getReplies(
            book: BookKey,
            replyUrl: String,
            page: Int
        ) = error("not used")
    }

}
