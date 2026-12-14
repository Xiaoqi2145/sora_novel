package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.R
import com.cyh128.hikari_novel.data.model.EmptyException
import com.cyh128.hikari_novel.data.model.InFiveSecondException
import com.cyh128.hikari_novel.data.model.LoginSession
import com.cyh128.hikari_novel.data.model.NetworkException
import com.cyh128.hikari_novel.data.source.remote.BiliHttpException
import com.cyh128.hikari_novel.data.source.remote.Wenku8Headers
import com.cyh128.hikari_novel.util.ResourceUtil
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.SocketTimeoutException
import org.jsoup.HttpStatusException
import kotlinx.coroutines.CancellationException

enum class SourceErrorKind {
    UNSUPPORTED,
    LOGIN_REQUIRED,
    ACCESS_DENIED,
    VERIFICATION_REQUIRED,
    RATE_LIMITED,
    TIMEOUT,
    NOT_FOUND,
    PARSE_FAILED,
    NETWORK_FAILED
}

/**
 * A normalized failure at a provider boundary. The cause remains available for
 * diagnostics and callers that need site-specific behavior.
 */
class SourceException(
    val kind: SourceErrorKind,
    override val message: String?,
    val httpStatus: Int? = null,
    val retryAfterMillis: Long? = null,
    cause: Throwable? = null
) : Exception(message, cause)

fun Throwable.toSourceException(): SourceException {
    if (this is SourceException) return this
    if (this is CancellationException) throw this
    if (this is BiliHttpException) {
        return SourceException(
            kind = when {
                verificationRequired -> SourceErrorKind.VERIFICATION_REQUIRED
                isAccessDenied -> SourceErrorKind.ACCESS_DENIED
                code == 429 -> SourceErrorKind.RATE_LIMITED
                code == 404 -> SourceErrorKind.NOT_FOUND
                else -> SourceErrorKind.NETWORK_FAILED
            },
            message = message,
            httpStatus = code,
            retryAfterMillis = retryAfterMillis,
            cause = this
        )
    }
    if (this is UnsupportedOperationException) {
        return SourceException(SourceErrorKind.UNSUPPORTED, message, cause = this)
    }
    if (this is SourceException) return this
    if (this is InFiveSecondException) {
        return SourceException(
            SourceErrorKind.RATE_LIMITED,
            message,
            retryAfterMillis = LoginSession.FIVE_SECOND_RETRY_MILLIS,
            cause = this
        )
    }
    if (this is SocketTimeoutException ||
        (this is IOException && message.orEmpty().contains("timeout", ignoreCase = true))
    ) {
        return SourceException(SourceErrorKind.TIMEOUT, message, cause = this)
    }
    if (this is EmptyException) {
        return SourceException(SourceErrorKind.NOT_FOUND, message, cause = this)
    }
    if (this is HttpStatusException) {
        return SourceException(
            kind = when {
                statusCode == 401 -> SourceErrorKind.LOGIN_REQUIRED
                statusCode == 403 -> SourceErrorKind.ACCESS_DENIED
                statusCode == 404 -> SourceErrorKind.NOT_FOUND
                statusCode == 429 -> SourceErrorKind.RATE_LIMITED
                else -> SourceErrorKind.NETWORK_FAILED
            },
            message = message,
            httpStatus = statusCode,
            cause = this
        )
    }
    if (this is NetworkException || this is IOException) {
        return SourceException(SourceErrorKind.NETWORK_FAILED, message, cause = this)
    }
    if (this is IllegalArgumentException || this is IllegalStateException) {
        return SourceException(SourceErrorKind.PARSE_FAILED, message, cause = this)
    }
    return SourceException(SourceErrorKind.NETWORK_FAILED, message, cause = this)
}

fun Throwable.toUserMessage(): String? =
    (this as? SourceException)?.kind?.let { kind ->
        when (kind) {
            SourceErrorKind.UNSUPPORTED -> ResourceUtil.getString(R.string.feature_unsupported)
            SourceErrorKind.LOGIN_REQUIRED -> ResourceUtil.getString(R.string.login_required_action)
            SourceErrorKind.VERIFICATION_REQUIRED -> ResourceUtil.getString(
                if (cause is BiliHttpException) R.string.bili_verification_required
                else R.string.wenku8_verification_required
            )
            SourceErrorKind.ACCESS_DENIED -> {
                (cause as? BiliHttpException)?.let { return it.message }
                val host = (cause as? HttpStatusException)?.url?.toHttpUrlOrNull()?.host
                val messageId = if (host != null && Wenku8Headers.isWebHost(host)) R.string.http_code_403
                else R.string.source_access_denied
                ResourceUtil.getString(messageId)
            }
            SourceErrorKind.RATE_LIMITED -> ResourceUtil.getString(R.string.http_code_429)
            SourceErrorKind.TIMEOUT -> message
                ?: ResourceUtil.getString(R.string.network_error_msg)
            SourceErrorKind.PARSE_FAILED -> message
                ?: ResourceUtil.getString(R.string.source_unexpected_page)
            SourceErrorKind.NOT_FOUND,
            SourceErrorKind.NETWORK_FAILED -> message
        }
    } ?: message
