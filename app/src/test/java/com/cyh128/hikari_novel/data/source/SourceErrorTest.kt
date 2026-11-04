package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.InFiveSecondException
import com.cyh128.hikari_novel.data.source.remote.BiliHttpException
import java.io.IOException
import java.net.SocketTimeoutException
import org.jsoup.HttpStatusException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class SourceErrorTest {
    @Test
    fun biliHttpFailuresKeepStatusAndRetryHint() {
        val denied = BiliHttpException(403).toSourceException()
        assertEquals(SourceErrorKind.ACCESS_DENIED, denied.kind)
        assertEquals(403, denied.httpStatus)

        val limited = BiliHttpException(429, 3_000L).toSourceException()
        assertEquals(SourceErrorKind.RATE_LIMITED, limited.kind)
        assertEquals(3_000L, limited.retryAfterMillis)
    }

    @Test
    fun commonFailuresAreDistinguished() {
        assertEquals(
            SourceErrorKind.RATE_LIMITED,
            InFiveSecondException().toSourceException().kind
        )
        assertEquals(
            SourceErrorKind.TIMEOUT,
            SocketTimeoutException("timeout").toSourceException().kind
        )
        assertEquals(
            SourceErrorKind.NETWORK_FAILED,
            IOException("offline").toSourceException().kind
        )
        assertEquals(
            SourceErrorKind.ACCESS_DENIED,
            HttpStatusException("denied", 403, "https://example.test").toSourceException().kind
        )
    }

    @Test
    fun cancellationIsPropagatedRatherThanConverted() {
        val cancellation = CancellationException("cancel")
        val thrown = assertThrows(CancellationException::class.java) {
            cancellation.toSourceException()
        }
        assertSame(cancellation, thrown)
    }
}
