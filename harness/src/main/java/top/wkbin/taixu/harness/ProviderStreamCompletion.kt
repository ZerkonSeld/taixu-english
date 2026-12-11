package top.wkbin.taixu.harness

import java.io.EOFException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import top.wkbin.taixu.harness.effects.safePrefixEnd

/** Protocol completion is required before partial text or tool arguments can be accepted. */
internal fun requireStreamCompletion(completed: Boolean, protocol: String) {
    if (!completed) throw EOFException("$protocol streaming response ended early without a completion event; generated content does not mean the Task is complete")
}

/** Never turn an exhausted input window into a nominally valid one-token request. */
internal fun requireOutputHeadroom(available: Int, requested: Int) {
    if (available < minOf(requested, 256)) {
        throw LlmContextOverflowException("Not enough remaining output space in context ($available tokens left, $requested tokens requested for output); history needs to be compacted")
    }
}

internal fun requireOutputCompletion(reason: String?, inputTokens: Int = 0, outputChars: Int = Int.MAX_VALUE) {
    if (reason == "refusal") {
        throw IllegalStateException("The model refused to generate a reply (stop_reason=refusal)")
    }
    if (reason in setOf("length", "max_tokens", "max_output_tokens")) {
        if (inputTokens >= 64_000 && outputChars <= 2) {
            throw LlmContextOverflowException("Large-context request hit the token limit after only $outputChars characters of output ($reason)")
        }
        throw LlmOutputLimitException("Model output hit the token limit ($reason) and the reply is incomplete. Increase the output budget and try again")
    }
}

/** SSE errors use HTTP 200; retain recoverable overflow and transient server classifications. */
internal fun providerStreamError(body: String, allowImmediateKeyRotation: Boolean = false): Exception {
    val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
    val error = root?.get("error") as? JsonObject ?: root
    val kinds = listOf("code", "type").mapNotNull { key ->
        error?.get(key)?.let { it as? JsonPrimitive }?.contentOrNull?.lowercase()
    }
    val classified = when {
        kinds.any { it in setOf("rate_limit_exceeded", "rate_limit_error", "rate_limit", "429",
            "insufficient_quota", "quota_exceeded", "quota_exhausted", "resource_exhausted") } ->
            ProviderClient.rateLimitException(429, body, null)
        kinds.any { it in setOf("overloaded_error", "server_error", "api_error", "internal_server_error") } ->
            ProviderClient.transientHttpException(503, body, null)
        else -> ProviderClient.contextOverflowException(400, body)
    }
    val rawMsg = error?.get("message")?.let {
        it as? JsonPrimitive
    }?.contentOrNull ?: body
    val message = "Upstream in-stream error: " + rawMsg.substring(0, safePrefixEnd(rawMsg, 300))
    return when (classified) {
        is LlmRateLimitException -> LlmRateLimitException(message, classified.retryAfterSeconds,
            classified.quotaExhausted, allowImmediateKeyRotation = allowImmediateKeyRotation)
        is TransientHttpException -> TransientHttpException(message, classified.httpCode, classified.retryAfterSeconds)
        is LlmContextOverflowException -> LlmContextOverflowException(message)
        is LlmInvalidOutputTokensException -> LlmInvalidOutputTokensException(message)
        else -> IllegalStateException(message)
    }
}
