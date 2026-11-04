package com.cyh128.hikari_novel.ui.main.home.search

import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchField

data class SearchRequestContext(
    val source: NovelSource,
    val keyword: String,
    val field: SearchField,
    val generation: Long
)

/** Pure request guard for source/keyword switches and late responses. */
class SearchRequestState {
    private var generation = 0L
    private var current: SearchRequestContext? = null
    private var nextPage: Int? = 1

    fun begin(
        source: NovelSource,
        keyword: String,
        field: SearchField,
        reset: Boolean
    ): SearchRequestContext {
        if (reset || current?.source != source ||
            current?.keyword != keyword || current?.field != field
        ) {
            nextPage = 1
        }
        return SearchRequestContext(source, keyword, field, ++generation).also {
            current = it
        }
    }

    fun page(): Int? = nextPage

    fun isCurrent(request: SearchRequestContext): Boolean =
        current == request && generation == request.generation

    fun commitPage(request: SearchRequestContext, page: Int, next: Int?) {
        if (!isCurrent(request)) return
        nextPage = next
    }

    fun failPage(request: SearchRequestContext) {
        if (!isCurrent(request)) return
        // Leave nextPage at the attempted page so retry does not skip it.
    }

    fun haveMore(): Boolean = nextPage != null
}
