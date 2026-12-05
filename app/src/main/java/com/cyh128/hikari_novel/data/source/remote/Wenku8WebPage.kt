package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.source.SourceErrorKind
import com.cyh128.hikari_novel.data.source.SourceException
import okhttp3.ResponseBody
import org.jsoup.HttpStatusException
import rxhttp.wrapper.entity.OkResponse
import java.nio.charset.Charset

internal data class Wenku8WebPage(val html: String, val host: String) {
    companion object {
        fun read(response: OkResponse<ResponseBody?>, fallbackCharset: Charset): Wenku8WebPage {
            val raw = response.raw()
            val url = raw.request.url
            val redirectedToLogin = raw.priorResponse?.let { prior ->
                prior.isRedirect && prior.request.url.host == url.host &&
                    prior.request.url.encodedPath != url.encodedPath
            } == true
            if (url.encodedPath == "/login.php" && Wenku8Headers.isWebHost(url.host) &&
                (response.isSuccessful || redirectedToLogin)
            ) {
                response.body()?.close()
                response.errorBody()?.close()
                throw SourceException(
                    SourceErrorKind.LOGIN_REQUIRED,
                    null,
                    httpStatus = response.code().takeUnless { response.isSuccessful }
                )
            }
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                throw HttpStatusException("HTTP ${response.code()}", response.code(), url.toString())
            }
            return response.body()?.use { body ->
                val charset = body.contentType()?.charset(fallbackCharset) ?: fallbackCharset
                Wenku8WebPage(String(body.bytes(), charset), url.host)
            } ?: throw SourceException(SourceErrorKind.PARSE_FAILED, null)
        }
    }
}
