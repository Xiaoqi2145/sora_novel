package com.cyh128.hikari_novel.ui.main.home.search

import com.cyh128.hikari_novel.data.model.NovelSource
import com.cyh128.hikari_novel.data.model.SearchField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRequestStateTest {
    @Test
    fun failedPageIsRetriedWithoutSkipping() {
        val state = SearchRequestState()
        val request = state.begin(NovelSource.WENKU8, "book", SearchField.TITLE, true)

        state.failPage(request)

        assertEquals(1, state.page())
        assertTrue(state.haveMore())
    }

    @Test
    fun onlySuccessfulPageAdvancesTheCursor() {
        val state = SearchRequestState()
        val request = state.begin(NovelSource.WENKU8, "book", SearchField.TITLE, true)

        state.commitPage(request, 1, 2)

        assertEquals(2, state.page())
        state.commitPage(request, 2, null)
        assertFalse(state.haveMore())
    }

    @Test
    fun switchingSourceInvalidatesLateResult() {
        val state = SearchRequestState()
        val old = state.begin(NovelSource.WENKU8, "book", SearchField.TITLE, true)
        val newer = state.begin(NovelSource.BILINOVEL, "book", SearchField.TITLE, false)

        assertFalse(state.isCurrent(old))
        assertTrue(state.isCurrent(newer))
        state.commitPage(old, 1, 2)
        assertEquals(1, state.page())
    }
}
