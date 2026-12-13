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
            Wenku8WebPage.read(result)
        }
        assertEquals(SourceErrorKind.LOGIN_REQUIRED, error.kind)
    }

    @Test
    fun aForbiddenLoginLandingPageKeepsTheDenialStatus() {
        val redirect = Response.Builder()
            .request(Request.Builder().url("https://www.wenku8.net/modules/article/search.php").build())
            .protocol(Protocol.HTTP_1_1)
            .code(302)
            .message("Found")
            .build()
        val result = response("http://www.wenku8.net/login.php?jumpurl=search.php", 403, prior = redirect)
        val error = assertThrows(HttpStatusException::class.java) {
            Wenku8WebPage.read(result)
        }.toSourceException()
        assertEquals(SourceErrorKind.ACCESS_DENIED, error.kind)
        assertEquals(403, error.httpStatus)
    }

    @Test
    fun verificationTakesPrecedenceOverStatusLoginAndBodyParsing() {
        for (code in listOf(200, 403, 503)) {
            val result = response("https://www.wenku8.net/login.php", code, challenge = true)
            val error = assertThrows(SourceException::class.java) { Wenku8WebPage.read(result) }
            assertEquals(SourceErrorKind.VERIFICATION_REQUIRED, error.kind)
            assertEquals(code, error.httpStatus)
        }
    }

    @Test
    fun loginSubmissionCanReadTheLoginResponseButNotAChallenge() {
        val url = "https://www.wenku8.cc/login.php"
        Wenku8WebPage.requireBody(response(url, 200), loginAttempt = true).use {
            assertEquals("<html></html>", it.string())
        }
        val error = assertThrows(SourceException::class.java) {
            Wenku8WebPage.requireBody(response(url, 403, challenge = true), loginAttempt = true)
        }
        assertEquals(SourceErrorKind.VERIFICATION_REQUIRED, error.kind)
    }

    @Test
    fun forbiddenAndRateLimitedResponsesRetainTheirStatus() {
        val url = "https://www.wenku8.net/modules/article/search.php"
        mapOf(403 to SourceErrorKind.ACCESS_DENIED, 429 to SourceErrorKind.RATE_LIMITED)
            .forEach { (status, kind) ->
                val error = assertThrows(HttpStatusException::class.java) {
                    Wenku8WebPage.read(response(url, status))
                }.toSourceException()
                assertEquals(status, error.httpStatus)
                assertEquals(kind, error.kind)
            }
    }

    @Test
    fun responseCharsetTakesPriorityAndMissingCharsetUsesGbk() {
        val url = "https://www.wenku8.cc/index.php"
        val html = "<html><meta charset=gbk>轻小说</html>"
        val utf8 = response(url, 200, html.toByteArray().toResponseBody("text/html; charset=UTF-8".toMediaType()))
        val gbkHtml = "<html>轻小说</html>"
        val legacy = response(url, 200, gbkHtml.toByteArray(gbk).toResponseBody("text/html".toMediaType()))
        assertEquals(html, Wenku8WebPage.read(utf8).html)
        assertEquals(Wenku8WebPage(gbkHtml, "www.wenku8.cc"), Wenku8WebPage.read(legacy))
    }

    @Test
    fun readsTheDocumentCharsetWhenTheHttpHeaderOmitsIt() {
        val html = """<meta http-equiv="Content-Type" content="text/html; charset=big5" />輕小說"""
        val body = html.toByteArray(Charset.forName("Big5")).toResponseBody("text/html".toMediaType())
        val page = Wenku8WebPage.read(response("https://www.wenku8.cc/index.php", 200, body))
        assertEquals(html, page.html)
    }

    private fun response(
        url: String,
        code: Int,
        body: ResponseBody = "<html></html>".toResponseBody(),
        prior: Response? = null,
        challenge: Boolean = false
    ): OkResponse<ResponseBody?> {
        val raw = Response.Builder()
            .request(Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test response")
            .priorResponse(prior)
            .apply { if (challenge) header("Cf-Mitigated", "challenge") }
            .build()
        return if (raw.isSuccessful) OkResponse.success(body, raw) else OkResponse.error(body, raw)
    }
}
