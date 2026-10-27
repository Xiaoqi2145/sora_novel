package com.cyh128.hikari_novel.data.source.local.mmkv

/** Storage boundary for bilinovel guard cookies that survive cold starts. */
interface BiliSearchCookieStore {
    fun load(now: Long): Map<String, String>

    fun save(cookies: Map<String, String>, now: Long)
}
