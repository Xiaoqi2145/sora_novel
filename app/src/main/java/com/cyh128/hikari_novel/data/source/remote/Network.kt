package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.util.Base64Helper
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
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Singleton
class Network @Inject constructor() {
    private val biliCookies = BiliSearchSession().apply { put("night", "0") }
    private val biliSearchLock = Any()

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
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun biliGet(url: String, referer: String = BiliNovelParser.DOMAIN): String =
        withContext(Dispatchers.IO) {
            biliRequest(url, referer).use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body?.string() ?: error("Empty response body")
            }
        }

    suspend fun biliDownload(url: String, referer: String = BiliNovelParser.DOMAIN): ByteArray =
        withContext(Dispatchers.IO) {
            biliRequest(url, referer).use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body?.bytes() ?: error("Empty response body")
            }
        }

    /**
     * Bilinovel gates POST search behind two cookie checks and a one-time
     * redeem ticket. Reusing one cookie session is required; otherwise the
     * search endpoint answers 200 with an empty body.
     */
    suspend fun biliSearch(keyword: String): String = withContext(Dispatchers.IO) {
        var last: Throwable? = null
        for (searchUrl in BiliNovelParser.searchUrls()) {
            try {
                return@withContext withTimeout(BILI_SEARCH_TOTAL_SECONDS * 1000) {
                    searchBiliOnDomain(searchUrl, keyword)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: IllegalStateException("哔哩轻小说搜索请求失败")
    }

    private suspend fun searchBiliOnDomain(searchUrl: String, keyword: String): String {
        val cookies = synchronized(biliSearchLock) {
            BiliSearchSession().apply { replaceWith(biliCookies.snapshot()) }
        }

        fun request(
            url: String,
            accept: String,
            form: FormBody? = null,
            referer: String = searchUrl
        ): okhttp3.Response {
            val callClient = biliClient.newBuilder()
                .connectTimeout(BILI_SEARCH_CONNECT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(BILI_SEARCH_READ_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(BILI_SEARCH_WRITE_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(BILI_SEARCH_CALL_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val builder = Request.Builder()
                .url(url.toHttpUrlOrNull() ?: error("Invalid URL: $url"))
                .header("User-Agent", BILI_USER_AGENT)
                .header("Accept", accept)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Referer", referer)
                .header("Cookie", cookies.header())
            if (form == null) builder.get() else builder.post(form)
            val response = callClient.newCall(builder.build()).execute()
            response.headers("Set-Cookie").forEach { header ->
                cookies.capture(header)
            }
            synchronized(biliSearchLock) {
                biliCookies.replaceWith(cookies.snapshot())
            }
            return response
        }

        if (!cookies.has("jieqiSearchCss")) {
            retryBiliSearch {
                request("$searchUrl?search_guard=css", "text/css,*/*;q=0.1")
                    .use { response ->
                        if (!response.isSuccessful) error("HTTP ${response.code}")
                        response.body?.string()
                    }
            }
        }

        if (!cookies.has("jieqiSearchJs")) {
            retryBiliSearch {
                request(
                    "$searchUrl?search_guard=js",
                    "application/javascript,*/*;q=0.1"
                ).use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    val script = response.body?.string().orEmpty()
                    cookies.captureScript(script)
                }
            }
        }

        if (!cookies.has("jieqiSearchTicket")) {
            retryBiliSearch {
                request(
                    "$searchUrl?search_guard=redeem&r=${System.currentTimeMillis()}",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                ).use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    response.body?.string()
                }
            }
        }

        suspend fun submitSearch(includeTicket: Boolean): String {
            val form = FormBody.Builder().add("searchkey", keyword).build()
            val requestCookies = if (includeTicket) cookies else {
                BiliSearchSession().apply {
                    cookies.snapshot().filterKeys { it != "jieqiSearchTicket" }
                        .forEach { (name, value) -> put(name, value) }
                }
            }
            val callClient = biliClient.newBuilder()
                .connectTimeout(BILI_SEARCH_CONNECT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(BILI_SEARCH_READ_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(BILI_SEARCH_WRITE_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(BILI_SEARCH_CALL_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                .followRedirects(false)
                .build()
            val request = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", BILI_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Referer", searchUrl)
                .header("Cookie", requestCookies.header())
                .post(form)
                .build()
            return callClient.newCall(request).execute().use { response ->
                response.headers("Set-Cookie").forEach { cookies.capture(it) }
                val location = response.header("Location")
                val body = response.body?.string().orEmpty()
                if (response.code in 300..399 && !location.isNullOrBlank()) {
                    return BiliNovelParser.absoluteUrl(searchUrl, location).let { target ->
                        biliGet(target, searchUrl)
                    }
                }
                if (!response.isSuccessful) error("HTTP ${response.code}")
                if (body.isBlank() && includeTicket) {
                    return submitSearch(includeTicket = false)
                }
                body.ifBlank { error("哔哩轻小说搜索校验失败，请稍后重试") }
            }
        }

        return retryBiliSearch { submitSearch(includeTicket = true) }
    }

    private suspend fun <T> retryBiliSearch(block: suspend () -> T): T {
        var last: Throwable? = null
        repeat(BILI_SEARCH_ATTEMPTS) { attempt ->
            try {
                return block()
            } catch (error: Throwable) {
                last = error
                if (attempt + 1 < BILI_SEARCH_ATTEMPTS) {
                    kotlinx.coroutines.delay(BILI_SEARCH_RETRY_DELAY_MS * (attempt + 1))
                }
            }
        }
        throw last ?: IllegalStateException("哔哩轻小说搜索请求失败")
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
        const val BILI_SEARCH_CONNECT_SECONDS = 8L
        const val BILI_SEARCH_READ_SECONDS = 12L
        const val BILI_SEARCH_WRITE_SECONDS = 12L
        const val BILI_SEARCH_CALL_SECONDS = 20L
        const val BILI_SEARCH_TOTAL_SECONDS = 55L
        const val BILI_SEARCH_ATTEMPTS = 2
        const val BILI_SEARCH_RETRY_DELAY_MS = 250L
    }
}
