package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.source.local.mmkv.BiliSearchCookieStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class BiliPageAccessTest {
    @Test
    fun retriesRateLimitAndKeepsReferer() = runBlocking {
        val requests = mutableListOf<String>()
        val server = ProbeServer { requestNumber, request ->
            synchronized(requests) { requests += request }
            if (requestNumber == 1) {
                Response(429, mapOf("Retry-After" to "0"))
            } else {
                Response(200, body = "<div id=\"acontent\">正文</div>")
            }
        }
        server.start()
        try {
            val network = Network(InMemoryCookieStore()).apply {
                biliCallLogging = false
            }
            val referer = "${server.baseUrl}/novel/2207/catalog"
            val body = network.biliGet(
                "${server.baseUrl}/novel/2207/78533.html",
                referer
            )

            assertTrue(body.contains("正文"))
            assertEquals(2, requests.size)
            assertTrue(requests.all { it.contains("Referer: $referer") })
        } finally {
            server.stop()
        }
    }

    private class ProbeServer(
        private val handler: (Int, String) -> Response
    ) {
        private val socket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        private var count = 0
        @Volatile private var running = true

        val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

        fun start() {
            thread(isDaemon = true) {
                while (running) {
                    try {
                        val client = socket.accept()
                        executor.execute { serve(client) }
                    } catch (_: Exception) {
                        if (running) continue
                    }
                }
            }
        }

        fun stop() {
            running = false
            runCatching { socket.close() }
            executor.shutdownNow()
        }

        private fun serve(client: Socket) {
            client.use {
                val reader = BufferedReader(InputStreamReader(it.getInputStream()))
                val lines = buildList {
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) break
                        add(line)
                    }
                }
                val request = lines.joinToString("\n")
                val response = synchronized(this) {
                    count++
                    handler(count, request)
                }
                val body = response.body.toByteArray()
                val statusText = if (response.status == 200) "OK" else "Too Many Requests"
                val headers = buildString {
                    append("HTTP/1.1 ${response.status} $statusText\r\n")
                    append("Content-Length: ${body.size}\r\n")
                    append("Content-Type: text/html; charset=utf-8\r\n")
                    response.headers.forEach { (name, value) ->
                        append("$name: $value\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                it.getOutputStream().use { output ->
                    output.write(headers.toByteArray())
                    output.write(body)
                    output.flush()
                }
            }
        }
    }

    private data class Response(
        val status: Int,
        val headers: Map<String, String> = emptyMap(),
        val body: String = ""
    )

    private class InMemoryCookieStore : BiliSearchCookieStore {
        override fun load(now: Long): Map<String, String> = emptyMap()

        override fun save(cookies: Map<String, String>, now: Long) = Unit
    }
}
