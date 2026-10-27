package com.cyh128.hikari_novel.data.source.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Adds a compression fallback and a host fallback for wenku8 GETs.
 *
 * The browser negotiates Brotli/deflate, while a request forced to `identity`
 * downloads the same page several times slower at the edge. If the edge rejects
 * compression with 403, retry once with the documented fallback encoding.
 *
 * One host can also stall in TLS or wait indefinitely for headers while the
 * other answers in well under a second. A single short-deadline attempt on the
 * other host prevents that from becoming a 20-second page load.
 */
class Wenku8RetryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET" || !Wenku8Headers.isWebHost(request.url.host)) {
            return chain.proceed(request)
        }

        val response = try {
            chain.proceed(request)
        } catch (error: IOException) {
            if (request.url.host != Wenku8Headers.FALLBACK_HOST) throw error
            retryOtherHost(chain, request) ?: throw error
        }
        if (response.code != 403) return response

        if (!Wenku8Headers.usesFallbackEncoding(request.header("Accept-Encoding"))) {
            response.close()
            return chain.proceed(
                request.newBuilder()
                    .header("Accept-Encoding", Wenku8Headers.FALLBACK_ACCEPT_ENCODING)
                    .build()
            )
        }

        response.close()
        return retryOtherHost(chain, request) ?: error("HTTP 403")
    }

    private fun retryOtherHost(chain: Interceptor.Chain, request: okhttp3.Request): Response? {
        val otherHost = Wenku8Headers.otherWebHost(request.url.host) ?: return null
        val otherUrl = request.url.newBuilder().host(otherHost).build()
        return try {
            chain.withConnectTimeout(3, TimeUnit.SECONDS)
                .withReadTimeout(5, TimeUnit.SECONDS)
                .proceed(request.newBuilder().url(otherUrl).build())
        } catch (_: IOException) {
            null
        }
    }
}
