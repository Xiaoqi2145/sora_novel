package com.cyh128.hikari_novel.data.repository

/** Which wenku8 web host to try first, and which host follows on failure. */
object ReaderNodeHost {

    /** The current default host, measured faster from the app network. */
    const val WORKING = "www.wenku8.cc"

    /** The Cloudflare edge host, kept as a fallback. */
    const val FALLBACK = "www.wenku8.net"

    /** Kept for the settings migration in older installs. */
    const val BLOCKED = "www.wenku8.cc"

    fun migrate(stored: String?): String = stored.orEmpty()

    /** Move installs that still have the old slow default onto the fast host. */
    fun migrateDefault(stored: String?): String =
        if (stored.isNullOrBlank() || stored == FALLBACK) WORKING else stored

    /** True when [host] is the one that serves requests. */
    fun isWorking(host: String?): Boolean = host == WORKING

    /** Ordered hosts for a request: the preference first, then the other host. */
    fun candidates(preferred: String?): List<String> {
        val first = preferred?.takeIf(::isWebHost)
            ?: preferred?.takeIf { it.isNotBlank() }
            ?: WORKING
        return listOf(first, WORKING, FALLBACK).distinct()
    }

    private fun isWebHost(host: String): Boolean =
        host == WORKING || host == FALLBACK
}
