package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.source.local.mmkv.BiliSearchCookieStore
import kotlinx.coroutines.runBlocking
import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.toSourceException
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class BiliSearchFlowTest {
    private lateinit var server: TestHttpServer
    private val requests = mutableListOf<String>()
    private val postCount = AtomicInteger()

    @Before
    fun startServer() {
        requests.clear()
        postCount.set(0)
        server = TestHttpServer { request ->
            val query = request.query
            val cookie = request.headers["cookie"].orEmpty()
            synchronized(requests) {
                requests += "${request.method} $query cookie=$cookie"
            }
            when {
                query == "search_guard=css" -> TestHttpResponse(
                    200,
                    mapOf("Set-Cookie" to listOf("jieqiSearchCss=css; Path=/"))
                )
                query == "search_guard=js" -> TestHttpResponse(
                    200,
                    body = "document.cookie=\"jieqiSearchJs=js; path=/; secure\""
                )
                query.startsWith("search_guard=redeem") -> TestHttpResponse(
                    200,
                    mapOf("Set-Cookie" to listOf("jieqiSearchTicket=ticket; Path=/"))
                )
                request.method == "POST" -> {
                    if (postCount.incrementAndGet() == 1) {
                        TestHttpResponse(200)
                    } else if (!cookie.contains("jieqiSearchTicket=ticket")) {
                        TestHttpResponse(200)
                    } else {
                        TestHttpResponse(
                            302,
                            mapOf("Location" to listOf("/novel/2044.html"))
                        )
                    }
                }
                else -> TestHttpResponse(404)
            }
        }.also(TestHttpServer::start)
    }

    @After
    fun stopServer() {
        server.stop()
    }

    @Test
    fun searchKeepsRedeemedTicketForPostAndRetriesBlankResult() = runBlocking {
        val network = Network(InMemoryCookieStore()).apply {
            biliBaseUrl = server.baseUrl
            biliSearchTotalMillis = 5_000L
            biliCallLogging = false
        }

        val html = network.biliSearch("为美好世界")

        assertTrue(html.contains("为美好的世界献上祝福"))
        assertEquals(2, postCount.get())
        val post = synchronized(requests) { requests.filter { it.startsWith("POST") }.last() }
        assertTrue(post.contains("jieqiSearchTicket=ticket"))
        val guardOrder = synchronized(requests) {
            requests.map { it.substringBefore(" cookie=") }
                .filter { it.startsWith("GET search_guard=") }
        }
        assertTrue(guardOrder.size >= 3)
        assertTrue(guardOrder[0].contains("search_guard=css"))
        assertTrue(guardOrder[1].contains("search_guard=js"))
        assertTrue(guardOrder[2].contains("search_guard=redeem"))
        assertEquals(6, guardOrder.size)
    }

    @Test
    fun distinguishesVerificationFromOrdinaryDenialAndThrottling() = runBlocking {
        for ((response, kind) in listOf(
            TestHttpResponse(403, body = "<title>403 Forbidden</title>") to SourceErrorKind.ACCESS_DENIED,
            TestHttpResponse(200, body = "<title>人机验证</title>") to SourceErrorKind.VERIFICATION_REQUIRED,
            TestHttpResponse(403, mapOf("cf-mitigated" to listOf("challenge"))) to SourceErrorKind.VERIFICATION_REQUIRED,
            TestHttpResponse(429, mapOf("Retry-After" to listOf("6"))) to SourceErrorKind.RATE_LIMITED
        )) {
            server.stop()
            server = TestHttpServer { response }.also(TestHttpServer::start)
            val network = Network(InMemoryCookieStore()).apply {
                biliBaseUrl = server.baseUrl
                biliCallLogging = false
            }
            val error = runCatching { network.biliSearch("test") }.exceptionOrNull()!!.toSourceException()
            assertEquals(kind, error.kind)
            if (kind == SourceErrorKind.RATE_LIMITED) assertEquals(6000L, error.retryAfterMillis)
        }
    }

    @Test
    fun imageTransportIsScopedToBili() {
        val calls = Network(InMemoryCookieStore()).imageCalls(OkHttpClient())
        fun request(host: String) = calls.newCall(Request.Builder()
            .url("https://$host/files/article/image/42.jpg")
            .header("Cookie", "other=1").build()).request()
        assertEquals(BiliNovelParser.DOMAIN + "/", request("www.bilinovel.net").header("Referer"))
        assertEquals(null, request("www.bilinovel.net").header("Cookie"))
        assertEquals(null, request("www.bilinovel.net.example.org").header("Referer"))
        assertEquals(null, request("www.wenku8.net").header("Referer"))
    }

    @Test
    fun stalledSearchStopsWithinConfiguredBudget() = runBlocking {
        server.stop()
        server = TestHttpServer {
            try {
                Thread.sleep(2_000)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            TestHttpResponse(200)
        }.also(TestHttpServer::start)
        try {
            val network = Network(InMemoryCookieStore()).apply {
                biliBaseUrl = server.baseUrl
                biliSearchTotalMillis = 150L
                biliCallLogging = false
            }

            val startedAt = System.currentTimeMillis()
            try {
                network.biliSearch("slow")
                fail("Expected the search to time out")
            } catch (_: java.net.SocketTimeoutException) {
                // Expected: the outer deadline converts the stalled request into one failure.
            }
            val elapsed = System.currentTimeMillis() - startedAt
            assertTrue("search took ${elapsed}ms", elapsed < 1_500L)
        } finally {
            server.stop()
        }
    }

    private class TestHttpServer(
        private val handler: (TestHttpRequest) -> TestHttpResponse
    ) {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        @Volatile private var running = true

        val baseUrl: String get() = "http://127.0.0.1:${serverSocket.localPort}"

        fun start() {
            thread(isDaemon = true, name = "bili-search-test-server") {
                while (running) {
                    try {
                        val socket = serverSocket.accept()
                        executor.execute { serve(socket) }
                    } catch (_: Exception) {
                        if (running) continue
                    }
                }
            }
        }

        fun stop() {
            running = false
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }

        private fun serve(socket: Socket) {
            socket.use {
                val reader = BufferedReader(InputStreamReader(it.getInputStream()))
                val requestLine = reader.readLine().orEmpty().split(' ')
                if (requestLine.size < 2) return
                val headers = buildMap {
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            put(
                                line.substring(0, colon).trim().lowercase(),
                                line.substring(colon + 1).trim()
                            )
                        }
                    }
                }
                val request = TestHttpRequest(
                    method = requestLine[0],
                    path = requestLine[1].substringBefore('?'),
                    query = requestLine[1].substringAfter('?', ""),
                    headers = headers
                )
                val response = if (request.path == "/novel/2044.html") {
                    TestHttpResponse(
                        200,
                        body = "<div class=\"book-title\">为美好的世界献上祝福</div>"
                    )
                } else {
                    handler(request)
                }
                val body = response.body.toByteArray()
                val statusText = if (response.status == 302) "Found" else "OK"
                val headerLines = buildString {
                    append("HTTP/1.1 ${response.status} $statusText\r\n")
                    append("Content-Length: ${body.size}\r\n")
                    append("Content-Type: text/html; charset=utf-8\r\n")
                    append("Connection: close\r\n")
                    response.headers.forEach { (name, values) ->
                        values.forEach { append("$name: $it\r\n") }
                    }
                    append("\r\n")
                }
                it.getOutputStream().use { output ->
                    output.write(headerLines.toByteArray())
                    output.write(body)
                    output.flush()
                }
            }
        }
    }

    private data class TestHttpRequest(
        val method: String,
        val path: String,
        val query: String,
        val headers: Map<String, String>
    )

    private data class TestHttpResponse(
        val status: Int,
        val headers: Map<String, List<String>> = emptyMap(),
        val body: String = ""
    )

    private class InMemoryCookieStore : BiliSearchCookieStore {
        private var cookies: Map<String, String> = emptyMap()
        private var expiresAt: Long = 0L

        override fun load(now: Long): Map<String, String> =
            if (expiresAt > now) cookies else emptyMap()

        override fun save(cookies: Map<String, String>, now: Long) {
            this.cookies = cookies.toMap()
            expiresAt = now + 60_000L
        }
    }
}
