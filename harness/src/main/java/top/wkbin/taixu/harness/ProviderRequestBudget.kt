package top.wkbin.taixu.harness

import okhttp3.Interceptor
import okhttp3.Response

/** Checks the serialized protocol body, including tools and opaque Responses replay data. */
internal class ProviderRequestBudget(
    private val limitBytes: Long = ContextWindowPolicy.REQUEST_BODY_HARD_LIMIT_BYTES.toLong(),
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        request.body?.let { body ->
            val bytes = body.contentLength()
            if (bytes < 0) throw IllegalStateException("Unable to determine the model request size; sending stopped")
            if (bytes > limitBytes) throw LlmContextOverflowException(
                "The serialized model request is $bytes bytes, exceeding the local send limit of $limitBytes bytes")
        }
        return chain.proceed(request)
    }
}
