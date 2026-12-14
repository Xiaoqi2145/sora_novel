package com.cyh128.hikari_novel.data.source.remote

import java.io.IOException

/**
 * HTTP failure from bilinovel with the server's optional retry hint.
 *
 * A denial can affect individual resources while the home page still works.
 * Only explicit verification markers indicate an interactive challenge.
 */
class BiliHttpException(
    val code: Int,
    val retryAfterMillis: Long? = null,
    val verificationRequired: Boolean = false
) : IOException(if (verificationRequired) "哔哩轻小说要求网页验证" else messageFor(code)) {

    val isAccessDenied: Boolean get() = code == 403 || verificationRequired

    private companion object {
        fun messageFor(code: Int): String = when (code) {
            403 -> "哔哩轻小说拒绝访问（HTTP 403），当前网络可能已被站点限制，请稍后或更换网络再试"
            429 -> "哔哩轻小说请求过于频繁（HTTP 429），请稍后再试"
            in 500..599 -> "哔哩轻小说服务器暂时不可用（HTTP $code），请稍后再试"
            else -> "HTTP $code"
        }
    }
}
