package com.cyh128.hikari_novel.data.source.local.mmkv

import com.tencent.mmkv.MMKV
import javax.inject.Inject
import javax.inject.Singleton

/** Persists the short-lived bilinovel search guard so cold starts can reuse it. */
@Singleton
class BiliSearchConfig @Inject constructor() {
    private val cursor = MMKV.mmkvWithID("bili_search_config")

    var cookieHeader: String
        get() = cursor.decodeString("cookie_header", "") ?: ""
        set(value) {
            if (value.isBlank()) cursor.remove("cookie_header")
            else cursor.encode("cookie_header", value)
        }

    var expiresAt: Long
        get() = cursor.decodeLong("expires_at", 0L)
        set(value) {
            cursor.encode("expires_at", value)
        }

    fun load(now: Long): Map<String, String> {
        if (expiresAt <= now) return emptyMap()
        return decodeCookieHeader(cookieHeader)
    }

    fun clear() {
        cursor.remove("cookie_header")
        cursor.remove("expires_at")
    }

    companion object {
        /** Converts the persisted header into cookies. */
        fun decodeCookieHeader(header: String): Map<String, String> {
            if (header.isBlank()) return emptyMap()
            return header.split(';')
                .mapNotNull { part ->
                    val name = part.substringBefore('=', "").trim()
                    val value = part.substringAfter('=', "").trim()
                    if (name.isBlank() || value.isBlank()) null else name to value
                }
                .toMap()
        }

        const val COOKIE_LIFETIME_MS = 60 * 60 * 1000L
        const val COOKIE_SAFETY_MARGIN_MS = 5 * 60 * 1000L

        fun isReusable(cookies: Map<String, String>): Boolean =
            listOf("jieqiSearchCss", "jieqiSearchJs", "jieqiSearchTicket")
                .all(cookies::containsKey)

        fun encodeCookieHeader(cookies: Map<String, String>): String =
            cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun save(cookies: Map<String, String>, now: Long) {
        if (!isReusable(cookies)) return
        cookieHeader = encodeCookieHeader(cookies)
        expiresAt = now + COOKIE_LIFETIME_MS - COOKIE_SAFETY_MARGIN_MS
    }

    /** True when the saved header can skip the guard handshake. */
    fun isFresh(now: Long): Boolean = expiresAt > now && isReusable(decodeCookieHeader(cookieHeader))
}
