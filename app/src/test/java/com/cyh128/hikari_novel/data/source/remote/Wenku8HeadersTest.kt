package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun compressionFallbackIsExplicit() {
        assertFalse(Wenku8Headers.usesFallbackEncoding(null))
        assertFalse(Wenku8Headers.usesFallbackEncoding("br, gzip"))
        assertTrue(Wenku8Headers.usesFallbackEncoding(Wenku8Headers.FALLBACK_ACCEPT_ENCODING))
    }

    @Test
    fun webHostsCanFailOverToEachOther() {
        assertEquals("www.wenku8.cc", Wenku8Headers.otherWebHost("www.wenku8.net"))
        assertEquals("www.wenku8.net", Wenku8Headers.otherWebHost("www.wenku8.cc"))
        assertNull(Wenku8Headers.otherWebHost("img.wenku8.com"))
    }

    @Test
    fun onlyTheSlowEdgeHostIsRecognisedAsFallback() {
        assertTrue(Wenku8Headers.isWebHost(Wenku8Headers.FALLBACK_HOST))
        assertFalse(Wenku8Headers.isWebHost("img.wenku8.com"))
    }
}
