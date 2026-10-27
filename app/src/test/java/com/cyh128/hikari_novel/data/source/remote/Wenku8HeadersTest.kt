package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wenku8HeadersTest {
    @Test
    fun cleartextRedirectIsLimitedToWebHosts() {
        assertTrue(Wenku8Headers.allowsCleartextRedirect("www.wenku8.net"))
        assertTrue(Wenku8Headers.allowsCleartextRedirect("www.wenku8.cc"))
        assertFalse(Wenku8Headers.allowsCleartextRedirect("img.wenku8.com"))
        assertFalse(Wenku8Headers.allowsCleartextRedirect("www.bilinovel.net"))
    }
}
