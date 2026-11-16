package com.cyh128.hikari_novel.data.source.remote

import okhttp3.ResponseBody
import rxhttp.wrapper.coroutines.CallAwait
import rxhttp.wrapper.entity.KeyValuePair
import rxhttp.wrapper.entity.OkResponse

/** Network boundary shared by site repositories and provider contract tests. */
interface SiteClient {
    suspend fun biliGet(url: String, referer: String): String
    suspend fun biliSearch(keyword: String): String
    suspend fun biliDownload(url: String): ByteArray
    suspend fun downloadBytes(url: String): ByteArray
    fun login(
        url: String,
        username: String,
        password: String,
        checkcode: String,
        usecookie: String
    ): CallAwait<OkResponse<ResponseBody?>>
    fun getFromAppWenku8Com(query: String): CallAwait<String>
    fun get(url: String, cookie: String): CallAwait<OkResponse<ResponseBody?>>
    fun getReaderPage(url: String, referer: String): CallAwait<OkResponse<ResponseBody?>>
    fun post(
        url: String,
        cookie: String,
        pairs: List<KeyValuePair>
    ): CallAwait<OkResponse<ResponseBody?>>
}
