package autojs6.mobile.studio

import autojs6.mobile.studio.core.ai.AiRequestException
import autojs6.mobile.studio.core.mcp.McpException
import autojs6.mobile.studio.core.net.NetCalls
import autojs6.mobile.studio.core.net.NetErrorKind
import autojs6.mobile.studio.core.net.NetErrors
import autojs6.mobile.studio.core.net.RetryPolicy
import autojs6.mobile.studio.core.net.withRetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException

class NetPolicyTest {

    private val noSleep: suspend (Long) -> Unit = {}

    @Test
    fun statusCodesAreClassified() {
        assertEquals(NetErrorKind.AUTH, NetErrors.fromStatus(401))
        assertEquals(NetErrorKind.RATE_LIMITED, NetErrors.fromStatus(429))
        assertEquals(NetErrorKind.SERVER, NetErrors.fromStatus(503))
        assertEquals(NetErrorKind.CLIENT, NetErrors.fromStatus(422))
        assertEquals(NetErrorKind.TIMEOUT, NetErrors.fromIo(SocketTimeoutException()))
        assertEquals(NetErrorKind.CONNECT, NetErrors.fromIo(ConnectException()))
    }

    @Test
    fun retryAfterIsParsedAndCapped() {
        assertEquals(2_000L, NetErrors.parseRetryAfterMillis("2"))
        assertEquals(NetErrors.MAX_RETRY_AFTER_MS, NetErrors.parseRetryAfterMillis("999"))
        assertNull(NetErrors.parseRetryAfterMillis("Wed, 21 Oct 2015 07:28:00 GMT"))
    }

    @Test
    fun retryableFailureIsRetriedUntilSuccess() = runBlocking {
        var calls = 0
        val delays = mutableListOf<Long>()
        val result = withRetry(RetryPolicy(maxAttempts = 3, baseDelayMs = 100), sleep = { delays += it }) {
            calls++
            if (calls < 3) throw AiRequestException("busy", kind = NetErrorKind.SERVER)
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(listOf(100L, 200L), delays)
    }

    @Test
    fun retryAfterHintOverridesBackoff() = runBlocking {
        val delays = mutableListOf<Long>()
        var calls = 0
        withRetry(RetryPolicy(maxAttempts = 2), sleep = { delays += it }) {
            if (calls++ == 0) throw McpException("slow", kind = NetErrorKind.RATE_LIMITED, retryAfterMs = 1_500)
        }
        assertEquals(listOf(1_500L), delays)
    }

    @Test
    fun nonRetryableAndExhaustedFailuresPropagate() = runBlocking {
        var calls = 0
        try {
            withRetry(RetryPolicy.IDEMPOTENT, noSleep) { calls++; throw AiRequestException("key", kind = NetErrorKind.AUTH) }
            fail()
        } catch (e: AiRequestException) {
            assertEquals(1, calls)
        }
        calls = 0
        try {
            withRetry(RetryPolicy.IDEMPOTENT, noSleep) { calls++; throw McpException("down", kind = NetErrorKind.CONNECT) }
            fail()
        } catch (e: McpException) {
            assertEquals(3, calls)
        }
    }

    @Test
    fun timeoutsAreNotRetriedForIdempotentOrConnectOnly() {
        assertTrue(!RetryPolicy.IDEMPOTENT.retryOn(NetErrorKind.TIMEOUT))
        assertTrue(!RetryPolicy.CONNECT_ONLY.retryOn(NetErrorKind.SERVER))
        assertTrue(RetryPolicy.CHAT.retryOn(NetErrorKind.RATE_LIMITED))
    }

    @Test
    fun cancellationAndPlainExceptionsAreNeverRetried() = runBlocking {
        var calls = 0
        try {
            withRetry(RetryPolicy(maxAttempts = 5), noSleep) { calls++; throw CancellationException("stop") }
        } catch (_: CancellationException) {
        }
        assertEquals(1, calls)
        calls = 0
        try {
            withRetry(RetryPolicy(maxAttempts = 5), noSleep) { calls++; throw IllegalArgumentException("bad") }
        } catch (_: IllegalArgumentException) {
        }
        assertEquals(1, calls)
    }

    @Test
    fun cancellableIoReturnsAndRethrows() = runBlocking {
        assertEquals(42, NetCalls.cancellableIo { 42 })
        try {
            NetCalls.cancellableIo { throw McpException("x", kind = NetErrorKind.PROTOCOL) }
            fail()
        } catch (e: McpException) {
            assertEquals(NetErrorKind.PROTOCOL, e.kind)
        }
    }

    @Test
    fun exceptionDefaultsStayBackwardCompatible() {
        assertEquals(NetErrorKind.UNKNOWN, AiRequestException("m").kind)
        val e = McpException("m", status = 500)
        assertEquals(500, e.status)
        assertEquals(NetErrorKind.UNKNOWN, e.kind)
    }
}
