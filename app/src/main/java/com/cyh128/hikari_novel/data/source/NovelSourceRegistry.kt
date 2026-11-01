package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.NovelSource
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NovelSourceRegistry @Inject constructor(
    providers: Set<@JvmSuppressWildcards NovelProvider>
) : NovelProviderRegistry {
    private val bySource = providers.associateBy(NovelProvider::source)

    init {
        require(bySource.size == providers.size) {
            "Only one NovelProvider may be registered per source"
        }
        require(NovelSource.entries.all(bySource::containsKey)) {
            "Missing NovelProvider for: ${NovelSource.entries.filterNot(bySource::containsKey)}"
        }
    }

    override fun get(source: NovelSource): NovelProvider =
        checkNotNull(bySource[source]) { "No NovelProvider registered for $source" }

    override fun all(): List<NovelProvider> = NovelSource.entries.map(::get)
}
