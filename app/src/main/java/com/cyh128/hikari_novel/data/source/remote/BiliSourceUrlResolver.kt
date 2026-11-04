package com.cyh128.hikari_novel.data.source.remote

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.source.SourceUrlResolver
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BiliSourceUrlResolver @Inject constructor() : SourceUrlResolver {
    override fun resolve(url: String): BookKey? =
        runCatching {
            if (!BiliNovelParser.supportsUrl(url)) return null
            BookKey(NovelSource.BILINOVEL, BiliNovelParser.novelId(url))
        }.getOrNull()
}
