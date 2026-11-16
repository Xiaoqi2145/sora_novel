package com.cyh128.hikari_novel.data.model

/** Common detail fields shared by every provider. */
data class BookDetails(
    val title: String,
    val author: String,
    val summaryHtml: String,
    val coverUrl: String,
    val status: String,
    val lastUpdated: String,
    val tags: List<String>,
    val sourceUrl: String
)

/** Site-specific detail fields; null means unknown, not an explicit "no". */
data class BookExtraMetadata(
    val heat: String? = null,
    val trending: String? = null,
    val isAnimated: Boolean? = null
) {
    val normalizedHeat: String? get() = heat?.takeIf(String::isNotBlank)
    val normalizedTrending: String? get() = trending?.takeIf(String::isNotBlank)
}
