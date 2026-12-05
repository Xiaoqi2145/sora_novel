package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import com.cyh128.hikari_novel.data.source.toSourceException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.jsoup.HttpStatusException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import rxhttp.wrapper.entity.OkResponse
import java.nio.charset.Charset

class Wenku8WebPageTest {
    private val gbk = Charset.forName("GBK")

    @Test
    fun redirectedLoginPageIsNotTreatedAsDiscoveryContent() {
        val result = response("https://www.wenku8.cc/login.php?jumpurl=index.php", 200)
        val error = assertThrows(SourceException::class.java) {
            Wenku8WebPage.read(result, gbk)
        }
        assertEquals(SourceErrorKind.LOGIN_REQUIRED, error.kind)
    }

    @Test
    fun aBlockedLoginRedirectRetainsBothTheLoginRequirementAndTheDenial() {
        val redirect = Response.Builder()
            .request(Request.Builder().url("https://www.wenku8.net/modules/article/search.php").build())
            .protocol(Protocol.HTTP_1_1)
            .code(302)
            .message("Found")
            .build()
        val result = response("http://www.wenku8.net/login.php?jumpurl=search.php", 403, prior = redirect)
        val error = assertThrows(SourceException::class.java) {
            Wenku8WebPage.read(result, gbk)
        }
        assertEquals(SourceErrorKind.LOGIN_REQUIRED, error.kind)
        assertEquals(403, error.httpStatus)
    }

    @Test
    fun forbiddenAndRateLimitedResponsesRetainTheirStatus() {
        val url = "https://www.wenku8.net/modules/article/search.php"
        mapOf(403 to SourceErrorKind.ACCESS_DENIED, 429 to SourceErrorKind.RATE_LIMITED)
            .forEach { (status, kind) ->
                val error = assertThrows(HttpStatusException::class.java) {
                    Wenku8WebPage.read(response(url, status), gbk)
                }.toSourceException()
                assertEquals(status, error.httpStatus)
                assertEquals(kind, error.kind)
            }
    }

    @Test
    fun responseCharsetTakesPriorityAndMissingCharsetUsesRequestedDecoder() {
        val url = "https://www.wenku8.cc/index.php"
        val html = "<html>轻小说</html>"
        val utf8 = response(url, 200, html.toByteArray().toResponseBody("text/html; charset=UTF-8".toMediaType()))
        val legacy = response(url, 200, html.toByteArray(gbk).toResponseBody("text/html".toMediaType()))
        assertEquals(html, Wenku8WebPage.read(utf8, gbk).html)
        assertEquals(Wenku8WebPage(html, "www.wenku8.cc"), Wenku8WebPage.read(legacy, gbk))
    }

    private fun response(
        url: String,
        code: Int,
        body: ResponseBody = "<html></html>".toResponseBody(),
        prior: Response? = null
    ): OkResponse<ResponseBody?> {
        val raw = Response.Builder()
            .request(Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test response")
            .priorResponse(prior)
            .build()
        return if (raw.isSuccessful) OkResponse.success(body, raw) else OkResponse.error(body, raw)
    }
}
