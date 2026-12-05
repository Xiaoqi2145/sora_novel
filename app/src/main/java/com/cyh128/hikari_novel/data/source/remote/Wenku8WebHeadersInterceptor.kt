package com.cyh128.hikari_novel.data.source.remote

import okhttp3.Interceptor
import okhttp3.Response

internal class Wenku8WebHeadersInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
        if (request.header("User-Agent") == null) {
            builder.header("User-Agent", Wenku8Headers.USER_AGENT)
        }
        if (Wenku8Headers.isWebHost(request.url.host)) {
            builder.header("Accept-Encoding", Wenku8Headers.ACCEPT_ENCODING)
            if (request.header("Referer") == null) {
                builder.header("Referer", Wenku8WebUrls.refererFor(request.url.host))
            }
            request.url.encodedQuery?.let { query ->
                builder.url(request.url.newBuilder()
                    .encodedQuery(Wenku8WebUrls.hideCharsetParamName(query))
                    .build())
            }
        }
        return chain.proceed(builder.build())
    }
}
