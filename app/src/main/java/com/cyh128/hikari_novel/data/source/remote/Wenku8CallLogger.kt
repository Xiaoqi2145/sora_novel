package com.cyh128.hikari_novel.data.source.remote

import android.util.Log
import okhttp3.Call
import okhttp3.EventListener
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Diagnostic-only listener for slow or failed calls.
 *
 * Repository errors hide the cause (timeout vs. reset vs. TLS), while a
 * successful request can still spend most of its time in DNS, connect, TLS or
 * the first byte. Slow calls are reported with those phases so latency can be
 * attributed without changing request behaviour.
 */
class Wenku8CallLogger : EventListener() {
    private val callTiming = ConcurrentHashMap<Call, CallTiming>()

    override fun callStart(call: Call) {
        callTiming[call] = CallTiming()
    }

    override fun dnsStart(call: Call, domainName: String) {
        Log.d(TAG, "dnsStart $domainName")
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<java.net.InetAddress>) {
        Log.d(
            TAG,
            "dnsEnd $domainName addresses=${inetAddressList.joinToString { it.hostAddress.orEmpty() }}"
        )
        callTiming[call]?.dnsDoneAt = elapsedNanos(call)
    }

    override fun connectStart(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy) {
        Log.d(TAG, "connectStart ${inetSocketAddress.address.hostAddress}:${inetSocketAddress.port}")
    }

    override fun secureConnectStart(call: Call) {
        Log.d(TAG, "tlsStart ${call.request().url}")
    }

    override fun responseHeadersStart(call: Call) {
        Log.d(TAG, "headersStart ${call.request().url}")
    }

    override fun connectEnd(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy, protocol: okhttp3.Protocol?) {
        callTiming[call]?.connectDoneAt = elapsedNanos(call)
    }

    override fun secureConnectEnd(call: Call, handshake: okhttp3.Handshake?) {
        callTiming[call]?.tlsDoneAt = elapsedNanos(call)
    }

    override fun responseHeadersEnd(call: Call, response: okhttp3.Response) {
        callTiming[call]?.headersAt = elapsedNanos(call)
        val url = response.request.url
        if (url.host == "www.bilinovel.net" && !response.isSuccessful) {
            val verification = response.header("cf-mitigated").equals("challenge", true)
            Log.w(TAG, "Bili HTTP ${response.code} ${url.encodedPath} verification=$verification " +
                "type=${response.header("Content-Type")} server=${response.header("Server")}")
        }
        val challenge = response.isWenku8Challenge()
        if (Wenku8Headers.isWebHost(url.host) && (!response.isSuccessful || challenge)) {
            Log.w(TAG, "HTTP ${response.code} ${url.host}${url.encodedPath} challenge=$challenge")
        }
    }

    override fun callEnd(call: Call) {
        val timing = callTiming.remove(call) ?: return
        val total = elapsedNanos(call, timing)
        if (total < SLOW_CALL_NANOS) return
        Log.w(
            TAG,
            "slow ${call.request().method} ${call.request().url} " +
                "dns=${format(timing.dnsDoneAt)} " +
                "connect=${format(timing.connectDoneAt)} " +
                "tls=${format(timing.tlsDoneAt)} " +
                "headers=${format(timing.headersAt)} total=${format(total)}"
        )
    }

    override fun callFailed(call: Call, ioe: IOException) {
        callTiming.remove(call)
        Log.w(
            "Wenku8Net",
            "callFailed ${call.request().url} ${ioe.javaClass.simpleName}: ${ioe.message}"
        )
    }

    private fun elapsedNanos(call: Call, timing: CallTiming? = callTiming[call]): Long =
        System.nanoTime() - (timing?.startedAt ?: System.nanoTime())

    private fun format(nanos: Long): String =
        if (nanos <= 0) "-" else "${nanos / 1_000_000}ms"

    private data class CallTiming(
        var startedAt: Long = System.nanoTime(),
        var dnsDoneAt: Long = 0,
        var connectDoneAt: Long = 0,
        var tlsDoneAt: Long = 0,
        var headersAt: Long = 0
    )

    private companion object {
        const val TAG = "Wenku8Net"
        const val SLOW_CALL_NANOS = 2_000_000_000L
    }
}
