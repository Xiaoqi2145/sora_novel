package com.cyh128.hikari_novel.data.model

data class NovelCover(
    val title: String,
    val img: String,
    val detailUrl: String,
    val aid: String,
    val source: NovelSource = NovelSource.WENKU8
)

data class SimpleNovelCover(
    val title: String,
    val aid: String
)

/**
 * A book source is part of a book's identity. Wenku8 ids are numeric and have
 * historically been used directly by the app, so [storageId] keeps them
 * unchanged and prefixes only the additional source.
 */
enum class NovelSource(val storagePrefix: String?) {
    WENKU8(null),
    BILINOVEL("bili:");

    fun storageId(remoteId: String): String =
        storagePrefix?.plus(remoteId) ?: remoteId

    companion object {
        fun fromStorageId(id: String): NovelSource =
            if (id.startsWith(BILINOVEL.storagePrefix!!)) BILINOVEL else WENKU8

        fun remoteId(storageId: String): String =
            fromStorageId(storageId).storagePrefix?.let(storageId::removePrefix)
                ?: storageId
    }
}
