package top.wkbin.taixu.harness

import android.content.Context
import android.os.SystemClock
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.database.HarnessSessionEntity
import top.wkbin.taixu.core.datastore.TwinPhonePreferences
import top.wkbin.taixu.harness.bot.TaskBudgetContext
import top.wkbin.taixu.harness.compaction.CompactionManager
import top.wkbin.taixu.harness.diagnostics.ContextGovernanceTrace
import top.wkbin.taixu.harness.diagnostics.RequestDiagnosticsStore
import top.wkbin.taixu.harness.effects.RetryPolicy
import top.wkbin.taixu.harness.events.AgentEventLogger
import top.wkbin.taixu.harness.metrics.RunMetrics
import top.wkbin.taixu.harness.operation.OperationCoordinator
import top.wkbin.taixu.harness.projection.SessionMessageProjector
import top.wkbin.taixu.harness.projection.SessionStateMirrors
import top.wkbin.taixu.harness.routing.ModelFailoverTracker
import top.wkbin.taixu.harness.session.ApiContextAssembler
import top.wkbin.taixu.harness.session.ProviderActivityContext
import top.wkbin.taixu.harness.session.SessionTreeStore

/** 模型能力选择、流式请求重试及助手回复持久化；不持有会话调度状态。 */
class HarnessProviderRunner(
    private val providerClient: ProviderClient,
    private val requestDiagnostics: RequestDiagnosticsStore,
    private val messageStore: SessionTreeStore,
    private val operationCoordinator: OperationCoordinator,
    private val stateMirrors: SessionStateMirrors,
    private val messageProjector: SessionMessageProjector,
    private val toolMountResolver: McpToolMountResolver,
    private val agentEventLogger: AgentEventLogger,
    private val contextAssembler: ApiContextAssembler,
    private val compactionManager: CompactionManager,
    private val context: Context,
    private val failoverTracker: ModelFailoverTracker = ModelFailoverTracker(), private val twinPhonePreferences: TwinPhonePreferences? = null,
) {
    suspend fun clearDiagnostics(sessionId: String) = requestDiagnostics.removeSessionDurably(sessionId)

    /** 解析本轮有效模型：挂载用户 @ 过的 MCP 服务，并同步虚拟屏开关。 */
    suspend fun resolveEffectiveModel(sessId: String, model: ModelConfig): ModelConfig {
        val base = twinPhonePreferences?.let { model.copy(virtualScreenEnabled = it.isVirtualDisplayEnabled()) } ?: model
        return toolMountResolver.resolve(sessId, messageProjector.messagesFlow(sessId).value, base)
    }

    /** 流式调用 + 限流/网络退避重试。恢复不了的失败以 Failed 终态返回；取消与超过重试上限的原样抛出 */
    suspend fun callProviderWithRetry(
        sessId: String,
        model: ModelConfig,
        sessionEntity: HarnessSessionEntity?,
        sessionWorkspace: String,
        operationId: String,
        assistantId: String,
        assistantAt: Long,
        round: Int,
        startedAt: Long,
        retryPolicy: RetryPolicy,
        metrics: RunMetrics,
    ): TurnProviderOutcome {
        val streamText = StreamBuffer()
        val streamReasoning = StreamBuffer(maxChars = ProviderClient.MAX_STREAM_REASONING_CHARS)
        var streamed: ChatResult? = null
        // 干净快照基线：每次网络重发前彻底清空本轮缓冲区并删除流式气泡，
        // 避免半截字符/残缺 JSON 拼接到下一次重试的增量之后污染上下文。
        fun resetStreamBaseline() {
            streamText.clear(); streamReasoning.clear(); messageProjector.remove(sessId, assistantId)
        }
        suspend fun settleFailedStream() {
            stateMirrors.setThinkingLive(sessId, false); stateMirrors.setToolProgress(sessId, null)
            if (streamText.length > 0) {
                persistAssistant(
                    sessId, assistantId, assistantAt, streamText.toString(),
                    streamReasoning.toString().ifBlank { null },
                    totalMs = System.currentTimeMillis() - startedAt, operationId = operationId, round = round,
                )
            } else {
                messageProjector.remove(sessId, assistantId)
            }
        }

        val failover = ProviderFailoverSession(model, failoverTracker)
        var requestModel = model
        var outputBudgetReduced = false
        var outputLimitRecoveries = 0
        var netRetry = 0; var emptyRetry = 0
        val governance = ContextGovernanceTrace()
        suspend fun assembleFor(requestModel: ModelConfig) = withContext(TaskBudgetContext(sessId)) { contextAssembler.assemble(
            sessId = sessId, model = requestModel, workspacePath = sessionWorkspace,
            projectTypeOverride = sessionEntity?.projectType.orEmpty(),
            thinkingMode = stateMirrors.requestThinkingMode(sessId),
            sessionRunMode = sessionEntity?.runMode, trace = governance,
        ) }
        var requestMessages = assembleFor(model)
        var imageStripped = false
        var overflowRecovered = false
        var toolSchemaTokens = estimateModelToolSchemaTokens(model)
        val estimatedRequestTokens = estimateRetryRequestTokens(requestMessages) + toolSchemaTokens
        var maxNetworkRetries = maxNetworkRetriesFor(estimatedRequestTokens, retryPolicy.maxRetries)
        var maxAttempts = maxNetworkRetries + 1
        if (maxNetworkRetries < retryPolicy.maxRetries) {
            agentEventLogger.log(sessId, "LargeContextRetryPolicy", "Estimated input about $estimatedRequestTokens tokens, reaching the large-request threshold of $LARGE_REQUEST_TOKEN_THRESHOLD tokens; base network retry budget $maxNetworkRetries, actual budget depends on the failure type")
        }
        suspend fun switchFallbackOrFalse(cause: Throwable): Boolean {
            val next = failover.advanceOrNull(sessId, cause, stateMirrors, agentEventLogger) ?: return false
            resetStreamBaseline(); requestModel = next
            outputBudgetReduced = false; outputLimitRecoveries = 0; netRetry = 0; emptyRetry = 0
            imageStripped = false; overflowRecovered = false
            requestMessages = assembleFor(next)
            toolSchemaTokens = estimateModelToolSchemaTokens(next)
            maxNetworkRetries = maxNetworkRetriesFor(estimateRetryRequestTokens(requestMessages) + toolSchemaTokens, retryPolicy.maxRetries)
            maxAttempts = maxNetworkRetries + 1
            return true
        }
        var requestAttempt = 0
        while (streamed == null) {
            try {
                agentEventLogger.logModelAttempt(sessId, requestModel, requestMessages.size, netRetry + 1, maxAttempts)
                stateMirrors.setStatus(sessId, "Waiting for the model's first response (${netRetry + 1}/$maxAttempts)")
                operationCoordinator.providerIntent(
                    operationId = operationId,
                    effectId = assistantId,
                    round = round,
                    attempt = netRetry + 1,
                    maxAttempts = maxAttempts,
                )
                streamed = withContext(ProviderActivityContext(stateMirrors.providerActivity, sessId)) {
                    providerClient.chatStream(
                        requestModel,
                        requestMessages,
                        onRequest = { protocol, body, bytes, secrets ->
                            requestDiagnostics.record(sessId, operationId, round, ++requestAttempt, protocol, body, bytes, secrets, governance.report(bytes))
                            stateMirrors.providerActivity.begin(sessId, operationId, requestAttempt)
                        },
                        onReasoning = { chunk ->
                            withinStreamHandling {
                                if (chunk.isNotEmpty()) stateMirrors.recordModelOutput(sessId, "thinking")
                                streamReasoning.append(chunk)
                                stateMirrors.setThinkingLive(sessId, true)
                                stateMirrors.recordThinkingObserved(sessId)
                                streamReasoning.publishIfDue(now(), ProviderClient.STREAM_PUBLISH_INTERVAL_MS)?.let {
                                    messageProjector.streamReasoning(sessId, assistantId, assistantAt, it)
                                }
                            }
                        },
                        onToolProgress = { progress ->
                            withinStreamHandling {
                                stateMirrors.recordModelOutput(sessId, "tool_arguments")
                                stateMirrors.setThinkingLive(sessId, false)
                                stateMirrors.setStatus(sessId, progress.statusText())
                                stateMirrors.setToolProgress(sessId, progress)
                            }
                        },
                        sessionKey = sessId,
                    ) { chunk ->
                        withinStreamHandling {
                            if (chunk.isNotEmpty()) stateMirrors.recordModelOutput(sessId)
                            stateMirrors.setStatus(sessId, "Replying")
                            streamText.append(chunk)
                            streamText.publishSnapshotIfDue(now(), ProviderClient.STREAM_PUBLISH_INTERVAL_MS)?.let {
                                messageProjector.streamText(sessId, assistantId, assistantAt, it)
                            }
                        }
                    }
                }
                withinStreamHandling {
                    if (streamReasoning.length > 0) {
                        messageProjector.streamReasoning(sessId, assistantId, assistantAt, streamReasoning.toString())
                    }
                    if (streamText.length > 0) {
                        messageProjector.streamText(sessId, assistantId, assistantAt, streamText.snapshot())
                    }
                }
            } catch (cancellation: CancellationException) {
                persistCancelledPartial(sessId, assistantId, assistantAt, streamText, streamReasoning, startedAt, operationId, round)
                withContext(NonCancellable) {
                    agentEventLogger.log(sessId, "Cancelled", "User cancelled execution; keeping ${streamText.length} characters already generated")
                }
                throw cancellation
            } catch (handling: StreamChunkHandlingException) {
                // 本地流式处理异常：原样终止，严禁当作网络故障重发（否则重复文字/半截 JSON 会污染上下文）。
                stateMirrors.setThinkingLive(sessId, false)
                agentEventLogger.log(
                    sessId,
                    "StreamChunkHandling",
                    "Streaming delta handling failed (local exception, network resend not allowed): ${handling.message}",
                    handling,
                )
                if (streamText.length > 0) {
                    persistAssistant(
                        sessId,
                        assistantId,
                        assistantAt,
                        streamText.toString(),
                        streamReasoning.toString().ifBlank { null },
                        totalMs = System.currentTimeMillis() - startedAt,
                        operationId = operationId,
                        round = round,
                    )
                } else {
                    messageProjector.remove(sessId, assistantId)
                }
                return TurnProviderOutcome.Failed(
                    "Streaming response handling failed (local exception, not retried automatically): ${friendly(handling.cause ?: handling)}",
                )
            } catch (rateLimit: LlmRateLimitException) {
                stateMirrors.providerActivity.retry(sessId, "rate_limit")
                currentCoroutineContext().ensureActive()
                if (rateLimit.quotaExhausted) {
                    if (switchFallbackOrFalse(rateLimit)) continue
                    stateMirrors.setThinkingLive(sessId, false)
                    agentEventLogger.log(sessId, "QuotaExhausted", rateLimit.message.orEmpty(), rateLimit)
                    messageProjector.remove(sessId, assistantId)
                    val detail = rateLimit.message?.takeIf { it.isNotBlank() }?.let { "\n\n$it" }.orEmpty()
                    return TurnProviderOutcome.Failed("Model provider quota exhausted; cannot continue. Please top up, switch to an available model, or update the API Key.$detail")
                }
                netRetry++
                if (netRetry > maxNetworkRetries) {
                    if (switchFallbackOrFalse(rateLimit)) continue
                    agentEventLogger.log(sessId, "RateLimitRetry", "Rate limited, retried ${netRetry - 1} times, retry limit for this run is $maxNetworkRetries, stopping retries", rateLimit)
                    settleFailedStream()
                    throw rateLimit
                }
                metrics.streamRetry()
                stateMirrors.setThinkingLive(sessId, false)
                val waitSeconds = rateLimit.retryAfterSeconds ?: (netRetry * RETRY_BACKOFF_SEC).coerceAtMost(60L)
                stateMirrors.setStatus(sessId, "Request limited, retrying automatically in ${waitSeconds} seconds ($netRetry/$maxNetworkRetries)")
                agentEventLogger.log(sessId, "RateLimitRetry", "Rate-limit backoff ${waitSeconds}s, retry $netRetry/$maxNetworkRetries", rateLimit)
                resetStreamBaseline()
                for (remaining in waitSeconds downTo 1L) {
                    currentCoroutineContext().ensureActive()
                    stateMirrors.setStatus(sessId, "Request limited, retrying automatically in ${remaining} seconds ($netRetry/$maxNetworkRetries)")
                    delay(1000L.milliseconds)
                }
            } catch (outputLimit: LlmOutputLimitException) {
                currentCoroutineContext().ensureActive()
                stateMirrors.setThinkingLive(sessId, false)
                val recovered = if (outputLimitRecoveries < OUTPUT_LIMIT_MAX_RECOVERIES && !outputBudgetReduced) {
                    outputLimitRecoveries++
                    stateMirrors.providerActivity.retry(sessId, "output_limit")
                    stateMirrors.setStatus(sessId, "Output hit the limit, adjusting budget and retrying")
                    recoverFromOutputLimit(sessId, requestModel, requestMessages, toolSchemaTokens,
                        compactionManager, agentEventLogger)
                } else null
                if (recovered != null) {
                    requestModel = recovered
                    agentEventLogger.log(sessId, "OutputLimitRecovery",
                        "Output truncated, regenerating with ${recovered.maxTokens} tokens reserved", outputLimit)
                    metrics.streamRetry()
                    resetStreamBaseline()
                    requestMessages = assembleFor(requestModel)
                        .map { if (imageStripped) it.copy(imageUrls = emptyList()) else it }
                    continue
                }
                if (switchFallbackOrFalse(outputLimit)) continue
                settleFailedStream()
                return TurnProviderOutcome.Failed("Model output hit the token limit and is still incomplete after automatic recovery. Increase the output budget or split the task and retry")
            } catch (invalidOutputTokens: LlmInvalidOutputTokensException) {
                stateMirrors.providerActivity.retry(sessId, "invalid_output_tokens")
                currentCoroutineContext().ensureActive()
                if (outputBudgetReduced) {
                    if (switchFallbackOrFalse(invalidOutputTokens)) continue
                    throw invalidOutputTokens
                }
                outputBudgetReduced = true
                val current = ContextWindowPolicy.normalizeOutputTokens(requestModel.maxTokens, 8_192)
                val reduced = (current / 2).coerceAtLeast(1)
                requestModel = requestModel.copy(maxTokens = reduced)
                agentEventLogger.log(
                    sessId,
                    "OutputBudgetReduction",
                    "Provider rejected the output budget, strictly reduced to $reduced and retrying",
                    invalidOutputTokens,
                )
                resetStreamBaseline()
            } catch (contextOverflow: LlmContextOverflowException) {
                stateMirrors.providerActivity.retry(sessId, "context_overflow")
                currentCoroutineContext().ensureActive()
                stateMirrors.setThinkingLive(sessId, false)
                // 必须位于 IOException 之前：LlmContextOverflowException 本身继承 IOException。
                // 若先进入通用网络重试分支，413 / context_length_exceeded 只会原样重发，
                // 永远到不了 overflow -> compact -> replay 的自愈闭环。
                if (!overflowRecovered) {
                    overflowRecovered = true
                    stateMirrors.setStatus(sessId, "Context limit exceeded, emergency-compacting history and retrying")
                    agentEventLogger.log(
                        sessId,
                        "ContextOverflowRecovery",
                        "Context overflow detected, running emergency compaction: ${contextOverflow.message}",
                        contextOverflow,
                    )
                    val recovered = recoverFromContextOverflow(sessId, requestModel, compactionManager, agentEventLogger)
                    if (recovered != null) {
                        agentEventLogger.log(
                            sessId,
                            "ContextOverflowRecovery",
                            "Emergency compaction done: folded ${recovered.first} messages, kept ${recovered.second}, reassembling request and retrying",
                        )
                        resetStreamBaseline()
                        requestMessages = assembleFor(requestModel)
                        continue
                    }
                }
                val pendingImages = requestMessages.sumOf { it.imageUrls.size }
                if (!imageStripped && pendingImages > 0) {
                    imageStripped = true
                    // 故意不调 assembleFor 重算：走到这里说明紧急压缩已失败/无效（持久层消息仍带图片），
                    // 重新组装会把图片原样带回，立即再次超限。内存剥离是唯一能真正降低请求体积的手段
                    requestMessages = requestMessages.map { it.copy(imageUrls = emptyList()) }
                    agentEventLogger.log(
                        sessId,
                        "ContextOverflowImageStrip",
                        "Still over limit after emergency compaction, stripping $pendingImages images and retrying degraded",
                        contextOverflow,
                    )
                    resetStreamBaseline()
                    continue
                }
                if (switchFallbackOrFalse(contextOverflow)) continue
                // 与 ModelError 路径一致：已流式产出的半截内容先落库保留，避免静默丢弃
                settleFailedStream()
                agentEventLogger.log(
                    sessId,
                    "ContextOverflowUnrecoverable",
                    "Context limit exceeded and neither compaction nor image stripping could recover",
                    contextOverflow,
                )
                return TurnProviderOutcome.Failed(
                    "Context exceeds the model window and could not be recovered after automatic compaction." +
                        "You can have the model compact manually with the compress tool, or switch to a model with a larger context window and retry.",
                )
            } catch (empty: LlmEmptyResponseException) {
                stateMirrors.providerActivity.retry(sessId, "empty_response")
                // 必须位于 IOException 之前：LlmEmptyResponseException 继承 IOException。
                // 空响应多为上游瞬时异常（网关提前断流、配额抖动），原样重发通常即可恢复；
                // 超出预算则明确失败并给出原始响应首部——绝不返回"什么都没有"，
                // 否则上层会走"无工具调用 → 收尾 → Outcome=completed"，前台零提示。
                currentCoroutineContext().ensureActive()
                if (!overflowRecovered && shouldCompactEmptyResponse(
                        estimateRetryRequestTokens(requestMessages) + toolSchemaTokens, requestModel,
                    )
                ) {
                    overflowRecovered = true
                    stateMirrors.setThinkingLive(sessId, false)
                    stateMirrors.setStatus(sessId, "Long context returned an empty response, compacting history and retrying")
                    val recovered = recoverFromContextOverflow(sessId, requestModel, compactionManager, agentEventLogger)
                    agentEventLogger.log(sessId, "EmptyResponseContextRecovery",
                        "Long-context empty-response compaction result: ${recovered ?: "No history to fold"}", empty)
                    if (recovered != null) {
                        metrics.streamRetry()
                        resetStreamBaseline()
                        requestMessages = assembleFor(requestModel)
                        continue
                    }
                }
                requestMessages = stripEmptyResponseImages(++emptyRetry, EMPTY_RESPONSE_MAX_RETRIES, requestMessages, sessId, agentEventLogger, empty)
                if (emptyRetry > EMPTY_RESPONSE_MAX_RETRIES) {
                    if (switchFallbackOrFalse(empty)) continue
                    stateMirrors.setThinkingLive(sessId, false)
                    messageProjector.remove(sessId, assistantId)
                    agentEventLogger.log(sessId, "EmptyModelResponse", empty.message.orEmpty(), empty)
                    // 文案已按长度受控（正文 + 截断首部），此处不套 friendly() 的 200 字截断，
                    // 否则尾部的原始响应首部会被整段砍掉，等于失去唯一线索。
                    return TurnProviderOutcome.Failed(
                        (if (overflowRecovered) "Tried compacting the context automatically, but the model still returned an empty response.\n" else "") +
                            empty.message.orEmpty().ifBlank { ProviderClient.EMPTY_RESPONSE_MESSAGE },
                    )
                }
                metrics.streamRetry()
                stateMirrors.setThinkingLive(sessId, false)
                stateMirrors.setStatus(sessId, "Model returned an empty response, retrying ($emptyRetry/$EMPTY_RESPONSE_MAX_RETRIES)")
                agentEventLogger.log(sessId, "EmptyModelResponseRetry", "Empty response #$emptyRetry, retry limit $EMPTY_RESPONSE_MAX_RETRIES")
                resetStreamBaseline()
                delay(retryPolicy.delayForRetry(emptyRetry).milliseconds)
            } catch (io: IOException) {
                stateMirrors.providerActivity.retry(sessId, "network_io")
                // 用户取消会主动关闭 socket，通常以 IOException 形式抛出：先按取消语义保留已生成内容，再传播取消。
                if (!currentCoroutineContext().isActive) {
                    persistCancelledPartial(sessId, assistantId, assistantAt, streamText, streamReasoning, startedAt, operationId, round)
                    withContext(NonCancellable) {
                        agentEventLogger.log(sessId, "Cancelled", "User cancelled execution; keeping ${streamText.length} characters already generated")
                    }
                }
                currentCoroutineContext().ensureActive()
                io.firstResponseTimeoutOrNull()?.let {
                    if (switchFallbackOrFalse(it)) continue
                    return failFirstResponseTimeoutOutcome(context, stateMirrors, messageProjector, agentEventLogger, sessId, assistantId, it)
                }
                netRetry++
                val failureKind = if (isTransientFailure(io)) "Transient network fault" else "Network fault"
                val retryBudget = effectiveRetryBudget(maxNetworkRetries, io)
                val shouldRetry = netRetry <= retryBudget
                val retryDelayMs = if (shouldRetry) retryPolicy.delayForRetry(netRetry) else 0L
                agentEventLogger.log(
                    sessId, "NetworkRetry",
                    "$failureKind, failure #$netRetry, retried ${netRetry - 1} times, retry limit for this run is $retryBudget, " +
                        (if (shouldRetry) "retrying in ${retryDelayMs}ms" else "stopping retries") + ": ${io.message}", io,
                )
                if (!shouldRetry) {
                    if (switchFallbackOrFalse(io)) continue
                    settleFailedStream()
                    throw io
                }
                maxAttempts = retryBudget + 1
                metrics.streamRetry()
                stateMirrors.setThinkingLive(sessId, false)
                stateMirrors.setStatus(sessId, "Network interrupted, resending automatically (failure #$netRetry, limit $retryBudget)")
                resetStreamBaseline()
                delay(retryDelayMs.milliseconds)
            } catch (throwable: Throwable) {
                stateMirrors.setThinkingLive(sessId, false)
                // 模型不支持图片输入（HTTP 400）时，剥离全部图片降级重试一次，避免整轮中断
                val lowerMsg = throwable.message.orEmpty().lowercase()
                val pendingImages = requestMessages.sumOf { it.imageUrls.size }
                if (!imageStripped && pendingImages > 0 &&
                    ("do not support image" in lowerMsg || "does not support image" in lowerMsg ||
                        "image input" in lowerMsg || "supports image" in lowerMsg ||
                        "image not supported" in lowerMsg ||
                        "不支持图片" in lowerMsg || "不支持图像" in lowerMsg ||
                        "图片输入" in lowerMsg || "图像输入" in lowerMsg)
                ) {
                    imageStripped = true
                    requestMessages = requestMessages.map { it.copy(imageUrls = emptyList()) }
                    agentEventLogger.log(
                        sessId, "VisionFallback",
                        "Model does not support image input; stripped $pendingImages images and retrying degraded", throwable,
                    )
                    resetStreamBaseline()
                    continue
                }
                if (switchFallbackOrFalse(throwable)) continue
                agentEventLogger.log(sessId, "ModelError", "LLM call failed: ${throwable.message}", throwable)
                settleFailedStream()
                return TurnProviderOutcome.Failed(friendly(throwable))
            }
        }
        failover.markSuccess()
        // 仅在本轮请求真正成功后记录估算值，与 HarnessLoop 里 recordUsage 的计量轮次对齐
        metrics.recordEstimatedInput(estimateRetryRequestTokens(requestMessages) + toolSchemaTokens)
        requestDiagnostics.recordCacheUsage(sessId, operationId, round, requestAttempt, streamed.usage, overflowRecovered)?.takeIf { it.unexpected }?.let {
            agentEventLogger.log(sessId, "UnexpectedPromptCacheBreak", "Unexpected prefix cache invalidation detected: reason=${it.reason}, drop=${it.tokenDrop} tokens")
        }
        messageProjector.endStreaming(sessId)
        return TurnProviderOutcome.Success(streamed, streamText.toString(), usedModel = requestModel)
    }

    /** 落库助手回复或原生输出锚点；两者都没有时清理流式临时思考气泡并只结算 usage。 */
    suspend fun persistAssistantOutput(
        sessId: String, assistantId: String, assistantAt: Long, round: Int, startedAt: Long,
        operationId: String, result: ChatResult, effectiveModel: ModelConfig, displayText: String, hasToolCalls: Boolean,
    ) {
        if (displayText.isNotEmpty() || result.responsesTurn != null || result.anthropicThinking != null || (!hasToolCalls && !result.reasoningContent.isNullOrEmpty())) {
            persistAssistant(
                sessId, assistantId, assistantAt, displayText, result.reasoningContent,
                totalMs = if (!hasToolCalls) System.currentTimeMillis() - startedAt else null,
                reasoningMs = result.reasoningMs, responsesTurn = result.responsesTurn, anthropicThinking = result.anthropicThinking,
                operationId = operationId, round = round, usage = result.usage, model = effectiveModel,
            )
        } else {
            messageProjector.remove(sessId, assistantId)
            val usageEntity = result.usage.takeIf { it.hasData }?.let {
                operationCoordinator.usageEntity(
                    sessionId = sessId, operationId = operationId, entryId = null,
                    provider = effectiveModel.provider, modelId = effectiveModel.model, usage = it,
                )
            }
            operationCoordinator.providerSettled(operationId, null, usage = usageEntity, round = round)
        }
    }

    private suspend fun persistAssistant(
        sessId: String,
        id: String,
        createdAt: Long,
        text: String,
        reasoning: String? = null,
        totalMs: Long? = null,
        reasoningMs: Long? = null,
        operationId: String? = null,
        round: Int = 0,
        usage: ChatUsage? = null,
        model: ModelConfig? = null,
        responsesTurn: ResponsesTurn? = null, anthropicThinking: AnthropicThinking? = null,
    ) {
        val message = AssistantText(
            id = id,
            createdAt = createdAt,
            text = text,
            reasoning = reasoning,
            totalMs = totalMs,
            reasoningMs = reasoningMs,
            responsesTurn = responsesTurn, anthropicThinking = anthropicThinking,
            modelId = model?.model,
            providerId = model?.provider,
            promptTokens = usage?.messagePromptTokens(model?.protocol ?: ApiProtocol.OPENAI),
            completionTokens = usage?.outputTokens?.takeIf { it > 0 }?.toInt(),
            cachedTokens = usage?.cacheReadTokens?.takeIf { it > 0 }?.toInt(),
        )
        if (operationId != null) {
            val usageEntity = usage?.takeIf { it.hasData }?.let {
                operationCoordinator.usageEntity(
                    sessionId = sessId,
                    operationId = operationId,
                    entryId = id,
                    provider = model?.provider,
                    modelId = model?.model,
                    usage = it,
                )
            }
            operationCoordinator.providerSettled(operationId, message, usage = usageEntity, round = round)
        } else {
            messageStore.append(sessId, message)
        }
        messageProjector.publishPersisted(sessId, message)
    }

    /** 用户主动停止时保留已流式内容；协程已取消，落库需 NonCancellable，失败退回删除半截气泡。 */
    private suspend fun persistCancelledPartial(
        sessId: String, assistantId: String, assistantAt: Long,
        streamText: StreamBuffer, streamReasoning: StreamBuffer,
        startedAt: Long, operationId: String, round: Int,
    ) {
        val keptChars = streamText.length
        stateMirrors.setThinkingLive(sessId, false); stateMirrors.setToolProgress(sessId, null)
        withContext(NonCancellable) {
            if (keptChars > 0) {
                runCatching {
                    persistAssistant(
                        sessId, assistantId, assistantAt, streamText.toString(),
                        streamReasoning.toString().ifBlank { null },
                        totalMs = System.currentTimeMillis() - startedAt, operationId = operationId, round = round,
                    )
                }.onFailure { messageProjector.remove(sessId, assistantId) }
            } else messageProjector.remove(sessId, assistantId)
        }
    }
    private fun now(): Long = SystemClock.elapsedRealtime() // 单调时钟：仅用于 StreamBuffer 节流；耗时另用 currentTimeMillis 对齐 startedAt
    private fun friendly(throwable: Throwable): String =
        throwable.message?.take(200) ?: throwable::class.simpleName.orEmpty()
    companion object {
        private const val OUTPUT_LIMIT_MAX_RECOVERIES = 1
        private const val EMPTY_RESPONSE_MAX_RETRIES = 2
        internal fun emergencyFoldBudget(model: ModelConfig): Int = providerEmergencyFoldBudget(model)
        internal fun maxNetworkRetriesFor(estimatedRequestTokens: Int, configuredRetries: Int): Int =
            providerMaxNetworkRetriesFor(estimatedRequestTokens, configuredRetries)
        internal fun effectiveRetryBudget(largeContextRetries: Int, throwable: Throwable): Int =
            providerEffectiveRetryBudget(largeContextRetries, throwable)
        internal fun isTransientFailure(throwable: Throwable): Boolean = providerIsTransientFailure(throwable)
        const val RETRY_BACKOFF_MS = 1_000L
        const val RETRY_BACKOFF_SEC = 2L
    }
}
