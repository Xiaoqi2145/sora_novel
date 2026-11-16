package com.cyh128.hikari_novel.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookDetailsTest {
    @Test
    fun missingSiteFieldsRemainUnknown() {
        val info = NovelInfo(
            details = BookDetails(
                title = "Book",
                author = "Author",
                summaryHtml = "summary",
                coverUrl = "https://example.test/cover.jpg",
                status = "连载",
                lastUpdated = "",
                tags = listOf("tag"),
                sourceUrl = ""
            ),
            source = NovelSource.BILINOVEL
        )

        assertEquals("summary", info.details.summaryHtml)
        assertNull(info.extras.normalizedHeat)
        assertNull(info.extras.normalizedTrending)
        assertNull(info.extras.isAnimated)
    }

    @Test
    fun blankSiteFieldsAreNotReportedAsFacts() {
        val info = NovelInfo(
            details = BookDetails(
                title = "Book",
                author = "Author",
                summaryHtml = "<p>detail</p>",
                coverUrl = "",
                status = "连载",
                lastUpdated = "",
                tags = emptyList(),
                sourceUrl = ""
            ),
            extras = BookExtraMetadata(
                heat = "",
                trending = "",
                isAnimated = false
            ),
            source = NovelSource.WENKU8
        )

        assertEquals("<p>detail</p>", info.details.summaryHtml)
        assertNull(info.extras.normalizedHeat)
        assertNull(info.extras.normalizedTrending)
        assertEquals(false, info.extras.isAnimated)
    }
}
