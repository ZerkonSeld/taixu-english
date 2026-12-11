package top.wkbin.taixu.harness

import top.wkbin.taixu.harness.core.LlmApi
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import top.wkbin.taixu.harness.directory.HostCapabilityDirectory
import top.wkbin.taixu.harness.mcp.toApiToolDefinition
import java.net.URI
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
/** 可独立测试的 HTTP 层：OpenAI 兼容 chat/completions 请求与响应解析。 */
internal class ChatApi(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) : LlmApiAdapter {
    override val api = LlmApi.OPENAI_COMPLETIONS
    @OptIn(InternalCoroutinesApi::class)
    override suspend fun chat(model: ModelConfig, messages: List<ApiMessage>): ChatResult =
        withContext(Dispatchers.IO) {
            val call = okHttpClient.newCall(buildRequest(model, messages, stream = false))
            // 与流式路径一致：取消时立即关闭 socket，否则阻塞的 execute()/body.string()
            // 不感知协程取消，用户点"停止"后最长要等满 callTimeout。
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion(onCancelling = true) { call.cancel() }
            try {
                call.execute().use { response ->
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        if (response.code in setOf(401, 402, 403, 429)) {
                            throw ProviderClient.rateLimitException(response.code, body, response.header("Retry-After"))
                        }
                        if (response.code in 500..599) {
                            throw ProviderClient.transientHttpException(response.code, body, response.header("Retry-After"))
                        }
                        throw ProviderClient.contextOverflowException(response.code, body)
                    }
                    if (!ProviderClient.looksLikeJsonResponse(body)) {
                        throw IllegalStateException(
                            ProviderClient.formatHttpErrorMessage(response.code, body),
                        )
                    }
                    val parsed = json.decodeFromString(ChatCompletionResponse.serializer(), body)
                    parsed.toValidatedResult(ProviderClient.estimateApiMessageTokens(messages))
                }
            } finally {
                cancelHandle?.dispose()
            }
        }

    /**
     * 流式调用：逐行读取 SSE（data: ...），每个内容增量立即通过 [onDelta] 回调
     * 交给 UI；工具调用参数按 index 分片累积。推理增量通过 [onReasoning] 回调。
     *
     * 默认携带 stream_options.include_usage 请求最终 usage 块；个别严格校验的
     * Provider 会因此在流开始前 400。仅捕获 [StreamOptionsRejectedException] 并降级重试一次，
     * 避免把中途 [IllegalStateException]（如预算超限）误当成可重放的协议拒绝。
     */
    @OptIn(InternalCoroutinesApi::class)
    override suspend fun chatStream(
        model: ModelConfig,
        messages: List<ApiMessage>,
        onReasoning: (String) -> Unit,
        onToolProgress: (ToolCallStreamProgress) -> Unit,
        onDelta: (String) -> Unit,
    ): ChatResult = try {
        executeStream(model, messages, onReasoning, onToolProgress, onDelta, includeUsage = true)
    } catch (_: StreamOptionsRejectedException) {
        executeStream(model, messages, onReasoning, onToolProgress, onDelta, includeUsage = false)
    }

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun executeStream(
        model: ModelConfig,
        messages: List<ApiMessage>,
        onReasoning: (String) -> Unit,
        onToolProgress: (ToolCallStreamProgress) -> Unit,
        onDelta: (String) -> Unit,
        includeUsage: Boolean,
    ): ChatResult = withContext(Dispatchers.IO) {
        val call = okHttpClient.newCall(buildRequest(model, messages, stream = true, includeUsage = includeUsage))
        // 关键：阻塞式 readUtf8Line() 不感知协程取消。用户点"停止"时必须主动 call.cancel()
        // 关闭底层 socket，阻塞读才会立刻抛出 IOException 退出——否则要等读超时，
        // 表现为"停止按钮没反应"。
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion(onCancelling = true) { call.cancel() }
        // source.timeout() 只有收到 HTTP 响应头后才生效。看门狗覆盖 DNS、连接、请求体上传、
        // 等待响应头以及首个 SSE 事件的完整阶段，避免大请求仍静默等满 callTimeout。
        val firstEventTimeoutMs = firstEventTimeoutMs(messages, model)
        val firstEventState = AtomicInteger(ProviderClient.FIRST_EVENT_WAITING)
        val firstEventWatchdog = launch { awaitFirstEventTimeout(firstEventTimeoutMs, firstEventState) { call.cancel() } }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val rawBody = ProviderStreamIo.readUtf8Bounded(response.body.source(), 16_384).first
                    if (response.code in setOf(401, 402, 403, 429)) {
                        throw ProviderClient.rateLimitException(response.code, rawBody, response.header("Retry-After"))
                    }
                    if (response.code in 500..599) {
                        throw ProviderClient.transientHttpException(response.code, rawBody, response.header("Retry-After"))
                    }
                    // 仅在流尚未开始、且明确拒绝 stream_options 时抛专用异常，供外层无增量重试。
                    if (includeUsage && rawBody.contains("stream_options", ignoreCase = true)) {
                        throw StreamOptionsRejectedException(
                            ProviderClient.formatHttpErrorMessage(response.code, rawBody),
                        )
                    }
                    throw ProviderClient.contextOverflowException(response.code, rawBody)
                }
                val source = response.body.source()
                val decoder = ChatCompletionsStreamDecoder(json, ProviderClient.estimateApiMessageTokens(messages),
                    onReasoning, onToolProgress, onDelta)
                // 空响应诊断首部：只缓冲到出现首个 data: 行为止（或到上限），
                // 既不把整段流式正文留在内存，又能在"什么都没收到"时把上游真实返回写进错误。
                val rawHead = StringBuilder()
                var sawSseData = false
                // 非 SSE 响应体：部分 OpenAI 兼容网关忽略 stream:true，直接返回整段 JSON 补全。
                // 此前这种 body 因"没有 data: 行"被逐行丢弃，最终表现为空回复。
                var nonSseBody: String? = null
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    observeStreamActivity(line, firstEventState, firstEventWatchdog)
                    if (!sawSseData && rawHead.length < ProviderClient.RESPONSE_HEAD_CAPTURE_CHARS) {
                        rawHead.append(line).append('\n')
                    }
                    if (!line.startsWith("data:")) {
                        val trimmed = line.trimStart()
                        val sseField = trimmed.isEmpty() ||
                            trimmed.startsWith("event:") || trimmed.startsWith("id:") ||
                            trimmed.startsWith("retry:") || trimmed.startsWith(":")
                        if (!sawSseData && !sseField) {
                            nonSseBody = ProviderStreamIo.captureNonSseBody(source, line)
                            break
                        }
                        continue
                    }
                    sawSseData = true
                    val data = line.removePrefix("data:").trim()
                    val status = decoder.accept(data)
                    if (status.recognized && firstEventState.compareAndSet(
                            ProviderClient.FIRST_EVENT_WAITING, ProviderClient.FIRST_EVENT_RECEIVED)) firstEventWatchdog.cancel()
                    if (status.terminal) break
                }
                // Non-SSE JSON fallback belongs to transport; protocol decoder only accepts SSE.
                (if (sawSseData) decoder.finish() else ChatResult(content = null, toolCalls = emptyList()))
                .let { streamed ->
                    // HTTP 200 却什么都没产出：先按非流式 JSON 兜底解析，仍拿不到内容就明确报错。
                    // 绝不允许空响应继续往下走——它会一路"无工具调用 → 收尾 → Outcome=completed"，
                    // 前台看不到任何内容也没有任何错误，即用户反馈的「发消息没有回复」。
                    if (streamed.isBlankResponse) {
                        resolveBlankStreamResult(nonSseBody, rawHead.toString(), ProviderClient.estimateApiMessageTokens(messages))
                    } else {
                        streamed
                    }
                }
            }
        } catch (io: IOException) {
            throw streamFailure(io, firstEventState.get(), firstEventTimeoutMs, okHttpClient.readTimeoutMillis.toLong())
        } finally {
            firstEventWatchdog.cancel()
            cancelHandle?.dispose()
        }
    }

    /** 非流式补全消息 → 统一 [ChatResult]（与 [chat] 同一口径，供兜底解析复用）。 */
    private fun ChatResponseMessage.toChatResult(usage: ChatUsage): ChatResult {
        val calls = tool_calls.orEmpty().mapNotNull { call ->
            call.function.let { fn ->
                if (fn.name.isBlank()) null else ApiToolCallSpec(
                    call.id.ifBlank { ToolCallIdNormalizer.normalize(null) },
                    fn.name, fn.arguments.ifBlank { "{}" }, call.googleThoughtSignature,
                )
            }
        }
        val (extractedContent, extractedReasoning) =
            ProviderClient.extractThinkTags(content, reasoning_content)
        return ChatResult(
            content = extractedContent,
            toolCalls = calls,
            reasoningContent = extractedReasoning,
            usage = usage,
        )
    }

    /**
     * 流式请求拿到了完全空的一轮（HTTP 200，但无正文/推理/工具调用）。
     *
     * 先按非流式 JSON 补全兜底解析：[nonSseBody] 非空说明响应体根本不是 SSE
     * （网关忽略了 `stream: true`），此前这种 body 会被逐行丢弃、最终表现为"空回复"。
     * 兜底仍无内容时抛 [LlmEmptyResponseException]，并附上原始响应首部——
     * 把一次"什么都没有"变成可定位、可重试的失败。
     */
    private fun resolveBlankStreamResult(nonSseBody: String?, rawHead: String, inputTokens: Int): ChatResult {
        val body = nonSseBody?.trim().orEmpty()
        if (body.isNotEmpty() && ProviderClient.looksLikeJsonResponse(body)) {
            val parsed = runCatching {
                json.decodeFromString(ChatCompletionResponse.serializer(), body)
            }.getOrNull()
            if (parsed != null) {
                val recovered = parsed.toValidatedResult(inputTokens)
                if (!recovered.isBlankResponse) return recovered
            }
        }
        throw LlmEmptyResponseException(
            ProviderClient.EMPTY_RESPONSE_MESSAGE +
                ProviderClient.describeResponseHead(body.ifEmpty { rawHead }),
        )
    }

    private fun ChatCompletionResponse.toValidatedResult(inputTokens: Int): ChatResult {
        val choice = choices.firstOrNull()
        val result = (choice?.message ?: ChatResponseMessage()).toChatResult(usage?.toChatUsage() ?: ChatUsage())
        requireOutputCompletion(choice?.finish_reason, inputTokens,
            result.content.orEmpty().length + result.reasoningContent.orEmpty().length)
        return result
    }

    private fun buildRequest(model: ModelConfig, messages: List<ApiMessage>, stream: Boolean, includeUsage: Boolean = true): Request {
            val tools = if (model.pureChatMode) emptyList() else ProviderClient.buildDynamicTools(model)
        // JSON_TEXT 模式：把工具 JSON 描述追加到首条 system 消息末尾，让模型在纯文本中输出工具调用。
        // 只注入首条：压缩摘要层也是 system 消息，全量注入会把数千 token 的工具 schema 复制多份，
        // 还把 JSON 定义拼在「早期历史摘要」末尾污染摘要语义（Anthropic/Responses 路径本就只注入一次）。
        val effectiveMessages = if (model.capabilities.textTools && tools.isNotEmpty()) {
            val desc = ProviderClient.buildToolsTextDescription(tools)
            var injected = false
            messages.map { msg ->
                if (!injected && msg.role == "system" && !msg.content.isNullOrBlank()) {
                    injected = true
                    msg.copy(content = msg.content + "\n\n## Available tool JSON definitions (output must strictly follow these names and parameters)\n" + desc)
                } else {
                    msg
                }
            }
        } else {
            messages
        }
        // NATIVE 模式下 tools 数组独立于 messages，输出预算必须显式扣掉 schema；
        // JSON_TEXT 模式下 schema 已内联进 effectiveMessages，由 messages 口径覆盖，故传 0。
        val toolSchemaTokens =
            if (model.capabilities.nativeTools) {
                ContextWindowPolicy.estimateToolDefinitionTokens(tools)
            } else {
                0
            }
        val requestJson = buildJsonObject {
            put("model", JsonPrimitive(model.model))
            put("stream", JsonPrimitive(stream))
            if (stream && includeUsage) {
                // 请求最终 usage 块（OpenAI 官方规范字段；DeepSeek/DashScope/GLM/OpenRouter 均支持）
                put("stream_options", buildJsonObject {
                    put("include_usage", JsonPrimitive(true))
                })
            }
            model.temperature?.let { put("temperature", JsonPrimitive(it)) }
            put("max_tokens", JsonPrimitive(
                ContextWindowPolicy.outputBudget(
                    model.maxTokens,
                    8_192,
                    effectiveMessages,
                    model.contextTokens,
                    model.model,
                    model.provider,
                    toolSchemaTokens,
                ),
            ))
            model.topP?.let { put("top_p", JsonPrimitive(it)) }
            // 推理开关/强度：按厂商能力翻译（reasoning_effort / thinking_config / thinking / reasoning）
            ReasoningAdapter.openAiFields(model).forEach { (key, value) -> put(key, value) }
            // 工具调用：纯净模式与 DISABLED 模式完全不注入工具相关参数；仅 NATIVE 模式注入标准 tools
            if (model.capabilities.nativeTools && tools.isNotEmpty()) {
                put("tools", json.encodeToJsonElement(ListSerializer(ApiToolDefinition.serializer()), tools))
            }
            put("messages", buildJsonArray {
                effectiveMessages.forEach { msg ->
                    add(buildJsonObject {
                        put("role", JsonPrimitive(msg.role))
                        if (msg.imageUrls.isNotEmpty()) {
                            put("content", buildJsonArray {
                                if (!msg.content.isNullOrBlank()) {
                                    add(buildJsonObject {
                                        put("type", JsonPrimitive("text"))
                                        put("text", JsonPrimitive(msg.content))
                                    })
                                }
                                msg.imageUrls.forEach { url ->
                                    add(buildJsonObject {
                                        put("type", JsonPrimitive("image_url"))
                                        put("image_url", buildJsonObject {
                                            put("url", JsonPrimitive(url))
                                        })
                                    })
                                }
                            })
                        } else {
                            // Strict OpenAI-compatible gateways deserialize content as a required
                            // String; never omit it. Assistant tool-call turns legitimately have no
                            // text, so send an empty string instead.
                            put("content", JsonPrimitive(msg.content ?: ""))
                        }
                        msg.reasoning_content?.let { put("reasoning_content", JsonPrimitive(it)) }
                        msg.tool_call_id?.let { put("tool_call_id", JsonPrimitive(it)) }
                        msg.tool_calls?.let { calls ->
                            put("tool_calls", encodeApiToolCalls(calls, OpenAiEndpointCompat.isGoogleOpenAiEndpoint(model.baseUrl)))
                        }
                    })
                }
            })
        }
        return Request.Builder()
            .url("${model.baseUrl.trimEnd('/')}/chat/completions")
            .header("Content-Type", "application/json")
            .apply {
                model.apiKey?.let { header("Authorization", "Bearer $it") }
                ProviderClient.parseCustomHeaders(model.customHeaders).forEach { (name, value) ->
                    header(name, value)
                }
            }
            // 直接流式序列化为 UTF-8 字节，省去 JsonObject.toString() 中间的完整 String 副本，
            // 高峰时减少一份完整请求体大小的临时堆驻留。
            .post(requestJson.toJsonRequestBody(ProviderClient.JSON_MEDIA_TYPE))
            .build()
    }
}

/**
 * 残渣级思考的长度上限（字符，trim 后）：正文与工具调用全空时，思考字段只剩低于该阈值的
 * 截断残渣（空壳 think、换行、半截标签）不算"有内容"。真实推理是成段文字，起点远高于此；
 * 而放行这类残渣会落进"无工具调用 → Complete"分支，把中转截断产生的空壳响应记成任务完成。
 */
internal const val BLANK_REASONING_RESIDUAL_CHARS = 16

/** null/空白，或 trim 后低于 [BLANK_REASONING_RESIDUAL_CHARS] 的残渣级思考，均视为"没有思考内容"。 */
internal fun String?.isNullOrResidualReasoning(): Boolean =
    isNullOrBlank() || trim().length < BLANK_REASONING_RESIDUAL_CHARS

/** LLM 返回的一轮结果：纯文本 或 一个/多个工具调用。 */
/**
 * 一次补全的 token 用量（OpenAI usage 与 Anthropic usage 的统一投影）。
 * OpenAI: prompt/completion_tokens + details(cached/reasoning)；
 * Anthropic: input/output_tokens + cache_read/cache_creation_input_tokens；
 * DeepSeek: prompt_cache_hit/miss_tokens 映射为 cacheRead/cacheWrite。
 */
data class ChatUsage(
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val reasoningTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
) {
    val hasData: Boolean
        get() = inputTokens > 0 || outputTokens > 0 || reasoningTokens > 0 ||
            cacheReadTokens > 0 || cacheWriteTokens > 0
}

data class ApiToolCallSpec(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val thoughtSignature: String? = null,
)

// ---------- OpenAI 兼容 chat/completions DTO ----------

/**
 * Provider 出口的消息序列修复（最后一道防线）。
 *
 * OpenAI / DeepSeek / Anthropic 协议均要求：`role=tool` 的消息必须紧跟在
 * 包含对应 tool_call_id 的 `assistant(tool_calls)` 消息之后。中断恢复、
 * 结果跨用户边界、超长会话头部截断（branchTail）等异常历史可能破坏该约束，
 * 直接发送会被服务端 400 拒绝（DeepSeek 报
 * "Messages with role 'tool' must be a response to a preceding message with 'tool_calls'"）。
 *
 * 修复规则：
 * - 错位/孤立的 tool 结果转写为 user 文本（信息保留，协议合法）；
 * - assistant.tool_calls 后缺失的结果补占位 tool 消息，避免整轮请求被拒。
 */
internal fun sanitizeApiTranscript(messages: List<ApiMessage>): List<ApiMessage> {
    var awaitingResultIds = LinkedHashSet<String>()
    val out = mutableListOf<ApiMessage>()

    fun flushMissingResults() {
        awaitingResultIds.forEach { id ->
            out.add(
                ApiMessage(
                    role = "tool",
                    content = "(Tool result missing: history was interrupted or trimmed; re-issue the Tool call if still needed)",
                    tool_call_id = id,
                ),
            )
        }
        awaitingResultIds = LinkedHashSet()
    }

    for (message in validateResponsesTranscript(messages)) {
        when {
            message.role == "assistant" && !message.tool_calls.isNullOrEmpty() -> {
                flushMissingResults()
                out.add(message)
                awaitingResultIds = message.tool_calls.mapTo(LinkedHashSet()) { it.id }
            }
            message.role == "tool" -> {
                val id = message.tool_call_id.orEmpty()
                if (id.isNotEmpty() && id in awaitingResultIds) {
                    out.add(message)
                    awaitingResultIds.remove(id)
                } else {
                    // 紧邻的前一条不是包含该 tool_call_id 的 assistant(tool_calls)：转写为 user 文本
                    out.add(
                        ApiMessage(
                            role = "user",
                            content = "[Tool execution result (history order anomaly, converted to text)]\n${message.content.orEmpty()}",
                        ),
                    )
                }
            }
            else -> {
                if (awaitingResultIds.isNotEmpty()) flushMissingResults()
                out.add(message)
            }
        }
    }
    flushMissingResults()
    return out
}

@Serializable
data class ApiFunctionCall(
    val name: String,
    val arguments: String,
)

@Serializable
data class ApiToolDefinition(
    val type: String = "function",
    val function: ApiFunctionDefinition,
)

@Serializable
data class ApiFunctionDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
data class ChatCompletionResponse(
    val choices: List<ChatChoice> = emptyList(),
    val usage: ChatUsageResponse? = null,
)

/** OpenAI 兼容 usage 块（含 DeepSeek 缓存字段与 reasoning details）。 */
@Serializable
data class ChatUsageResponse(
    val prompt_tokens: Long? = null,
    val completion_tokens: Long? = null,
    val prompt_tokens_details: PromptTokensDetails? = null,
    val completion_tokens_details: CompletionTokensDetails? = null,
    val prompt_cache_hit_tokens: Long? = null,
    val prompt_cache_miss_tokens: Long? = null,
) {
    @Serializable
    data class PromptTokensDetails(val cached_tokens: Long? = null)

    @Serializable
    data class CompletionTokensDetails(val reasoning_tokens: Long? = null)

    fun toChatUsage(): ChatUsage = ChatUsage(
        inputTokens = prompt_tokens ?: 0,
        outputTokens = completion_tokens ?: 0,
        reasoningTokens = completion_tokens_details?.reasoning_tokens ?: 0,
        cacheReadTokens = prompt_tokens_details?.cached_tokens ?: prompt_cache_hit_tokens ?: 0,
        cacheWriteTokens = prompt_cache_miss_tokens ?: 0,
    )
}

@Serializable
data class ChatChoice(
    val message: ChatResponseMessage = ChatResponseMessage(),
    val finish_reason: String? = null,
)

@Serializable
data class ChatResponseMessage(
    val content: String? = null,
    val reasoning_content: String? = null,
    val tool_calls: List<ApiToolCall>? = null,
)

/** Compatibility facade for model resolution and the shared three-protocol request boundary. */
class ProviderClient internal constructor(
    private val modelResolver: ProviderModelResolver,
    private val transport: ProviderTransport,
) {
    suspend fun resolveModel(): ModelConfig = modelResolver.resolveModel()

    suspend fun resolveConfigured(modelId: String? = null, modelVariant: String? = null): ModelConfig =
        modelResolver.resolveConfigured(modelId, modelVariant)

    suspend fun resolveRequestedModel(
        selection: String?,
        inheritedProfileId: String? = null,
        inheritedVariant: String? = null,
    ): ModelConfig = modelResolver.resolveRequestedModel(selection, inheritedProfileId, inheritedVariant)

    suspend fun resolveSavedModelProfile(profileId: String, variant: String?): ModelConfig =
        modelResolver.resolveSavedModelProfile(profileId, variant)

    suspend fun chat(model: ModelConfig, messages: List<ApiMessage>, sessionKey: String? = null): ChatResult =
        transport.chat(model, messages, sessionKey)

    suspend fun chatStream(
        model: ModelConfig,
        messages: List<ApiMessage>,
        onReasoning: (String) -> Unit = {},
        onToolProgress: (ToolCallStreamProgress) -> Unit = {},
        onRequest: ((String, String, Long, Collection<String>) -> Unit)? = null,
        sessionKey: String? = null,
        onDelta: (String) -> Unit,
    ): ChatResult = transport.chatStream(model, messages, onReasoning, onToolProgress, onRequest, sessionKey, onDelta)

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"
        /** 大请求若迟迟没有任何合法 SSE 事件，应尽早失败并向 UI 暴露重试，而不是静默等满 callTimeout。 */
        internal const val FIRST_STREAM_EVENT_TIMEOUT_MS = 90_000L
        internal const val FIRST_EVENT_WAITING = 0
        internal const val FIRST_EVENT_RECEIVED = 1
        internal const val FIRST_EVENT_TIMED_OUT = 2

        /** 隐藏推理放宽首事件等待；关闭推理时按输入规模预留 Prefill 时间。配置值只抬高下限。 */
        internal fun resolveFirstEventTimeoutMs(
            estimatedTokens: Int,
            reasoningEnabled: Boolean = false,
            configuredBaseMs: Long = FIRST_STREAM_EVENT_TIMEOUT_MS,
        ): Long = FirstResponseWait.resolve(estimatedTokens, reasoningEnabled, configuredBaseMs)

        internal fun estimateApiMessageTokens(messages: List<ApiMessage>): Int =
            ContextWindowPolicy.estimateApiMessages(messages)

        /**
         * 单回合推理内容的累积上限（字符）。推理是执行过程草稿，不是长期上下文；
         * 超限后停止累积，防止异常模型的无界推理把会话内存与历史存储拖垮。
         */
        const val MAX_STREAM_REASONING_CHARS = 128 * 1024

        /**
         * 单轮流式响应（正文 + 思考 + 工具入参）的硬失败上限（字符）。远超正常输出体量，
         * 仅用于拦截网关重复重放 / 提示注入导致的无限输出；超限即中断本轮请求而非截断，
         * 详见 [StreamBudget]。
         */
        const val MAX_STREAM_CHARS = 4 * 1024 * 1024

        /** 流式增量上屏的发布间隔：SSE chunk 频率远高于帧率，逐 chunk 全量发布是 O(n²) 分配。 */
        const val STREAM_PUBLISH_INTERVAL_MS = 16L // Snapshot allocation only; SSE reception is never throttled.

        /**
         * 空响应的用户可见文案（唯一来源：流式层报错与 turn 层兜底共用同一句）。
         * 覆盖两类形态：三者全空，以及正文/工具全空、思考只剩截断残渣。
         * 只描述可观察现象与可执行动作，不猜测具体厂商原因。
         */
        internal const val EMPTY_RESPONSE_MESSAGE =
            "The Model returned an empty response (HTTP 200, both body and Tool calls empty, or the thinking field contains only meaningless truncated fragments)." +
                "Common causes: the Model name is unavailable on the server, blocked by a gateway/risk control, long context truncated by a relay, or a temporary upstream error." +
                "Please check the Model configuration; if needed, compact the context or switch to another Model and retry."

        /** 空响应诊断时缓冲的原始响应首部上限（字符）：只用于报错与兜底判定，不参与正文累积。 */
        internal const val RESPONSE_HEAD_CAPTURE_CHARS = 2_000

        /** 错误文案里展示的响应首部长度。 */
        private const val RESPONSE_HEAD_DISPLAY_CHARS = 160

        /**
         * 把原始响应首部压成单行诊断片段：转义换行、截断。
         * 目的是让"上游到底回了什么"能从错误文案里直接读到，而不是只有一句"空响应"。
         */
        internal fun describeResponseHead(raw: String): String {
            val compact = raw.replace('\n', ' ').replace('\r', ' ').trim()
            if (compact.isEmpty()) return ""
            val clipped = if (compact.length > RESPONSE_HEAD_DISPLAY_CHARS) {
                compact.take(RESPONSE_HEAD_DISPLAY_CHARS) + "…"
            } else {
                compact
            }
            return " Raw response head: $clipped"
        }

        /** 解析多行自定义请求头（格式为 Key: Value，支持忽略空行与 # 注释） */
        fun parseCustomHeaders(raw: String): List<Pair<String, String>> {
            if (raw.isBlank()) return emptyList()
            return raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val colonIndex = line.indexOf(':')
                    if (colonIndex > 0) {
                        val name = line.substring(0, colonIndex).trim()
                        val value = line.substring(colonIndex + 1).trim()
                        if (name.isNotEmpty() && value.isNotEmpty()) name to value else null
                    } else null
                }
                .toList()
        }

        /** Anthropic 协议自动识别：官方域名或厂商名含 anthropic/claude。 */
        fun inferProtocol(baseUrl: String, provider: String): ApiProtocol {
            val host = runCatching { URI(baseUrl.trim()).host?.lowercase() }.getOrNull().orEmpty()
            val providerLower = provider.lowercase()
            return if (host == "api.anthropic.com" ||
                providerLower.contains("anthropic") ||
                providerLower.contains("claude")
            ) {
                ApiProtocol.ANTHROPIC
            } else {
                ApiProtocol.OPENAI
            }
        }
        /**
         * 检测响应体是否不像 JSON —— 用于在 [formatHttpErrorMessage] /
         * ChatApi / AnthropicApi 的解析前短路，避免把 HTML / 纯文本 /
         * BOM 头部的内容丢给 kotlinx.serialization 抛出一串反混淆栈。
         *
         * - UTF-8 BOM (U+FEFF) 不被 Kotlin 的 [String.trimStart] 当作空白，
         *   但确实会让 JSON 解析器从 offset 1 开始而误判；这里先剔除。
         * - "<!doctype html"、"<html"、纯文本错误页（Cloudflare / Nginx /
         *   代理登录页）是最常见的"假装 JSON"响应。
         */
        internal fun looksLikeJsonResponse(body: String): Boolean {
            val stripped = if (body.isNotEmpty() && body[0] == '\uFEFF') body.substring(1) else body
            val prefix = stripped.trimStart().take(64).lowercase()
            if (prefix.isEmpty()) return false
            return prefix.startsWith("{") || prefix.startsWith("[")
        }

        fun formatHttpErrorMessage(code: Int, rawBody: String): String {
            val trimmedBody = if (rawBody.isNotEmpty() && rawBody[0] == '\uFEFF') rawBody.substring(1) else rawBody
            // 远端把错误页（HTML/纯文本）当成 body 返回时，给出可读的固定文案，
            // 避免直接把 <html>... 拼到错误提示里刷屏。
            if (!looksLikeJsonResponse(trimmedBody)) {
                if (code == 413) {
                    return "Request body too large (HTTP 413): a reverse proxy or gateway rejected this request (common with Nginx client_max_body_size). The engine will try compacting history and retrying."
                }
                val kind = when {
                    trimmedBody.trimStart().startsWith("<", ignoreCase = true) -> "Web page"
                    else -> "non-JSON text"
                }
                return "LLM request failed (HTTP $code): the remote returned $kind, possibly a reverse proxy login page, CDN block or wrong Base URL routing. Please check the Base URL and network."
            }
            val errorMsg = runCatching {
                val obj = Json.parseToJsonElement(trimmedBody) as? JsonObject
                val err = obj?.get("error") as? JsonObject
                err?.get("message")?.let { it as? JsonPrimitive }?.contentOrNull
            }.getOrNull()?.trim() ?: trimmedBody.take(300).trim()

            val lowerMsg = errorMsg.lowercase()
            return when {
                code == 413 ->
                    "Request body too large (HTTP 413): a reverse proxy or gateway rejected this request (common with Nginx client_max_body_size). The engine will try compacting history and retrying."
                code == 403 && (lowerMsg.contains("free quota") || lowerMsg.contains("quota exhausted") || lowerMsg.contains("free tier")) ->
                    "API free quota exhausted (HTTP 403): top up in the Model Provider console, remove the free tier limit, or switch to another available Model in TaiXu."
                code == 401 || lowerMsg.contains("invalid api key") || lowerMsg.contains("unauthorized") ->
                    "API Key invalid or unauthorized (HTTP 401): check and update this Provider's API Key in Model settings."
                // 402 与直述"余额/额度"的文案：不少厂商（DeepSeek、多数中转站）用 402 而非 429
                // 回报余额耗尽。原实现会把它并入泛化 4xx（IllegalStateException），既不重试也不给
                // 充值引导，用户侧表现为"每次发送都瞬间失败、且不知道原因"。
                code == 402 || lowerMsg.contains("insufficient balance") ||
                    lowerMsg.contains("余额") || lowerMsg.contains("额度已用尽") ->
                    "API balance/quota exhausted (HTTP $code): top up in the Model Provider console, or switch to another available Model in TaiXu.$errorMsg"
                code == 429 || lowerMsg.contains("rate limit") || lowerMsg.contains("insufficient_quota") || lowerMsg.contains("quota") ->
                    "API quota exhausted or rate limit exceeded (HTTP $code): $errorMsg"
                code == 404 ->
                    "Model name or API URL not found (HTTP 404): check that the Model name is spelled correctly."
                errorMsg.isNotBlank() ->
                    "LLM request failed (HTTP $code): $errorMsg"
                else ->
                    "LLM request failed (HTTP $code)"
            }
        }

        internal fun rateLimitException(code: Int, rawBody: String, retryAfter: String?): LlmRateLimitException {
            val message = formatHttpErrorMessage(code, rawBody)
            val lower = rawBody.lowercase()
            val quotaExhausted = code in setOf(401, 402, 403) || listOf(
                "insufficient_quota",
                "quota exceeded",
                "quota_exceeded",
                "quota_exhausted",
                "allocated quota",
                "quota exhausted",
                "resource_exhausted",
                "余额",
                "额度已用尽",
            ).any { it in lower }
            val retrySeconds = retryAfter?.trim()?.toLongOrNull()?.coerceIn(1L, 300L)
                ?: runCatching {
                    ZonedDateTime.parse(retryAfter?.trim().orEmpty(), DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toEpochSecond() - System.currentTimeMillis() / 1000L
                }.getOrNull()?.takeIf { it > 0 }?.coerceAtMost(300L)
            return LlmRateLimitException(message, retrySeconds, quotaExhausted, allowImmediateKeyRotation = true)
        }

        /** 5xx 上游临时故障（如 Cloudflare 524 origin timeout）：包装为可退避重试的 IOException。 */
        internal fun transientHttpException(code: Int, rawBody: String, retryAfter: String?): TransientHttpException {
            val message = formatHttpErrorMessage(code, rawBody)
            val retrySeconds = retryAfter?.trim()?.toLongOrNull()?.coerceIn(1L, 300L)
            return TransientHttpException(message, code, retrySeconds)
        }

        /**
         * 上下文超限识别（对齐 opencode session/retry 的 RETRYABLE 思路，但走压缩恢复而非重试）：
         * HTTP 413 一律视为可恢复的荷载超限（Nginx/中转 HTML 页往往不含 token 文案）；
         * 其余 4xx 命中 [CONTEXT_OVERFLOW_PATTERNS] 时返回 [LlmContextOverflowException]，
         * 否则仍是 [IllegalStateException]。
         * 匹配对 rawBody 原文做小写包含——各家 400 文案不同，宁滥勿缺：误报的代价只是
         * 多一次机械压缩尝试（有界），漏报则用户直接看到失败。
         */
        internal fun contextOverflowException(code: Int, rawBody: String): Exception =
            when {
                code == 413 -> LlmContextOverflowException(formatHttpErrorMessage(code, rawBody))
                isContextOverflowMessage(rawBody) -> LlmContextOverflowException(formatHttpErrorMessage(code, rawBody))
                isInvalidOutputTokensMessage(rawBody) -> LlmInvalidOutputTokensException(formatHttpErrorMessage(code, rawBody))
                else -> IllegalStateException(formatHttpErrorMessage(code, rawBody))
            }

        internal fun isInvalidOutputTokensMessage(rawBody: String): Boolean {
            val lower = rawBody.lowercase()
            val names = listOf("max_tokens", "max_output_tokens", "output tokens", "output_token")
            val invalid = listOf("invalid", "must be", "cannot", "should be", "greater than", "positive", "at least", "too large", "exceeds")
            return names.any { it in lower } && invalid.any { it in lower } &&
                !isContextOverflowMessage(rawBody)
        }

        internal fun isContextOverflowMessage(rawBody: String): Boolean {
            val lower = rawBody.lowercase()
            return CONTEXT_OVERFLOW_PATTERNS.any { it in lower }
        }

        private val CONTEXT_OVERFLOW_PATTERNS = listOf(
            // OpenAI 家族："This model's maximum context length is ... tokens"
            "maximum context length",
            "context length",
            "context_length",
            // Anthropic："prompt is too long: N tokens > M maximum"
            "prompt is too long",
            "exceed context limit",
            "context window",
            // Gemini："input token count ... exceeds the maximum number of tokens allowed"
            "exceeds the maximum number of tokens",
            "input token count", "prompt token count",
            "too many input tokens",
            // 通用
            "reduce the length",
            "too many tokens",
            "input is too long",
            "context token limit",
            "request entity too large",
            "payload too large",
            "上下文超限",
            "超出上下文",
            "上下文长度",
        )

        internal const val READ_TIMEOUT_MS = 5 * 60 * 1000L
        internal val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** 工具 JSON Schema，与 ToolExecutor 的参数契约一一对应。 */
        val TOOLS: List<ApiToolDefinition> = listOf(
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "build_script",
                    description = "Manage Workshop Build scripts and attach them to projects. When old and new dependencies are incompatible, first inspect the project's Gradle/Flutter configuration, then create a script and bind it to the current project. Script interface: argument 1 is the project directory; for Android argument 2 is the Gradle task; for Flutter argument 2 is the full build arguments. Supports list/get/create/update/delete/bind/unbind.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"action":{"type":"string","enum":["list","get","create","update","delete","bind","unbind"]},"id":{"type":"string","description":"Script ID; required for get/update/delete/bind"},"name":{"type":"string","description":"Script name"},"description":{"type":"string","description":"Applicable dependency versions and purpose"},"project_type":{"type":"string","enum":["android","flutter"]},"content":{"type":"string","description":"Full POSIX shell script, max 200 KB"},"project":{"type":"string","description":"Project name; defaults to the current Workspace if omitted"}},"required":["action"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "history_search",
                    description = "Search old messages in the current Session's full history by keyword or structured filters (tool name, role, error status, time window); provide at least one of query or a structured filter. The index in results is the 0-based message index of the active branch, includes tool messages, and can be passed directly to history_read; message_id is more stable. Read-only; does not modify history.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"query":{"type":"string","description":"Optional keyword, file name, error message or constraint; provide at least one of this or a structured filter"},"tool_name":{"type":"string","description":"Filter by tool/service/action name, e.g. base, read, browser, show-view"},"role":{"type":"string","enum":["user","assistant","tool","tool_call","tool_result","event"],"description":"Filter by message role type"},"only_errors":{"type":"boolean","description":"Return only failed tool calls or tool results"},"since_ms":{"type":"integer","minimum":0,"description":"Start timestamp (ms, inclusive)"},"until_ms":{"type":"integer","minimum":0,"description":"End timestamp (ms, inclusive)"},"limit":{"type":"integer","minimum":1,"maximum":20,"description":"Max number of hits to return, default 8"}}}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "history_read",
                    description = "Read, page by page, the original history of the current Session's active branch along with linked tool calls/results. Provide at least one of message_id or 0-based index; if both are given, message_id takes precedence. offset/limit are UTF-16 character counts (not line numbers) of the linked text including id/tags; default offset=0, limit=8000, max 16000. Use the returned message_id and next_offset to keep reading until truncated=false. For reference only; does not replay operations. Read-only.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"message_id":{"type":"string","description":"Message ID returned by history_search or the previous page; provide at least one of this or index"},"index":{"type":"integer","minimum":0,"description":"0-based message index of the active branch; provide at least one of this or message_id"},"offset":{"type":"integer","minimum":0,"description":"UTF-16 character offset, default 0; use next_offset to continue reading"},"limit":{"type":"integer","minimum":1,"maximum":16000,"description":"UTF-16 character page size, default 8000"}}}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "read",
                    description = "Read a UTF-8 file (max 1MB); the path is relative or a /workspace/ path. Use offset (1-based) and limit for paging, or selector (conflicts extracts Git merge conflict blocks, raw gives the original text, or multiple ranges like 10-25,180-210 / 50+30). By default each line carries a Hashline anchor n:h|text (hash=fnv1a16) for edit ops to reference; anchors=false turns it off. Historical artifacts can carry expected_sha256 to verify the version; missing/changed/unverifiable fails explicitly and the original operation is not replayed automatically. Optional query performs a case-sensitive literal text search over a file or directory, returning relative paths and line numbers; max_results defaults to 50, max 100. Search has depth/file/byte/time limits and skips symlinks, binaries and common build/dependency directories; it cannot be combined with offset/limit/selector/expected_sha256. If unsupported remotely, use base/grep in the current environment instead.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"path":{"type":"string","description":"File path; can also be a directory when searching"},"offset":{"type":"integer","description":"Starting line number (1-based), optional"},"limit":{"type":"integer","description":"Max number of lines to read, optional"},"selector":{"type":"string","description":"Optional line selector: conflicts (extract all Git conflict blocks with anchors), raw (original text without prefix), or multiple ranges like 10-25,180-210 / 50+30; do not combine with offset/limit/query"},"anchors":{"type":"boolean","description":"Whether to output Hashline line anchors, default true"},"expected_sha256":{"type":"string","description":"64-char lowercase SHA-256 of a historical artifact; verifies the version before and after reading, current execution environment only"},"query":{"type":"string","description":"Optional, 1–256 character single-line literal text; regex or shell is not interpreted"},"max_results":{"type":"integer","minimum":1,"maximum":100,"description":"Search only, default 50"}},"required":["path"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "write",
                    description = "Create a file or completely overwrite its content; parent directories are created automatically. Use only for new files or full rewrites; to change part of a file, use edit instead.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"path":{"type":"string"},"content":{"type":"string"},"lifecycle":{"type":"string","enum":["permanent","temp","cache"],"description":"Optional lifecycle tag; use temp for temporary scripts/intermediate artifacts, cache for rebuildable caches; inferred automatically if omitted"},"purpose":{"type":"string","description":"Optional short purpose note, used as a reference for later Workspace cleanup"}},"required":["path","content"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "edit",
                    description = "Modify a file. First read to get n:h| line anchors, then use ops (replace/insert_after/delete) to edit by anchor, without restating old text; stale anchors fail and require a fresh read. legacy oldText/newText is off by default (can be enabled in Settings) and must match uniquely when enabled. ops and oldText/newText are mutually exclusive.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"path":{"type":"string"},"oldText":{"type":"string","description":"legacy: old text that must match the original uniquely"},"newText":{"type":"string","description":"legacy: new replacement text"},"ops":{"type":"array","description":"List of hashline operations, mutually exclusive with oldText/newText","minItems":1,"maxItems":64,"items":{"type":"object","properties":{"op":{"type":"string","enum":["replace","insert_after","delete"]},"start":{"type":"string","description":"Start anchor n:h"},"end":{"type":"string","description":"End anchor (inclusive), default=start"},"after":{"type":"string","description":"insert_after anchor; use 0:00 for the start of the file"},"content":{"type":"string","description":"New text for replace/insert_after, without the n:h| prefix"}},"required":["op"]}}},"required":["path"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "base",
                    description = "Run a foreground shell command in the current Linux execution environment (local Sandbox or remote SSH) and return exit code/stdout/stderr. Use it to install software, run scripts, check status and run Builds. The default timeout is configured by the user in Agent Settings; use timeout_seconds to set 1-900 seconds for a single call. Do not use nohup or & for long-running services; use the process Tool instead.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"command":{"type":"string","description":"Shell command to run"},"cwd":{"type":"string","description":"Working directory; defaults to the Workspace when one is linked, otherwise /root"},"timeout_seconds":{"type":"integer","minimum":1,"maximum":900,"description":"Optional per-call timeout in seconds; the user's default is used if omitted"}},"required":["command"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "process",
                    description = "Manage PRoot background processes that must keep running across Tool calls. The start command must run in foreground mode, with its lifecycle managed by TaiXu; do not use nohup, & or daemonize it yourself. Use status/logs/list/stop to query and stop.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"action":{"type":"string","enum":["start","status","logs","list","stop"]},"id":{"type":"string","pattern":"^[a-z0-9][a-z0-9._-]{0,63}$","description":"Stable process identifier; not needed for list"},"command":{"type":"string","description":"Required for start; must keep running in foreground mode"},"cwd":{"type":"string","description":"Working directory for start"},"tail_lines":{"type":"integer","minimum":1,"maximum":500,"description":"Number of trailing lines returned by logs, default 120"}},"required":["action"]}""",
                    ).jsonObject,
                ),
            ),
            HostCapabilityDirectory.directHostTool(),
            RemoteContentTools.DOWNLOAD,
            RemoteContentTools.SEARCH_WEB,
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "memory",
                    description = "Long-term semantic and factual memory management: persist the user's long-term preferences (user/preference), feedback corrections (feedback/rule), non-code project background (project/project_info) and external references (reference/fact). Never store large code snippets, raw error stack traces or volatile line numbers (use scratchpad for temporary drafts). Supported action: save, query, list, delete, verify. scope: global, project, session. The same subjectKey is deduplicated and its revision upgraded; entries past expiresAt are not recalled; on save, mark the source at the start of value (e.g. [User] or [Inferred]).",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"action":{"type":"string","enum":["save","query","list","delete","verify"],"description":"Action; verify refreshes freshness"},"key":{"type":"string","description":"Memory key name"},"value":{"type":"string","description":"Memory content (required for save); concise, single topic, no long code blocks or stack traces; start with the source, e.g. [User] or [Inferred]"},"query":{"type":"string","description":"Search keywords for the query action"},"id":{"type":"string","description":"Optional memory ID for delete/verify"},"include_expired":{"type":"boolean","description":"Whether query/list include expired memories"},"kind":{"type":"string","enum":["user","feedback","project","reference","preference","rule","fact","project_info"],"description":"Memory category: user (user role/preferences)/feedback (corrections and working style)/project (project context)/reference (external pointers)"},"scope":{"type":"string","enum":["global","project","session"],"description":"Memory scope"},"subjectKey":{"type":"string","description":"Topic dedup key (e.g. project.package_manager); equals key if omitted"},"pinned":{"type":"boolean","description":"Whether to pin to the system prefix (default false)"},"expiresAt":{"type":"integer","description":"Expiry timestamp in milliseconds; omit for never expires"},"volatility":{"type":"string","enum":["reference","project","user"],"description":"Freshness tier; inferred from kind if omitted"}},"required":["action"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "plan",
                    description = "Structured multi-step Task planning: break long Tasks into sub-steps and keep tracking progress. When a Task is expected to need 3+ Tool calls, has several interdependent stages, needs branching investigation after failures, or will modify multiple files/system state, call replace_active in the first round of Tool calls to create the plan, and advance after each step; do not create a plan for simple one- or two-step Tasks. See the workflow rule block for detailed rules (use load_rule to fetch it if not injected). Supported action: replace_active, get_active, advance, clear_active.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"action":{"type":"string","enum":["replace_active","get_active","advance","clear_active"],"description":"Plan action"},"goal":{"type":"string","description":"Overall Task goal"},"steps":{"type":"array","description":"List of plan steps (each step has id, title, status: pending|in_progress|completed|failed)","items":{"type":"object","properties":{"id":{"type":"string"},"title":{"type":"string"},"status":{"type":"string"}},"required":["id","title","status"]}},"status":{"type":"string","enum":["active","completed","cancelled"],"description":"Optional: overall plan lifecycle status (active/completed/cancelled only; write step progress in steps[].status)"}},"required":["action"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "scratchpad",
                    description = "Task/Session-local working scratchpad: temporarily record debugging hypotheses, analysis drafts, current sub-goals and Blockers. Supported action: save, get, list, delete, clear.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"action":{"type":"string","enum":["save","get","list","delete","clear"],"description":"Scratchpad action"},"key":{"type":"string","description":"Scratchpad key name"},"value":{"type":"string","description":"Scratchpad content (required for save)"}},"required":["action"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "invoke_subagent",
                    description = "Resolve roles from the local index by engineering department and short professional keywords, and dispatch isolated sub-Agents in parallel. When the user enumerates multiple independent subtasks, submit them all in the subagents array of a single call; dispatching one by one is forbidden; results keep array order. writePaths=[] means read-only parallel, exact paths mean a local write lease, and [\\\"*\\\"] means exclusive write to the whole Workspace. Write leases are a hard gate for write/edit/download: subtasks with writePaths=[] calling these Tools are blocked outright, and out-of-bounds paths are blocked too; suspected shell writes (redirection/sed -i/mv/rm, etc.) in read-only tasks are also blocked. Under a local write lease, shell writes via base/process still cannot have their paths verified statically and only get an after-the-fact warning; write leases are also coordinated only within a single call. When a subtask needs an approval-type action (background Lanes cannot pause for approval), it is handed back as a to-do and you must re-initiate it in the main Session. The candidate catalog never enters the main conversation. Every subtask in the summary carries a task_id; resubmitting an unfinished subtask's task_id together with new instructions (task_id field) continues it in the same sub-Session instead of starting from scratch.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"background":{"type":"boolean"},"subagents":{"type":"array","description":"Complete list of independent subtasks submitted at once; when the user enumerates N items, all N must be included","minItems":1,"maxItems":6,"items":{"type":"object","properties":{"taskName":{"type":"string","description":"Short subtask name"},"department":{"type":"string","enum":["engineering","design","product","project-management","testing","security","game-development","spatial-computing","specialized"],"description":"Choose the engineering department first; matching is strictly limited to that department"},"agentQuery":{"type":"string","minLength":2,"maxLength":80,"description":"2-5 short English professional keywords, e.g. frontend react, mobile android, test automation; do not copy the whole task"},"role":{"type":"string","description":"Optional: exact override for known profile id/name only (compatibility); takes priority over index matching when present"},"prompt":{"type":"string","description":"Detailed task instructions and deliverable requirements; when task_id is set, these are the continuation instructions for this round"},"writePaths":{"type":"array","description":"Required. Use an empty array [] for pure research/analysis; list exact relative paths when modifying files; use [\"*\"] only for exclusive write to the whole Workspace","items":{"type":"string"}},"model":{"type":"string","description":"Optional: ID/name of a saved Model profile, or a specific model name configured in a profile; takes priority over the role's default Model. Pass inherit to force inheriting the parent Session's Model; if omitted, the role's default Model is used, or the parent Session's if the role has none"},"task_id":{"type":"string","description":"Optional: when continuing an existing subtask, enter the task_id from the last summary (copied verbatim); this run continues on that sub-Session's existing context, and role/department/agentQuery are ignored"}},"required":["prompt","writePaths"],"anyOf":[{"required":["department","agentQuery"]},{"required":["role"]},{"required":["task_id"]}]}}},"required":["subagents"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "invoke_dual_agent",
                    description = "Runs complex multi-step Tasks with physically isolated Planner/Executor dual Agents. The Planner only plans and verifies; the Executor uses Tools in parallel following DAG dependencies. Suited to Tasks that need multi-stage implementation and verification.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"prompt":{"type":"string","description":"The complete Task and acceptance criteria for the dual Agents"},"planner_model":{"type":"string","description":"Optional: saved Model profile ID/name for the Planner, or a specific model name configured in a profile; inherits the current Session if omitted"},"executor_model":{"type":"string","description":"Optional: saved Model profile ID/name for the Executor, or a specific model name configured in a profile; inherits the current Session if omitted"},"max_steps":{"type":"integer","minimum":1,"maximum":30,"description":"Max planning rounds, default 10"}},"required":["prompt"]}""",
                    ).jsonObject,
                ),
            ),
            A2uiSurfaceContract.TOOL_DEFINITION,
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "load_skill",
                    description = "Loads a Skill's full instructions or sub-resources on demand. The \"Available Skills\" catalog at the end of the system prompt lists only names and use cases; " +
                        "when the user's request matches a Skill's description, first use this Tool to load its full guidance and resource paths, then follow the instructions." +
                        "When path is given, reads an attached file by its relative path inside the Skill directory (e.g. references/spec.md, scripts/run.sh); " +
                        "when path is omitted, reads the root SKILL.md body (YAML frontmatter stripped). Skills the user has already @mentioned take effect automatically and need not be loaded again. Read-only.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"name":{"type":"string","description":"Skill name or trigger command (without the / prefix); must match the catalog listing"},"path":{"type":"string","description":"Optional: relative resource path inside the Skill directory (e.g. references/foo.md or scripts/bar.sh); reads the root SKILL.md body if omitted"}},"required":["name"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "load_rule",
                    description = "Loads a detailed rule block of the system prompt on demand (including image-delivery / browser-reverse). Call it when the current Task needs a rule block that was not injected into the system prompt; read-only, no side effects.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"rule":{"type":"string","enum":[${top.wkbin.taixu.harness.prompt.PromptRouter.RuleBlock.entries.joinToString(",") { "\"${it.loadName}\"" }}],"description":"Name of the rule block to load"}},"required":["rule"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "ask_user",
                    description = "Asks the user structured questions (multiple choice or free input) at key decision points. Use it when several reasonable approaches are hard to choose between on your own, or when missing key information would significantly affect the result; do not use it to confirm obvious steps, and do not call it so often that it interrupts the user. Waits at most 60 seconds; if there is no reply, the recommended answer is used automatically. Put the recommended option first and mark it recommended=true; give free-input questions a default_answer.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"questions":{"type":"array","minItems":1,"maxItems":4,"items":{"type":"object","properties":{"question":{"type":"string","description":"Question text, specific and directly answerable"},"default_answer":{"type":"string","description":"Recommended answer for a free-input question, used if there is no reply within 60 seconds"},"header":{"type":"string","description":"Short label (≤12 chars), used for card grouping"},"options":{"type":"array","minItems":0,"maxItems":6,"items":{"type":"object","properties":{"label":{"type":"string","description":"Short option text"},"description":{"type":"string","description":"Extra option description, optional"},"recommended":{"type":"boolean","description":"Whether this is the recommended answer; preferred on timeout"}},"required":["label"]},"description":"Candidate options; omitted or empty means a free-text question"},"allow_custom":{"type":"boolean","description":"Whether to allow custom user input besides the options; defaults to true when options are given"}},"required":["question"]}}},"required":["questions"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "compress",
                    description = "Compresses older Session history into a structured summary to free context space; the folded original text can still be read back on demand via history_read. Only call this when the user explicitly asks to compress context / save space; do not decide to use it on your own.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"mode":{"type":"string","enum":["before","after"],"description":"before=compress all history before the anchor turn, keeping the anchor turn and after; after=compress all completed history except the turn currently in progress"},"anchor":{"type":"string","description":"A verbatim, unique text excerpt from a user message (at least 8 characters) used to locate the compression boundary; rejected if it matches multiple messages"}},"required":["mode","anchor"]}""",
                    ).jsonObject,
                ),
            ),
            ApiToolDefinition(
                function = ApiFunctionDefinition(
                    name = "use_capability",
                    description = "Unified proxy entry for MCP services and built-in Host capability domains (server=\"host\", including low-frequency capabilities such as settings and package/app management). action=list lists capability domains (does not start processes; pass query to search across cached capability domains by keyword/+required term/select:); action=inspect + server shows the Tool list and parameters (pass query to filter large services by keyword); action=call + server + tool + arguments executes (unconnected MCP services are started automatically); action=decline + server + tool means giving up that capability; action=script + code writes JS to call capabilities in batches/loops/conditionals (each inner call is validated, approved and logged as usual). The script stops when it hits a call pending approval; after approval only that call is executed, so continue the remaining work based on the result and do not replay operations already completed.",
                    parameters = Json.parseToJsonElement(
                        """{"type":"object","properties":{"action":{"type":"string","enum":["list","inspect","call","decline","script"],"description":"list=list or search capability domains; inspect=view a capability domain's Tool list; call=call a Tool; decline=give up a capability; script=run a JS script to call capabilities in batches/loops"},"server":{"type":"string","description":"Capability domain id (omit for list; required for inspect/call/decline)"},"tool":{"type":"string","description":"Target Tool name (required for call/decline; omit for inspect to list the domain's Tools)"},"query":{"type":"string","description":"Optional search terms for list or inspect (supports +required terms and select:toolA,toolB)"},"max_results":{"type":"integer","minimum":1,"maximum":50,"description":"Max results returned by query search, default 12"},"arguments":{"type":"object","description":"Arguments object passed to the target Tool for call, matching the parameter schema from inspect"},"code":{"type":"string","description":"JS script, required for script; the global capability.call(server, tool, args) returns {ok, output}; note top-level return is not supported (syntax error in program mode); the completion value of the last expression is the script's return value (string or object)"},"timeout_seconds":{"type":"integer","minimum":1,"maximum":300,"description":"Overall timeout for script, default 60 seconds"}},"required":["action"]}""",
                    ).jsonObject,
                ),
            ),
        )

        /** 静态基础工具 + 会话内 @ 挂载的 MCP 工具；挂载集合由调用方保持稳定排序。 */
        fun buildDynamicTools(model: ModelConfig): List<ApiToolDefinition> =
            (if (model.virtualScreenEnabled) TOOLS else TOOLS.map { if (it.function.name == "host") HostCapabilityDirectory.directHostTool(false) else it })
                .let { base -> if (model.dynamicMcpTools.isEmpty()) base else base + model.dynamicMcpTools.map { it.toApiToolDefinition() } }

        /**
         * 把工具定义转成给模型看的 JSON 文本描述（JSON_TEXT 工具调用模式使用）。
         * 每个工具一行 JSON，格式与 OpenAI function calling 一致，模型按 name/parameters 输出调用。
         */
        fun buildToolsTextDescription(tools: List<ApiToolDefinition>): String {
            if (tools.isEmpty()) return "(no Tools available)"
            return tools.joinToString("\n") { tool ->
                val fn = tool.function
                buildString {
                    append("- ").append(fn.name).append(": ").append(fn.description)
                    append("\n  Parameters JSON Schema: ").append(fn.parameters.toString())
                }
            }
        }

        /** 从模型回复内容中提取代码块之外的 <think>...</think> 标签内容并与正文分离。 */
        fun extractThinkTags(content: String?, explicitReasoning: String?): Pair<String?, String?> =
            extractThinkTagsOutsideCode(content, explicitReasoning)

        /** 剥离代码块之外的 <think>...</think> 标签残余，保留代码块/行内反引号内的字面量。 */
        fun stripThinkTags(content: String?): String? = stripThinkTagsOutsideCode(content)
    }
}
