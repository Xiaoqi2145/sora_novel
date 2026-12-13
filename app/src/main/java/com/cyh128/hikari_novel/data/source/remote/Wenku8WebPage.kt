package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import okhttp3.ResponseBody
import org.jsoup.HttpStatusException
import rxhttp.wrapper.entity.OkResponse
import java.nio.charset.Charset

internal data class Wenku8WebPage(val html: String, val host: String) {
    companion object {
        private val defaultCharset = Charset.forName("GBK")
        private val metaCharset = Regex("""<meta\b[^>]*?\bcharset\s*=\s*["']?([a-z0-9._-]+)""", RegexOption.IGNORE_CASE)

        // Check the final response, not the original URL: a node can redirect to another host.
        fun requireBody(response: OkResponse<ResponseBody?>, loginAttempt: Boolean = false): ResponseBody {
            val raw = response.raw()
            val url = raw.request.url
            if (raw.isWenku8Challenge()) {
                (response.errorBody() ?: response.body())?.close()
                throw SourceException(SourceErrorKind.VERIFICATION_REQUIRED, null, raw.code)
            }
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                throw HttpStatusException("HTTP ${response.code()}", response.code(), url.toString())
            }
            if (!loginAttempt && url.encodedPath == "/login.php" && Wenku8Headers.isWebHost(url.host)) {
                response.body()?.close()
                throw SourceException(SourceErrorKind.LOGIN_REQUIRED, null)
            }
            return response.body() ?: throw SourceException(SourceErrorKind.PARSE_FAILED, null)
        }

        fun read(response: OkResponse<ResponseBody?>): Wenku8WebPage {
            return requireBody(response).use { body ->
                Wenku8WebPage(decodeHtml(body), response.raw().request.url.host)
            }
        }

        fun decodeHtml(body: ResponseBody): String {
            val bytes = body.bytes()
            val charset = body.contentType()?.charset() ?: run {
                val prefix = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
                val declared = metaCharset.find(prefix)?.groupValues?.get(1)
                declared?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: defaultCharset
            }
            return String(bytes, charset)
        }
    }
}
