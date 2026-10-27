package com.cyh128.hikari_novel.data.source.remote

import java.io.IOException

/** HTTP failure from bilinovel with the server's optional retry hint. */
class BiliHttpException(
    val code: Int,
    val retryAfterMillis: Long? = null
) : IOException("HTTP $code")
