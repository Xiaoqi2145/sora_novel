package com.cyh128.hikari_novel.data.model

data class NovelInfo(
    val details: BookDetails,
    val extras: BookExtraMetadata = BookExtraMetadata(),
    val source: NovelSource
)
