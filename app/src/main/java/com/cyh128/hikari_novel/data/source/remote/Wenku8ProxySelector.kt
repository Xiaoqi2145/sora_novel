package com.cyh128.hikari_novel.data.source.remote

import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/** Installed only after the user opts in. Re-evaluate the host on every redirect. */
internal class Wenku8ProxySelector(
    private val system: ProxySelector
) : ProxySelector() {
    private fun direct(uri: URI): Boolean = uri.scheme == "https" &&
        (uri.port == -1 || uri.port == 443) && Wenku8Headers.isWebHost(uri.host.orEmpty())

    override fun select(uri: URI): List<Proxy> =
        if (direct(uri)) listOf(Proxy.NO_PROXY) else system.select(uri)

    override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) {
        if (!direct(uri)) system.connectFailed(uri, sa, ioe)
    }
}
