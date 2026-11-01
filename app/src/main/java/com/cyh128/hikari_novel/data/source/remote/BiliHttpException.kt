package com.cyh128.hikari_novel.data.source.remote

import java.io.IOException

/**
 * HTTP failure from bilinovel with the server's optional retry hint.
 *
 * A 403 is not a missing book: the site refuses this network outright (IP or
 * region block) and every endpoint, including the home page, answers with the
 * same bare nginx error page. It gets its own readable message so the reader
 * UI does not present it as a parse failure, and [isAccessDenied] lets callers
 * back off instead of hammering a host that is already rejecting us.
 */
class BiliHttpException(
    val code: Int,
    val retryAfterMillis: Long? = null
) : IOException(messageFor(code)) {

    val isAccessDenied: Boolean get() = code == 403

    private companion object {
        fun messageFor(code: Int): String = when (code) {
            403 -> "哔哩轻小说拒绝访问（HTTP 403），当前网络可能已被站点限制，请稍后或更换网络再试"
            429 -> "哔哩轻小说请求过于频繁（HTTP 429），请稍后再试"
            in 500..599 -> "哔哩轻小说服务器暂时不可用（HTTP $code），请稍后再试"
            else -> "HTTP $code"
        }
    }
}
