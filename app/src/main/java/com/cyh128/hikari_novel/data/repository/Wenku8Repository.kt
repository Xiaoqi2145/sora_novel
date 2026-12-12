package com.cyh128.hikari_novel.data.repository

import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.data.model.Bookshelf
import com.cyh128.hikari_novel.data.model.ChapterContentResponse
import com.cyh128.hikari_novel.data.model.CommentResponse
import com.cyh128.hikari_novel.data.model.EmptyException
import com.cyh128.hikari_novel.data.model.HomeBlock
import com.cyh128.hikari_novel.data.model.InFiveSecondException
import com.cyh128.hikari_novel.data.model.LoginResponse
import com.cyh128.hikari_novel.data.model.LoginSession
import com.cyh128.hikari_novel.data.model.NetworkException
import com.cyh128.hikari_novel.data.model.NovelCoverResponse
import com.cyh128.hikari_novel.data.model.NovelInfo
import com.cyh128.hikari_novel.data.model.ReplyResponse
import com.cyh128.hikari_novel.data.model.SignedInException
import com.cyh128.hikari_novel.data.model.SimpleNovelCover
import com.cyh128.hikari_novel.data.model.TempSignInException
import com.cyh128.hikari_novel.data.model.UserInfo
import com.cyh128.hikari_novel.data.model.Volume
import com.cyh128.hikari_novel.data.source.local.mmkv.AppConfig
import com.cyh128.hikari_novel.data.source.local.mmkv.LoginInfo
import com.cyh128.hikari_novel.data.source.AccountContextStore
import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.remote.SiteClient
import com.cyh128.hikari_novel.data.source.remote.Wenku8WebPage
import com.cyh128.hikari_novel.util.HttpCodeParser
import com.cyh128.hikari_novel.util.ResourceUtil
import com.cyh128.hikari_novel.util.Wenku8Parser
import com.cyh128.hikari_novel.util.urlEncode
import kotlinx.coroutines.CancellationException
import org.jsoup.HttpStatusException
import rxhttp.awaitResult
import rxhttp.wrapper.entity.KeyValuePair
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Wenku8Repository @Inject constructor(
    private val appConfig: AppConfig,
    private val network: SiteClient,
    private val loginInfo: LoginInfo,
    private val accountContexts: AccountContextStore
) : BookshelfRemote {
    var username: String?
        get() = loginInfo.username
        set(value) {
            loginInfo.username = value
        }
    var password: String?
        get() = loginInfo.password
        set(value) {
            loginInfo.password = value
        }
    var cookie: String?
        get() = loginInfo.cookie
        set(value) {
            loginInfo.cookie = value
            accountContexts.setAccount(NovelSource.WENKU8, username)
        }
    var expDate: Long?
        get() = loginInfo.expDate
        set(value) {
            loginInfo.expDate = value
        }
    private val sessionCookie: String
        get() = cookie ?: ""

    /**
     * Whether the stored Wenku8 session can be used for account-only actions.
     * App entry stays anonymous-friendly; this gate is applied per action.
     */
    fun hasStoredLogin(): Boolean = LoginSession.isUsable(
        username = username,
        password = password,
        cookie = cookie,
        expiresAt = expDate
    )

    /** Restore the account generation for a usable session without a network call. */
    fun restoreAccountContext() {
        if (hasStoredLogin()) accountContexts.setAccount(NovelSource.WENKU8, username)
    }

    fun clearLoginInfo() {
        accountContexts.invalidate(NovelSource.WENKU8)
        username = null
        password = null
        expDate = null
        cookie = null
    }

    //登录
    suspend fun login(
        username: String = this.username!!,
        password: String = this.password!!,
        checkcode: String,
        usecookie: String
    ): Result<LoginResponse> {
        network.login("https://${getWenku8Node()}/login.php", username, password, checkcode, usecookie)
            .awaitResult { body ->
                try {
                    if (body.code() != 200) {
                        body.errorBody()?.close()
                        return Result.failure(NetworkException(HttpCodeParser.parser(body.code())))
                    } else {
                        val html = Wenku8WebPage.decodeHtml(checkNotNull(body.body()))
                        val response = LoginResponse.empty()
                        Wenku8Parser.isLoginInfoCorrect(html, response)
                        Wenku8Parser.isLoginSuccessful(html, response)
                        return Result.success(response)
                    }
                } catch (e: Exception) {
                    return Result.failure(NetworkException(ResourceUtil.getString(R.string.network_error_msg)))
                }
            }.onFailure {
                return Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }

    //根据排名获取小说列表
    suspend fun getNovelByRanking(ranking: String, index: Int): Result<NovelCoverResponse> =
        getNovelList("/modules/article/toplist.php?sort=$ranking&page=$index")

    //根据分类获取小说列表
    suspend fun getNovelByCategory(
        category: String,
        sort: String,
        index: Int
    ): Result<NovelCoverResponse> =
        getNovelList("/modules/article/tags.php?t=$category&v=$sort&page=$index")

    //获取小说信息
    suspend fun getNovelInfo(url: String): Result<NovelInfo> =
        getWebPage(url) { Wenku8Parser.getNovelInfo(it.html) }

    suspend fun getCatalog(aid: String): Result<List<Volume>> {
        val bookId = aid.toLongOrNull()?.takeIf { it > 0 && it.toString() == aid }
            ?: return Result.failure(IllegalArgumentException("Invalid Wenku8 book ID"))
        // This is the public catalog linked from the site's book detail page.
        val requestUrl = "https://${getWenku8Node()}/novel/${bookId / 1000}/$bookId/index.htm"
        return network.get(requestUrl, "").awaitResult {}.mapCatching { response ->
            if (response.code() != 200) {
                response.errorBody()?.close()
                throw HttpStatusException("Wenku8 catalog", response.code(), requestUrl)
            }
            val body = checkNotNull(response.body()) { "Wenku8 catalog response has no body" }
            val charset = body.contentType()?.charset()?.name()
            val volumes = body.byteStream().use { Wenku8Parser.parseStaticCatalog(it, charset) }
            check(volumes.isNotEmpty()) { "Wenku8 catalog has no recognizable chapters" }
            volumes
        }
    }

    //加入书库
    suspend fun addNovel(aid: String): Result<Boolean> =
        getWebPage(webUrl("/modules/article/addbookcase.php?bid=$aid")) { Wenku8Parser.addNovel(it.html) }

    //移出书库
    suspend fun removeNovel(bid: String): Result<Any?> {
        network.get("https://${getWenku8Node()}/modules/article/bookcase.php?delid=$bid", sessionCookie)
            .awaitResult {
                return Result.success(null)
            }.onFailure {
                return Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }

    //从列表移出书库
    suspend fun removeNovelFromList(list: List<String>, classId: Int): Result<Any?> {
        val pairs = mutableListOf<KeyValuePair>()
        list.forEach { pairs.add(KeyValuePair("checkid[]", it, false)) }
        pairs.add(KeyValuePair("classlist", classId, false))
        pairs.add(KeyValuePair("checkall", "checkall", false))
        pairs.add(KeyValuePair("newclassid", -1, false))
        pairs.add(KeyValuePair("classid", classId, false))

        network.post("https://${getWenku8Node()}/modules/article/bookcase.php", sessionCookie, pairs)
            .awaitResult {
                return Result.success(null)
            }.onFailure {
                return Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }

    //移动到其它书架
    suspend fun moveNovelToOther(list: List<String>, classId: Int, newClassId: Int): Result<Any?> {
        val pairs = mutableListOf<KeyValuePair>()
        list.forEach { pairs.add(KeyValuePair("checkid[]", it, false)) }
        pairs.add(KeyValuePair("classlist", classId, false))
        pairs.add(KeyValuePair("checkall", "checkall", false))
        pairs.add(KeyValuePair("newclassid", newClassId, false))
        pairs.add(KeyValuePair("classid", classId, false))

        network.post("https://${getWenku8Node()}/modules/article/bookcase.php", sessionCookie, pairs)
            .awaitResult {
                return Result.success(null)
            }.onFailure {
                return Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }

    //获取书架
    override suspend fun getBookshelf(classId: Int): Result<Bookshelf> =
        getWebPage(webUrl("/modules/article/bookcase.php?classid=$classId")) { Wenku8Parser.getBookshelf(it.html) }

    override fun currentAccountId(): String? = username

    suspend fun getBookshelfFromUser(uid: String): Result<List<SimpleNovelCover>> =
        getWebPage(webUrl("/userpage.php?uid=$uid")) { Wenku8Parser.parseOtherBookshelfToList(it.html) }

    //获取评论
    suspend fun getComment(aid: String, index: Int): Result<CommentResponse> =
        getWebPage(webUrl("/modules/article/reviews.php?aid=$aid&page=$index")) { Wenku8Parser.getComment(it.html) }

    //获取回复
    suspend fun getReply(url: String, index: Int): Result<ReplyResponse> =
        getWebPage("$url&page=$index") { Wenku8Parser.getReply(it.html) }

    suspend fun getRecommend(): Result<List<HomeBlock>> =
        getWebPage(webUrl("/index.php")) { Wenku8Parser.getRecommend(it.html) }

    suspend fun novelVote(aid: String): Result<String> =
        getWebPage(webUrl("/modules/article/uservote.php?id=$aid")) { Wenku8Parser.novelVote(it.html) }

    //根据标题搜索小说
    suspend fun searchNovelByTitle(title: String, index: Int): Result<NovelCoverResponse> =
        searchNovels("articlename", title, index)

    //根据作者搜索小说
    suspend fun searchNovelByAuthor(author: String, index: Int): Result<NovelCoverResponse> =
        searchNovels("author", author, index)

    private suspend fun searchNovels(field: String, encodedKeyword: String, index: Int) =
        getWebPage(webUrl("/modules/article/search.php?searchtype=$field&searchkey=$encodedKeyword&page=$index")) { page ->
            if (Wenku8Parser.isInFiveSecond(page.html)) throw InFiveSecondException()
            val onlyResult = Wenku8Parser.isSearchResultOnlyOne(page.html, page.host)
            if (onlyResult != null) NovelCoverResponse(1, listOf(onlyResult)) else parseNovelList(page)
        }

    //获取用户信息
    suspend fun getUserInfo(): Result<UserInfo> =
        getWebPage(webUrl("/userdetail.php")) { Wenku8Parser.getUserInfo(it.html) }

    //获取已完结小说的列表
    suspend fun getCompletionNovel(index: Int): Result<NovelCoverResponse> =
        getNovelList("/modules/article/articlelist.php?fullflag=1&page=$index")

    suspend fun isOnline(): Result<Boolean> =
        getWebPage(webUrl("/index.php")) { page ->
            // Only a recognizable signed-in page confirms the stored session.
            check(Wenku8Parser.isIndexPage(page.html))
            true
        }.recoverCatching { error ->
            if (error is SourceException && error.kind == SourceErrorKind.LOGIN_REQUIRED) false
            else throw error
        }

    private suspend fun getNovelList(path: String): Result<NovelCoverResponse> =
        getWebPage(webUrl(path), ::parseNovelList)

    private fun parseNovelList(page: Wenku8WebPage) = NovelCoverResponse(
        Wenku8Parser.getMaxNum(page.html),
        Wenku8Parser.parseToList(page.html, page.host)
    )

    private fun webUrl(path: String): String = "https://${getWenku8Node()}$path"

    private suspend fun <T> getWebPage(url: String, parse: (Wenku8WebPage) -> T): Result<T> {
        return network.get(url, sessionCookie).awaitResult {}.mapCatching { response ->
            val page = Wenku8WebPage.read(response)
            try {
                parse(page)
            } catch (error: RuntimeException) {
                if (error is CancellationException) throw error
                throw SourceException(SourceErrorKind.PARSE_FAILED, null, cause = error)
            }
        }
    }

    //获取小说内容
    suspend fun getNovelContent(aid: String, cid: String): Result<ChapterContentResponse> {
        val aidNum = aid.toLongOrNull() ?: 0L
        val requestUrl = "https://${getWenku8Node()}/novel/${aidNum / 1000}/$aid/$cid.htm"
        val referer = "https://${getWenku8Node()}/modules/article/reader.php?aid=$aid"
        network.getReaderPage(requestUrl, referer)
            .awaitResult { body ->
                try {
                    if (body.code() != 200) {
                        body.errorBody()?.close()
                        return Result.failure(NetworkException(HttpCodeParser.parser(body.code())))
                    }

                    val html = String(body.body()!!.bytes(), Charset.forName("GBK"))
                    val content = Wenku8Parser.parseReaderPage(html)
                    if (content.trim().isEmpty()) return Result.failure(EmptyException())
                    val image = Wenku8Parser.getImagesFromReaderPage(html)
                    return Result.success(ChapterContentResponse(content, image))
                } catch (e: Exception) {
                    return Result.failure(NetworkException(ResourceUtil.getString(R.string.network_error_msg)))
                }
            }.onFailure {
                return if (it.stackTraceToString().contains("429")) Result.failure(NetworkException(ResourceUtil.getString(R.string.http_code_429)))
                else Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }

    //设置网页版wenku8节点
    fun setWenku8Node(node: String) {
        appConfig.node = node
        appConfig.hasChosenNodeHost = true
    }

    /** The preferred wenku8 web host. The other host is tried on failure. */
    fun getWenku8Node(): String = appConfig.node

    /** Apply the historical node migrations once. */
    fun migrateForcedNodeHost() {
        if (!appConfig.hasMigratedNodeHost) {
            val migrated = ReaderNodeHost.migrate(appConfig.node)
            if (migrated != appConfig.node) appConfig.node = migrated
            appConfig.hasMigratedNodeHost = true
        }
        if (!appConfig.hasMigratedFastNodeHost && !appConfig.hasChosenNodeHost) {
            appConfig.node = ReaderNodeHost.migrateDefault(appConfig.node)
        }
        appConfig.hasMigratedFastNodeHost = true
    }

    //在wenku8.com上签到
    suspend fun sign(): Result<Any?> {
        network.getFromAppWenku8Com("action=block&do=sign")
            .awaitResult {
                return when (it.trim()) {
                    "9" -> Result.failure(SignedInException())
                    else -> Result.success(null)
                }
            }.onFailure {
                return if (it.stackTraceToString().contains("429")) Result.failure(NetworkException(ResourceUtil.getString(R.string.http_code_429)))
                else Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }

    //在wenku8.com上登录
    suspend fun loginWenku8Com(): Result<Any?> {
        if (username == null || password == null) return Result.failure(TempSignInException())
        val un = username!!.urlEncode("utf-8")
        val pw = password!!.urlEncode("utf-8")
        network.getFromAppWenku8Com("action=login&username=$un&password=$pw")
            .awaitResult {
                return Result.success(null)
            }.onFailure {
                return if (it.stackTraceToString().contains("429")) Result.failure(NetworkException(ResourceUtil.getString(R.string.http_code_429)))
                else Result.failure(NetworkException(it.message))
            }
        throw RuntimeException()
    }
}
