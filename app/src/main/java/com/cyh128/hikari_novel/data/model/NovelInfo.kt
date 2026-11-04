package com.cyh128.hikari_novel.data.model

data class NovelInfo (
     var title: String,
     var author: String,
     var status: String,
     var finUpdate: String,
     var imgUrl: String,
     var introduce: String,
     var tag: List<String>,
     var heat: String? = null,
     var trending: String? = null,
     val isAnimated: Boolean? = null,
     val source: NovelSource,
     val sourceUrl: String = "",
     val descriptionHtml: String = ""
 ) {
    val details: BookDetails
        get() = BookDetails(
            title = title,
            author = author,
            summaryHtml = descriptionHtml.ifBlank { introduce },
            coverUrl = imgUrl,
            status = status,
            lastUpdated = finUpdate,
            tags = tag,
            sourceUrl = sourceUrl
        )

    val extras: BookExtraMetadata
        get() = BookExtraMetadata(
            heat = heat?.takeIf(String::isNotBlank),
            trending = trending?.takeIf(String::isNotBlank),
            isAnimated = isAnimated
        )
}
