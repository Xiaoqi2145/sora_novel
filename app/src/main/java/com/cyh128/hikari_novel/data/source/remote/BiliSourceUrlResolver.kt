package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.SourceUrlResolver
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BiliSourceUrlResolver @Inject constructor() : SourceUrlResolver {
    private val domains = setOf("bilinovel.net", "bilinovel.com", "linovelib.com", "linovelib.net")
    private val detail = Regex("""/(?:novel|download)/([0-9]+)(?:\.html|/.*)?""")

    override fun resolve(url: String): BookKey? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (domains.none { parsed.host == it || parsed.host.endsWith(".$it") }) return null
        val id = detail.matchEntire(parsed.encodedPath)?.groupValues?.get(1) ?: return null
        if (id.toIntOrNull() == null) return null
        return BookKey(NovelSource.BILINOVEL, id)
    }
}
