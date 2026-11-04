package com.cyh128.hikari_novel.data.model

/** Pure session rule shared by startup and per-feature login gates. */
object LoginSession {
    const val FIVE_SECOND_RETRY_MILLIS = 5_000L

    fun isUsable(
        username: String?,
        password: String?,
        cookie: String?,
        expiresAt: Long?,
        now: Long = System.currentTimeMillis()
    ): Boolean =
        !username.isNullOrBlank() &&
            !password.isNullOrBlank() &&
            !cookie.isNullOrBlank() &&
            (expiresAt ?: 0L) > now
}
