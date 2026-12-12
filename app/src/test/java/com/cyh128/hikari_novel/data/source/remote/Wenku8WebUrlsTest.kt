package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class Wenku8WebUrlsTest {
    @Test
    fun refererUsesTheSelectedHostOverHttps() {
        assertEquals("https://www.wenku8.net/", Wenku8WebUrls.refererFor("www.wenku8.net"))
        assertEquals("https://www.wenku8.cc/", Wenku8WebUrls.refererFor("www.wenku8.cc"))
    }
}
