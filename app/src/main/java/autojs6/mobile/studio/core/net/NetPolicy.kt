package autojs6.mobile.studio.core.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/** Structured classification of HTTP / transport failures shared by AI and MCP clients. */
enum class NetErrorKind {
    TIMEOUT, CONNECT, NETWORK, AUTH, NOT_FOUND, PAYLOAD_TOO_LARGE, RATE_LIMITED, SERVER, CLIENT, PROTOCOL, UNKNOWN;

    val retryable: Boolean
        get() = this == TIMEOUT || this == CONNECT || this == NETWORK || this == RATE_LIMITED || this == SERVER
}

/** Implemented by client exceptions so [withRetry] can decide without knowing concrete types. */
interface RetryableFailure {
    val kind: NetErrorKind
    val retryAfterMs: Long?
}

object NetErrors {
    const val MAX_RETRY_AFTER_MS = 10_000L

    fun fromStatus(status: Int): NetErrorKind = when (status) {
        401, 403 -> NetErrorKind.AUTH
        404 -> NetErrorKind.NOT_FOUND
        408 -> NetErrorKind.TIMEOUT
        413 -> NetErrorKind.PAYLOAD_TOO_LARGE
        429 -> NetErrorKind.RATE_LIMITED
        in 500..599 -> NetErrorKind.SERVER
        in 400..499 -> NetErrorKind.CLIENT
        else -> NetErrorKind.UNKNOWN
    }

    fun fromIo(error: IOException): NetErrorKind = when (error) {
        is InterruptedIOException -> NetErrorKind.TIMEOUT // includes SocketTimeoutException and OkHttp callTimeout
        is ConnectException, is UnknownHostException, is NoRouteToHostException -> NetErrorKind.CONNECT
        else -> NetErrorKind.NETWORK
    }

    /** Parses a delta-seconds Retry-After header; HTTP-date form is ignored. */
    fun parseRetryAfterMillis(value: String?, maxMs: Long = MAX_RETRY_AFTER_MS): Long? =
        value?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.let { (it * 1000).coerceAtMost(maxMs) }
}

data class RetryPolicy(
    val maxAttempts: Int = 1,
    val baseDelayMs: Long = 400,
    val maxDelayMs: Long = 4_000,
    val retryOn: (NetErrorKind) -> Boolean = { it.retryable },
) {
    fun delayFor(attempt: Int, hintMs: Long?): Long =
        hintMs?.coerceAtMost(maxDelayMs) ?: (baseDelayMs shl (attempt - 1).coerceIn(0, 10)).coerceAtMost(maxDelayMs)

    companion object {
        val NONE = RetryPolicy(maxAttempts = 1)

        /** Read-only requests; skips TIMEOUT to avoid multiplying long waits. */
        val IDEMPOTENT = RetryPolicy(maxAttempts = 3, retryOn = { it.retryable && it != NetErrorKind.TIMEOUT })

        /** Non-idempotent calls: retry only when the request provably never left the device. */
        val CONNECT_ONLY = RetryPolicy(maxAttempts = 2, retryOn = { it == NetErrorKind.CONNECT })

        /** Chat completions: connect failures, throttling and 5xx. */
        val CHAT = RetryPolicy(
            maxAttempts = 2,
            retryOn = { it == NetErrorKind.CONNECT || it == NetErrorKind.RATE_LIMITED || it == NetErrorKind.SERVER },
        )
    }
}

/** Runs [block], retrying [RetryableFailure]s allowed by [policy]. Cancellation is never retried. */
suspend fun <T> withRetry(
    policy: RetryPolicy,
    sleep: suspend (Long) -> Unit = { delay(it) },
    block: suspend (attempt: Int) -> T,
): T {
    var attempt = 1
    while (true) {
        try {
            return block(attempt)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val failure = error as? RetryableFailure ?: throw error
            if (attempt >= policy.maxAttempts || !policy.retryOn(failure.kind)) throw error
            sleep(policy.delayFor(attempt, failure.retryAfterMs))
            attempt += 1
        }
    }
}

/**
 * Bridges coroutine cancellation to blocking OkHttp calls: calls registered via
 * [track] inside [cancellableIo] are cancelled when the coroutine is cancelled,
 * and the resulting IOException surfaces as CancellationException.
 */
object NetCalls {

    private class CallSet {
        @Volatile var cancelled = false
        private val calls = ConcurrentHashMap.newKeySet<Call>()

        fun add(call: Call) {
            calls.add(call)
            if (cancelled) call.cancel()
        }

        fun cancelAll() {
            cancelled = true
            calls.forEach { it.cancel() }
        }
    }

    private val current = ThreadLocal<CallSet?>()

    fun track(call: Call): Call {
        current.get()?.add(call)
        return call
    }

    suspend fun <T> cancellableIo(block: () -> T): T = withContext(Dispatchers.IO) {
        val set = CallSet()
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                set.cancelAll()
            }
        }
        current.set(set)
        try {
            block()
        } catch (error: Throwable) {
            ensureActive()
            throw error
        } finally {
            current.remove()
            watcher.cancel()
        }
    }
}
