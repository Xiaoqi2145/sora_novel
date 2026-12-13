package com.cyh128.hikari_novel.data.source.remote

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

class Wenku8ProxySelectorTest {
    private val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy.test", 8080))
    private val system = object : ProxySelector() {
        override fun select(uri: URI) = listOf(proxy)
        override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) = Unit
    }

    @Test
    fun directModeOnlyAppliesToTheTwoHttpsNodes() {
        val selector = Wenku8ProxySelector(system)
        listOf("https://www.wenku8.cc/", "https://www.wenku8.net:443/book/23.htm").forEach {
            assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI(it)))
        }
        listOf(
            "http://www.wenku8.net/login.php", "https://www.wenku8.cc:8443/",
            "https://www.wenku8.cc.other.test/", "https://img.wenku8.com/", "https://api.github.com/"
        ).forEach { assertEquals(listOf(proxy), selector.select(URI(it))) }
    }
}
