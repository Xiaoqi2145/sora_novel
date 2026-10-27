package com.cyh128.hikari_novel.data.source.remote

/** Keeps ticket-reset retries separate from ordinary network retries. */
object BiliSearchRetryPolicy {
    fun shouldRestartSessionAfterBlankResult(): Boolean = true
}
