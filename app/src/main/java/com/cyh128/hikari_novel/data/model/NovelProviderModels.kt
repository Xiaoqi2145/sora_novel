package com.cyh128.hikari_novel.data.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** A book id scoped by the provider that owns it. */
@Parcelize
data class BookKey(
    val source: NovelSource,
    val remoteId: String
) : Parcelable {
    init {
        source.storageId(remoteId)
    }

    val storageId: String get() = source.storagePrefix?.plus(remoteId) ?: remoteId

    companion object {
        fun fromStorageId(id: String): BookKey =
            BookKey(NovelSource.fromStorageId(id), NovelSource.remoteId(id))
    }
}

enum class SearchField { TITLE, AUTHOR }

data class NovelSearchQuery(
    val keyword: String,
    val field: SearchField = SearchField.TITLE,
    val page: Int = 1
)

/**
 * Capabilities are explicit because every provider is not expected to support
 * the same account or download functions.
 */
data class SourceCapabilities(
    val searchTitle: Boolean = true,
    val searchAuthor: Boolean = false,
    val paginatedSearch: Boolean = false,
    val remoteBookshelf: Boolean = false,
    val vote: Boolean = false,
    val comments: Boolean = false,
    val chapterDownload: Boolean = false
)
