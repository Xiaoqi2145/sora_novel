package com.cyh128.hikari_novel.data.source.remote

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import okio.GzipSource
import okio.buffer
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Adds a compression fallback and a host fallback for wenku8 GETs.
 *
 * A lone `gzip` is challenged by the edge, so the header interceptor asks for
 * `identity`. No Brotli decoder is available, so any `br` response is rejected
 * and retried. A Cloudflare challenge is retried once on the alternate web
 * host with a same-host Referer.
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

        var current = request
        val response = try {
            decodeExplicitGzip(chain.proceed(current))
        } catch (error: IOException) {
            if (current.url.host != Wenku8Headers.FALLBACK_HOST) throw error
            decodeExplicitGzip(retryOtherHost(chain, current) ?: throw error)
        }
        // OkHttp only transparently decodes gzip when it generated the header.
        // With the explicit negotiation above, a Brotli response arrives as
        // compressed bytes. Neither a challenge nor an undecodable body may
        // reach the repository as a successful response.
        val needsFallback =
            isChallenge(response) ||
                response.header("Content-Encoding")?.equals("br", ignoreCase = true) == true
        if (!needsFallback) return response

        response.close()
        if (!Wenku8Headers.usesFallbackEncoding(current.header("Accept-Encoding"))) {
            current = current.newBuilder()
                .header("Accept-Encoding", Wenku8Headers.FALLBACK_ACCEPT_ENCODING)
                .build()
            return decodeExplicitGzip(chain.proceed(current))
        }

        // identity is the last encoding. Only a challenge is worth a host
        // fallback; an `identity` response that says it is Brotli is broken.
        val recovered = if (isChallenge(response)) retryOtherHost(chain, current) else null
        if (recovered != null && !isChallenge(recovered) &&
            recovered.header("Content-Encoding")?.equals("br", ignoreCase = true) != true
        ) return decodeExplicitGzip(recovered)
        recovered?.close()
        throw java.io.IOException("HTTP 403: Cloudflare challenge")
    }

    /**
     * Decodes gzip when the app declared `Accept-Encoding` itself.
     *
     * OkHttp only decompresses gzip it added transparently. The header here is
     * explicit to avoid the edge's lone-`gzip` rule, so a `Content-Encoding:
     * gzip` response would otherwise reach the parser as compressed bytes.
     */
    internal fun decodeExplicitGzip(response: Response): Response {
        val body = response.body ?: return response
        if (response.header("Content-Encoding")?.equals("gzip", ignoreCase = true) != true) {
            return response
        }
        @Suppress("DEPRECATION")
        val decoded = ResponseBody.create(
            body.contentType(),
            -1L,
            GzipSource(body.source()).buffer()
        )
        return response.newBuilder()
            .removeHeader("Content-Encoding")
            .removeHeader("Content-Length")
            .body(decoded)
            .build()
    }

    private fun isChallenge(response: Response): Boolean =
        Wenku8Headers.isChallenge(
            response.code,
            response.header("Cf-Mitigated"),
            response.header("Content-Type")
        )

    private fun retryOtherHost(chain: Interceptor.Chain, request: okhttp3.Request): Response? {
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
