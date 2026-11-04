package com.cyh128.hikari_novel.data.model

data class SearchPage(
    val items: List<NovelCover>,
    val nextPage: Int?
)
