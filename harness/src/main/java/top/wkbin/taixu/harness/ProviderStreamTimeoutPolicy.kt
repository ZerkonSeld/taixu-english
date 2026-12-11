package top.wkbin.taixu.harness

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import top.wkbin.taixu.harness.session.ProviderActivityContext

/** Reasoning may stay server-side with no visible deltas for several minutes. */
internal const val REASONING_STREAM_WAIT_MS = 10 * 60 * 1_000L

/** SSE comments are real transport activity even when the model exposes no reasoning text. */
internal fun observeStreamHeartbeat(line: String, state: AtomicInteger, watchdog: Job) {
    if (line.startsWith(":") && state.compareAndSet(
            ProviderClient.FIRST_EVENT_WAITING, ProviderClient.FIRST_EVENT_RECEIVED,
        )
    ) watchdog.cancel()
}

internal suspend fun observeStreamActivity(line: String, state: AtomicInteger, watchdog: Job) {
    observeStreamHeartbeat(line, state, watchdog)
    kotlinx.coroutines.currentCoroutineContext()[ProviderActivityContext]?.transport()
}

internal fun streamFailure(
    error: IOException,
    firstEventState: Int,
    firstWaitMs: Long,
    readWaitMs: Long,
): IOException {
    if (firstEventState == ProviderClient.FIRST_EVENT_TIMED_OUT) {
        return FirstResponseTimeoutException(firstWaitMs).apply { initCause(error) }
    }
    val detail = when {
        error is SocketTimeoutException && firstEventState == ProviderClient.FIRST_EVENT_RECEIVED ->
            "Client received no stream data or heartbeat for ${readWaitMs / 1_000}s in a row; connection closed due to read timeout"
        error is SocketTimeoutException ->
            "Connection or read timed out before the model's first response; no stream event or heartbeat received yet"
        else -> return error
    }
    return SocketTimeoutException(detail).apply { initCause(error) }
}
