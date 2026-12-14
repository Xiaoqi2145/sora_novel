package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.SourceUrlResolver
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Wenku8SourceUrlResolver @Inject constructor() : SourceUrlResolver {
    private val detail = Regex("""/book/([0-9]+)\.htm""")

    override fun resolve(url: String): BookKey? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (!Wenku8Headers.isWebHost(parsed.host)) return null
        val id = detail.matchEntire(parsed.encodedPath)?.groupValues?.get(1) ?: return null
        return BookKey(NovelSource.WENKU8, id)
    }
}
