package com.cyh128.hikari_novel.data.source.remote

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream

class Wenku8WebInterceptorsTest {
    @Test
    fun homeAndSearchSendTheConfiguredEncodingOnTheirFirstRequest() {
        val requests = mutableListOf<Request>()
        val client = client { request ->
            requests += request
            response(request)
        }

        listOf("/index.php", "/modules/article/search.php?searchkey=86")
            .forEach { path ->
                client.execute("https://www.wenku8.net$path").close()
            }
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.header("Accept-Encoding") == "identity" })
        assertEquals(listOf(null, "searchkey=86"), requests.map { it.url.encodedQuery })
    }

    @Test
    fun unrelatedHostsKeepTheirEncodingNegotiation() {
        val client = client { request ->
            assertNull(request.header("Accept-Encoding"))
            response(request)
        }
        client.execute("https://example.test/cover.jpg").close()
    }

    @Test
    fun forbiddenResponseDoesNotTriggerAnotherRequest() {
        val requests = mutableListOf<Request>()
        val client = client { request ->
            requests += request
            response(request, code = 403).newBuilder()
                .header("Content-Encoding", "br")
                .build()
        }
        client.execute("https://www.wenku8.net/modules/article/search.php").use {
            assertEquals(403, it.code)
        }
        assertEquals(1, requests.size)
    }

    @Test
    fun successfulGzipResponseIsDecodedAndUnsupportedEncodingIsReported() {
        val bytes = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write("page".toByteArray()) }
        }.toByteArray()
        val gzip = client { request ->
            response(request).newBuilder()
                .header("Content-Encoding", "gzip")
                .body(bytes.toResponseBody())
                .build()
        }
        gzip.execute("https://www.wenku8.net/index.php").use {
            assertEquals("page", it.body?.string())
            assertNull(it.header("Content-Encoding"))
        }

        val unsupported = client { request ->
            response(request).newBuilder().header("Content-Encoding", "br").build()
        }
        val error = assertThrows(IOException::class.java) {
            unsupported.execute("https://www.wenku8.net/index.php").close()
        }
        assertEquals("Unsupported Wenku8 content encoding: br", error.message)
    }

    @Test
    fun transportFailureStillUsesTheExistingBackupHost() {
        val hosts = mutableListOf<String>()
        val client = client { request ->
            hosts += request.url.host
            if (hosts.size == 1) throw IOException("offline")
            response(request)
        }
        client.execute("https://www.wenku8.net/index.php").close()
        assertEquals(listOf("www.wenku8.net", "www.wenku8.cc"), hosts)
    }

    private fun client(respond: (Request) -> Response) = OkHttpClient.Builder()
        .addInterceptor(Wenku8WebHeadersInterceptor())
        .addInterceptor(Wenku8RetryInterceptor())
        .addInterceptor { respond(it.request()) }
        .build()

    private fun OkHttpClient.execute(url: String) = newCall(Request.Builder().url(url).build()).execute()

    private fun response(request: Request, code: Int = 200) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("test response")
        .body("".toResponseBody())
        .build()
}
