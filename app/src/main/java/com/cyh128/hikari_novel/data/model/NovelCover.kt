package com.cyh128.hikari_novel.data.model

data class NovelCover(
    val title: String,
    val img: String,
    val detailUrl: String,
    val book: BookKey
) {
    constructor(
        title: String,
        img: String,
        detailUrl: String,
        aid: String
    ) : this(title, img, detailUrl, BookKey.fromStorageId(aid))

    val aid: String get() = book.storageId
    val source: NovelSource get() = book.source
}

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

    fun storageId(remoteId: String): String {
        require(remoteId.isNotBlank()) { "Remote book id cannot be blank" }
        storagePrefix?.let { prefix ->
            require(!remoteId.startsWith(prefix)) {
                "Remote book id for $this must not include its storage prefix"
            }
        }
        require(remoteId.none(Char::isWhitespace)) {
            "Remote book id cannot contain whitespace"
        }
        if (this == WENKU8) {
            require(remoteId.all(Char::isDigit)) { "Wenku8 book id must be numeric" }
        } else {
            require(remoteId.toIntOrNull() != null) { "Bili novel id must be numeric" }
        }
        return storagePrefix?.plus(remoteId) ?: remoteId
    }

    companion object {
        fun fromStorageId(id: String): NovelSource {
            require(id.isNotBlank()) { "Book storage id cannot be blank" }
            return when {
                id.startsWith(BILINOVEL.storagePrefix!!) -> BILINOVEL
                id.contains(':') -> throw IllegalArgumentException(
                    "Unknown book source prefix in '$id'"
                )
                else -> WENKU8
            }
        }

        fun remoteId(storageId: String): String {
            val source = fromStorageId(storageId)
            return source.storagePrefix?.let { prefix ->
                storageId.removePrefix(prefix).also {
                    require(it.isNotBlank()) { "Book remote id cannot be blank" }
                    require(!it.contains(':')) { "Nested book source prefix in '$storageId'" }
                }
            } ?: storageId
        }
    }
}
