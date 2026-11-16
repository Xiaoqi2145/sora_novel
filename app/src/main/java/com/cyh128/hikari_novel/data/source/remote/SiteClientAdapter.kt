package com.cyh128.hikari_novel.data.source.remote

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SiteClientAdapter @Inject constructor(
    private val network: Network
) : SiteClient {
    override suspend fun biliGet(url: String, referer: String): String =
        network.biliGet(url, referer)

    override suspend fun biliSearch(keyword: String): String =
        network.biliSearch(keyword)

    override suspend fun biliDownload(url: String): ByteArray =
        network.biliDownload(url)

    override suspend fun downloadBytes(url: String): ByteArray =
        network.downloadBytes(url)

    override fun login(
        url: String,
        username: String,
        password: String,
        checkcode: String,
        usecookie: String
    ) = network.login(url, username, password, checkcode, usecookie)

    override fun getFromAppWenku8Com(query: String) =
        network.getFromAppWenku8Com(query)

    override fun get(url: String, cookie: String) = network.get(url, cookie)

    override fun getReaderPage(url: String, referer: String) =
        network.getReaderPage(url, referer)

    override fun post(
        url: String,
        cookie: String,
        pairs: List<rxhttp.wrapper.entity.KeyValuePair>
    ) = network.post(url, cookie, pairs)
}
