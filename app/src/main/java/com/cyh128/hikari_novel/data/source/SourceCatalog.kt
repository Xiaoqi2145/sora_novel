package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.BookKey
import com.cyh128.hikari_novel.data.model.NovelSource
import javax.inject.Inject
import javax.inject.Singleton

data class SourceDescription(
    val source: NovelSource,
    val displayName: String,
    val sortOrder: Int
)

fun interface SourceUrlResolver {
    fun resolve(url: String): BookKey?
}

@Singleton
class SourceCatalog @Inject constructor(
    private val registry: NovelProviderRegistry,
    private val urlResolvers: Set<@JvmSuppressWildcards SourceUrlResolver>
) {
    val sources: List<SourceDescription>
        get() = registry.all()
            .map { provider ->
                SourceDescription(
                    source = provider.source,
                    displayName = provider.source.displayName,
                    sortOrder = provider.source.sortOrder
                )
            }
            .sortedBy(SourceDescription::sortOrder)

    fun resolveUrl(url: String): BookKey? =
        urlResolvers.firstNotNullOfOrNull { it.resolve(url.trim()) }
}

val NovelSource.displayName: String
    get() = when (this) {
        NovelSource.WENKU8 -> "轻小说文库"
        NovelSource.BILINOVEL -> "哔哩轻小说"
    }

val NovelSource.sortOrder: Int
    get() = ordinal
