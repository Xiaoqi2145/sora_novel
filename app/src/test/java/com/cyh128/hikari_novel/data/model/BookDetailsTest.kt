package com.cyh128.hikari_novel.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookDetailsTest {
    @Test
    fun missingSiteFieldsRemainUnknown() {
        val info = NovelInfo(
            title = "Book",
            author = "Author",
            status = "连载",
            finUpdate = "",
            imgUrl = "https://example.test/cover.jpg",
            introduce = "summary",
            tag = listOf("tag"),
            source = NovelSource.BILINOVEL
        )

        assertEquals("summary", info.details.summaryHtml)
        assertNull(info.extras.heat)
        assertNull(info.extras.trending)
        assertNull(info.extras.isAnimated)
    }

    @Test
    fun blankSiteFieldsAreNotReportedAsFacts() {
        val info = NovelInfo(
            title = "Book",
            author = "Author",
            status = "连载",
            finUpdate = "",
            imgUrl = "",
            introduce = "",
            tag = emptyList(),
            heat = "",
            trending = "",
            isAnimated = false,
            source = NovelSource.WENKU8,
            descriptionHtml = "<p>detail</p>"
        )

        assertEquals("<p>detail</p>", info.details.summaryHtml)
        assertNull(info.extras.heat)
        assertNull(info.extras.trending)
        assertEquals(false, info.extras.isAnimated)
    }
}
