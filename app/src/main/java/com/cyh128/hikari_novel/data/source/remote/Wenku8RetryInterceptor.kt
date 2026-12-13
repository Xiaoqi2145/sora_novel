package com.cyh128.hikari_novel.data.source.remote

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.GzipSource
import okio.buffer
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Handles Wenku8 response encoding and bounded failover on transport errors. */
class Wenku8RetryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!Wenku8Headers.isWebHost(request.url.host)) return chain.proceed(request)

        val response = try {
            chain.proceed(request)
        } catch (error: IOException) {
            if (chain.call().isCanceled() || request.method != "GET" ||
                request.url.host != Wenku8Headers.FALLBACK_HOST
            ) throw error
            retryOtherHost(chain, request) ?: throw error
        }

        // An HTTP denial is a response, not a transport error. Preserve its
        // status instead of retrying it or passing its body to an HTML parser.
        if (!response.isSuccessful || response.isWenku8Challenge()) return response
        return decodeBody(response)
    }

    private fun decodeBody(response: Response): Response {
        val body = response.body ?: return response
        val encoding = response.header("Content-Encoding") ?: return response
        return when (encoding.lowercase()) {
            "identity" -> response
            // OkHttp decodes gzip only when it added Accept-Encoding itself.
            "gzip" -> response.newBuilder()
                .removeHeader("Content-Encoding")
                .removeHeader("Content-Length")
                .body(GzipSource(body.source()).buffer().asResponseBody(body.contentType()))
                .build()
            else -> {
                response.close()
                throw IOException("Unsupported Wenku8 content encoding: $encoding")
            }
        }
    }

    private fun retryOtherHost(chain: Interceptor.Chain, request: Request): Response? {
        val otherHost = Wenku8Headers.otherWebHost(request.url.host) ?: return null
        val otherUrl = request.url.newBuilder().host(otherHost).build()
        val otherRequest = request.newBuilder()
            .url(otherUrl)
            .header("Referer", Wenku8WebUrls.refererFor(otherHost))
            .build()
        return try {
            chain.withConnectTimeout(3, TimeUnit.SECONDS)
                .withReadTimeout(5, TimeUnit.SECONDS)
                .proceed(otherRequest)
        } catch (_: IOException) {
            null
        }
    }
}
