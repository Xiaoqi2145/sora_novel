package com.cyh128.hikari_novel.data.source.remote

/**
 * Cookie state for bilinovel search.
 *
 * The site hashes the current ticket into `jieqiSearchJs`, then expects that
 * exact ticket back with the form POST. Keeping the cookie handling here makes
 * the three-step handshake deterministic and testable without a network.
 */
class BiliSearchSession {
    private val values = linkedMapOf<String, String>()

    fun header(): String = values.entries.joinToString("; ") { "${it.key}=${it.value}" }

    fun has(name: String): Boolean = values.containsKey(name)

    fun get(name: String): String? = values[name]

    fun remove(name: String) {
        values.remove(name)
    }

    fun without(vararg names: String): String =
        values.filterKeys { it !in names }.entries.joinToString("; ") { "${it.key}=${it.value}" }

    fun put(name: String, value: String) {
        if (name.isBlank()) return
        if (value.isBlank()) values.remove(name) else values[name] = value
    }

    /**
     * Captures an HTTP cookie, including the JavaScript assignment served for
     * `jieqiSearchJs`.
     */
    fun capture(header: String) {
        val first = header.substringBefore(';').trim()
        val equals = first.indexOf('=')
        if (equals <= 0) return
        put(first.substring(0, equals).trim(), first.substring(equals + 1).trim())
    }

    fun captureScript(script: String) {
        Regex("""jieqiSearchJs=([^;]+)""").find(script)?.groupValues?.get(1)?.let {
            put("jieqiSearchJs", it)
        }
    }

    fun snapshot(): Map<String, String> = LinkedHashMap(values)

    fun replaceWith(cookies: Map<String, String>) {
        values.clear()
        values.putAll(cookies)
    }

    fun clear() {
        values.clear()
    }
}
