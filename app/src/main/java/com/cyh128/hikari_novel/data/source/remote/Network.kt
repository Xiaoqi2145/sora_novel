package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.util.Base64Helper
import com.cyh128.hikari_novel.data.source.local.mmkv.BiliSearchCookieStore
import okhttp3.ResponseBody
import rxhttp.toAwait
import rxhttp.wrapper.coroutines.CallAwait
import rxhttp.wrapper.entity.KeyValuePair
import rxhttp.wrapper.entity.OkResponse
import rxhttp.wrapper.param.RxHttp
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Call
import okhttp3.Callback
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class Network @Inject constructor(
    private val biliSearchConfig: BiliSearchCookieStore
) {
    internal var biliBaseUrl: String = BiliNovelParser.DOMAIN
    internal var biliSearchTotalMillis: Long = BILI_SEARCH_TOTAL_MS
    internal var biliCallLogging: Boolean = true

    private val biliCookies = BiliSearchSession().apply { put("night", "0") }
    private val biliSearchLock = Any()
    private val biliSearchSessionLock = Mutex()
    private val biliPageThrottleLock = Mutex()
    private var lastBiliPageStartAt = 0L

    /**
     * Shared client for image downloads.
     *
     * A dedicated client keeps download I/O off the RxHttp client's pool, but
     * it must be built once and reused so connections are pooled and idle
     * threads are reclaimed instead of leaking one client per download.
     */
    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(4, 30, java.util.concurrent.TimeUnit.SECONDS))
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(35, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    /**
     * Shared client for bilinovel pages and illustrations. It is separate from
     * the wenku8 client because the two sites need different headers and the
     * latter deliberately uses a Dalvik identity plus identity encoding.
     */
    private val biliClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(8, 30, java.util.concurrent.TimeUnit.SECONDS))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
            .eventListener(Wenku8CallLogger())
            .build()
    }

    // Reuse connections, but queued cover loads must not starve searches and chapters.
    private val biliImages by lazy {
        biliClient.newBuilder().dispatcher(okhttp3.Dispatcher()).build()
    }

    // Glide and the reader share the source transport, without Wenku8 cookies.
    internal fun imageCalls(default: Call.Factory) = Call.Factory { request ->
        val host = request.url.host
        if (request.url.isHttps && (host == "www.bilinovel.net" || host == "www.bilinovel.com" ||
                host == "www.linovelib.com" || host.matches(Regex("""img[0-9]+\.readpai\.com""")))) {
            biliImages.newCall(request.newBuilder()
                .header("User-Agent", BILI_USER_AGENT)
                .header("Referer", BiliNovelParser.DOMAIN + "/")
                .header("Accept", "image/*,*/*;q=0.8")
                .removeHeader("Cookie")
                .build())
        } else default.newCall(request)
    }

    suspend fun biliGet(url: String, referer: String = BiliNovelParser.DOMAIN): String =
        withContext(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + BILI_PAGE_TOTAL_MS
            var rateLimitRetries = 0
            while (true) {
                awaitBiliPageSlot(deadline)
                val result = executeBiliStringRequest(
                    biliPageRequest(url, referer),
                    deadline,
                    BILI_PAGE_CALL_MS,
                    followRedirects = true
                )
                if (result.code == 429 && rateLimitRetries < BILI_RATE_LIMIT_RETRIES) {
                    rateLimitRetries++
                    val fallback = BILI_RATE_LIMIT_BACKOFF_MS * rateLimitRetries
                    val waitMillis = (result.retryAfterMillis ?: fallback)
                        .coerceIn(BILI_RATE_LIMIT_MIN_WAIT_MS, BILI_RATE_LIMIT_MAX_WAIT_MS)
                    delay(minOf(waitMillis, remainingMillis(deadline, "哔哩轻小说请求")))
                    continue
                }
                if (result.code !in 200..299) {
                    throw BiliHttpException(result.code, result.retryAfterMillis)
                }
                return@withContext result.body
            }
            error("哔哩轻小说请求未返回")
        }

    suspend fun biliDownload(url: String, referer: String = BiliNovelParser.DOMAIN): ByteArray =
        withContext(Dispatchers.IO) {
            biliRequest(url, referer).use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body?.bytes() ?: error("Empty response body")
            }
        }

    /**
     * The search POST needs the one-time ticket obtained by the guard flow.
     * CSS and JS cookies can be reused, but the ticket is consumed by the POST.
     * A fresh redeem ticket is attempted first; stale local guard cookies get
     * one complete restart.
     *
     * The whole flow shares one deadline and every OkHttp call is cancellable.
     * This keeps a slow host from stretching the search into multiple
     * independent timeouts.
     */
    suspend fun biliSearch(keyword: String): String = withContext(Dispatchers.IO) {
        restoreBiliSession()
        val deadline = System.currentTimeMillis() + biliSearchTotalMillis
        val searchUrl = biliBaseUrl.trimEnd('/') + "/search.html"
        try {
            withTimeoutOrNull(biliSearchTotalMillis) {
                searchBiliOnDomain(searchUrl, keyword, deadline)
            } ?: throw SocketTimeoutException("哔哩轻小说搜索超时，请检查网络后重试")
        } catch (error: java.io.InterruptedIOException) {
            currentCoroutineContext().ensureActive()
            throw SocketTimeoutException("哔哩轻小说搜索超时，请检查网络后重试").apply { initCause(error) }
        }
    }

    private suspend fun searchBiliOnDomain(
        searchUrl: String,
        keyword: String,
        deadline: Long
    ): String = biliSearchSessionLock.withLock {
        val cookies = synchronized(biliSearchLock) {
            BiliSearchSession().apply { replaceWith(biliCookies.snapshot()) }
        }
        try {
            var result = submitGuardedSearch(searchUrl, keyword, cookies, deadline)
            if (result.isBlank() && BiliSearchRetryPolicy.shouldRestartSessionAfterBlankResult()) {
                cookies.remove("jieqiSearchCss")
                cookies.remove("jieqiSearchJs")
                result = submitGuardedSearch(searchUrl, keyword, cookies, deadline)
            }
            // A blank response cannot distinguish no matches from a failed request.
            // Never cache it as a successful search.
            result.ifBlank { error("哔哩轻小说未返回搜索内容，请重试或在浏览器中搜索") }
        } finally {
            cookies.remove("jieqiSearchTicket")
            synchronized(biliSearchLock) {
                biliCookies.replaceWith(cookies.snapshot())
            }
            persistBiliSession()
        }
    }

    private suspend fun submitGuardedSearch(
        searchUrl: String,
        keyword: String,
        cookies: BiliSearchSession,
        deadline: Long
    ): String {
        val searchStartedAt = System.currentTimeMillis()
        ensureGuardedSearchSession(searchUrl, cookies, deadline)
        val elapsed = System.currentTimeMillis() - searchStartedAt
        if (elapsed < BILI_SEARCH_RETRY_DELAY_MS) {
            delay(BILI_SEARCH_RETRY_DELAY_MS - elapsed)
        }
        val result = submitSearchWithCookies(searchUrl, keyword, cookies, deadline)
        cookies.remove("jieqiSearchTicket")
        return result
    }

    private suspend fun submitSearchWithCookies(
        searchUrl: String,
        keyword: String,
        cookies: BiliSearchSession,
        deadline: Long
    ): String {
        val form = FormBody.Builder().add("searchkey", keyword).build()
        val request = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", BILI_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Referer", searchUrl)
            .header("Cookie", cookies.header())
            .post(form)
            .build()
        val result = executeBiliStringRequest(request, deadline, BILI_SEARCH_CALL_MS)
        result.setCookies.forEach(cookies::capture)
        val location = result.location
        if (result.code in 300..399 && !location.isNullOrBlank()) {
            return fetchBiliSearchResult(
                BiliNovelParser.absoluteUrl(searchUrl, location),
                cookies,
                deadline
            )
        }
        if (result.code !in 200..299) throw BiliHttpException(result.code, result.retryAfterMillis)
        return result.body
    }

    private suspend fun fetchBiliSearchResult(
        url: String,
        cookies: BiliSearchSession,
        deadline: Long
    ): String {
        val request = Request.Builder()
            .url(url.toHttpUrlOrNull() ?: error("Invalid URL: $url"))
            .header("User-Agent", BILI_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Referer", BiliNovelParser.searchUrl())
            .header("Cookie", cookies.header())
            .get()
            .build()
        val result = executeBiliStringRequest(request, deadline, BILI_SEARCH_CALL_MS)
        result.setCookies.forEach(cookies::capture)
        if (result.code !in 200..299) throw BiliHttpException(result.code, result.retryAfterMillis)
        return result.body.ifBlank {
            error("哔哩轻小说搜索没有返回结果")
        }
    }

    /** Complete the guard steps after a blank POST. */
    private suspend fun ensureGuardedSearchSession(
        searchUrl: String,
        cookies: BiliSearchSession,
        deadline: Long
    ) {
        if (!cookies.has("jieqiSearchCss")) {
            guardRequest(
                "$searchUrl?search_guard=css",
                "text/css,*/*;q=0.1",
                cookies,
                deadline
            )
        }
        if (!cookies.has("jieqiSearchJs")) {
            guardRequest(
                "$searchUrl?search_guard=js",
                "application/javascript,*/*;q=0.1",
                cookies,
                deadline,
                captureScript = true
            )
        }
        if (!cookies.has("jieqiSearchTicket")) {
            guardRequest(
                "$searchUrl?search_guard=redeem&r=${System.currentTimeMillis()}",
                "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                cookies,
                deadline
            )
        }
    }

    private suspend fun guardRequest(
        url: String,
        accept: String,
        cookies: BiliSearchSession,
        deadline: Long,
        captureScript: Boolean = false
    ) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BILI_USER_AGENT)
            .header("Accept", accept)
            .header("Referer", BiliNovelParser.searchUrl())
            .header("Cookie", cookies.header())
            .build()
        val result = executeBiliStringRequest(request, deadline, BILI_SEARCH_CALL_MS)
        result.setCookies.forEach(cookies::capture)
        if (captureScript) cookies.captureScript(result.body)
        if (result.code !in 200..299) throw BiliHttpException(result.code, result.retryAfterMillis)
    }

    @Synchronized
    private fun restoreBiliSession() {
        if (biliCookies.has("jieqiSearchCss") && biliCookies.has("jieqiSearchJs")) return
        val restored = biliSearchConfig.load(System.currentTimeMillis())
        if (restored.isNotEmpty()) {
            synchronized(biliSearchLock) {
                biliCookies.replaceWith(restored)
            }
        }
    }

    @Synchronized
    private fun persistBiliSession() {
        val snapshot = synchronized(biliSearchLock) { biliCookies.snapshot() }
        biliSearchConfig.save(snapshot, System.currentTimeMillis())
    }

    private suspend fun executeBiliStringRequest(
        request: Request,
        deadline: Long,
        maxCallMillis: Long,
        followRedirects: Boolean = false
    ): BiliStringResponse {
        val remaining = remainingMillis(deadline, "哔哩轻小说请求")
        val client = biliClient.newBuilder()
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .callTimeout(minOf(remaining, maxCallMillis), TimeUnit.MILLISECONDS)
            .apply { if (!biliCallLogging) eventListener(okhttp3.EventListener.NONE) }
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }

                override fun onResponse(call: Call, response: okhttp3.Response) {
                    try {
                        response.use {
                            val result = BiliStringResponse(
                                code = it.code,
                                location = it.header("Location"),
                                setCookies = it.headers("Set-Cookie"),
                                retryAfterMillis = parseRetryAfter(it.header("Retry-After")),
                                body = it.body?.string().orEmpty()
                            )
                            if (isBiliVerification(it.header("cf-mitigated"), result.body)) {
                                throw BiliHttpException(it.code, result.retryAfterMillis, verificationRequired = true)
                            }
                            if (continuation.isActive) continuation.resume(result)
                        }
                    } catch (error: Throwable) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }
            })
        }
    }

    private suspend fun awaitBiliPageSlot(deadline: Long) {
        biliPageThrottleLock.withLock {
            val elapsed = System.currentTimeMillis() - lastBiliPageStartAt
            val waitMillis = BILI_PAGE_MIN_INTERVAL_MS - elapsed
            if (waitMillis > 0) {
                delay(minOf(waitMillis, remainingMillis(deadline, "哔哩轻小说请求")))
            }
            lastBiliPageStartAt = System.currentTimeMillis()
        }
    }

    private fun parseRetryAfter(value: String?): Long? =
        value?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.times(1000L)

    private fun biliPageRequest(url: String, referer: String): Request {
        val parsed = url.toHttpUrlOrNull() ?: error("Invalid URL: $url")
        return Request.Builder()
            .url(parsed)
            .header("User-Agent", BILI_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/*,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Cookie", "night=0")
            .header("Referer", referer)
            .get()
            .build()
    }

    private fun remainingMillis(deadline: Long, label: String): Long {
        val remaining = deadline - System.currentTimeMillis()
        if (remaining <= 0) throw SocketTimeoutException("$label 超时")
        return remaining
    }

    private fun biliRequest(url: String, referer: String): okhttp3.Response {
        val parsed = url.toHttpUrlOrNull() ?: error("Invalid URL: $url")
        val request = Request.Builder()
            .url(parsed)
            .header("User-Agent", BILI_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/*,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Cookie", "night=0")
            .header("Referer", referer)
            .get()
            .build()
        return biliClient.newCall(request).execute()
    }

    suspend fun downloadBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        // Illustration URLs live on the image CDN, which does not gate on UA, but
        // sending the app's own identity keeps every outbound request consistent
        // and avoids standing out from the rest of the client.
        val request = Request.Builder().url(url)
            .header("User-Agent", Wenku8Headers.USER_AGENT)
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.bytes() ?: error("Empty response body")
        }
    }

    /** Fetches an image with a source-specific Referer, for export resources. */
    suspend fun downloadBytes(url: String, referer: String): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("User-Agent", Wenku8Headers.USER_AGENT)
            .header("Referer", referer)
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.bytes() ?: error("Empty response body")
        }
    }
    fun login(
        url: String,
        username: String,
        password: String,
        checkcode: String,
        usecookie: String
    ): CallAwait<OkResponse<ResponseBody?>> =
        RxHttp.postForm(url)
            .add("username", username)
            .add("password", password)
            .add("checkcode", checkcode)
            .add("usecookie", usecookie)
            .add("action", "login")
            .addHeader("User-Agent", Wenku8Headers.USER_AGENT)
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .addHeader("Referer", url)
            .toAwait<ResponseBody>()
            .toAwaitOkResponse()

    fun post(url: String, cookie: String, pairs: List<KeyValuePair>): CallAwait<OkResponse<ResponseBody?>> {
        val rxHttpFormParam = RxHttp.postForm(url)
            .addHeader("User-Agent", Wenku8Headers.USER_AGENT)
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .addHeader("Accept-Language", "zh-CN,zh;q=0.9")
        if (cookie.isNotBlank()) rxHttpFormParam.addHeader("Cookie", cookie)
        pairs.forEach { rxHttpFormParam.add(it.key, it.value) }
        return rxHttpFormParam.toAwait<ResponseBody>().toAwaitOkResponse()
    }

    fun get(url: String, cookie: String): CallAwait<OkResponse<ResponseBody?>> {
        val rxHttp = RxHttp.get(url)
            .addHeader("User-Agent", Wenku8Headers.USER_AGENT)
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .addHeader("Accept-Language", "zh-CN,zh;q=0.9")
        if (cookie.isNotBlank()) rxHttp.addHeader("Cookie", cookie)
        return rxHttp.toAwait<ResponseBody>().toAwaitOkResponse()
    }

    fun getWithoutCookie(url: String): CallAwait<OkResponse<ResponseBody?>> =
        RxHttp.get(url)
            .addHeader("User-Agent", Wenku8Headers.USER_AGENT)
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .addHeader("Accept-Language", "zh-CN,zh;q=0.9")
            .toAwait<ResponseBody>()
            .toAwaitOkResponse()

    fun getReaderPage(url: String, referer: String): CallAwait<OkResponse<ResponseBody?>> =
        RxHttp.get(url)
            .addHeader("User-Agent", Wenku8Headers.USER_AGENT)
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .addHeader("Accept-Language", "zh-CN,zh;q=0.9")
            .addHeader("Referer", referer)
            .toAwait<ResponseBody>()
            .toAwaitOkResponse()

    fun getFromAppWenku8Com(request: String): CallAwait<String> {
        //val request = "action=book&do=text&aid=2906&cid=117212&t=0"
        return RxHttp
            .postForm("http://app.wenku8.com/api.php")
            .addHeader("User-Agent", Wenku8Headers.USER_AGENT)
            .add("appver", "1.21")
            .add("request", Base64Helper.encodeBase64(request))
            .add("timestamp", "${System.currentTimeMillis() / 1000}")
            .toAwait<String>()
    }

    private companion object {
        const val BILI_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        const val BILI_SEARCH_TOTAL_MS = 25_000L
        const val BILI_SEARCH_CALL_MS = 15_000L
        const val BILI_PAGE_TOTAL_MS = 18_000L
        const val BILI_PAGE_CALL_MS = 12_000L
        const val BILI_SEARCH_RETRY_DELAY_MS = 250L
        const val BILI_PAGE_MIN_INTERVAL_MS = 500L
        const val BILI_RATE_LIMIT_RETRIES = 2
        const val BILI_RATE_LIMIT_BACKOFF_MS = 750L
        const val BILI_RATE_LIMIT_MIN_WAIT_MS = 500L
        const val BILI_RATE_LIMIT_MAX_WAIT_MS = 4_000L
    }

    private data class BiliStringResponse(
        val code: Int,
        val location: String?,
        val setCookies: List<String>,
        val retryAfterMillis: Long?,
        val body: String
    )
}

internal fun isBiliVerification(mitigation: String?, body: String): Boolean {
    if (mitigation.equals("challenge", ignoreCase = true)) return true
    val head = body.take(8192)
    return head.contains("window._cf_chl_opt") ||
        head.contains("/cdn-cgi/challenge-platform/") && head.contains("challenge-form") ||
        head.contains("<title>人机验证") || head.contains("<title>安全验证")
}
