package top.wkbin.taixu.harness.dual

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.HarnessSessionRepository
import top.wkbin.taixu.harness.ApiMessage
import top.wkbin.taixu.harness.ModelConfig
import top.wkbin.taixu.harness.ProviderClient
import top.wkbin.taixu.harness.ToolCallMode
import top.wkbin.taixu.harness.events.HarnessEvent
import top.wkbin.taixu.harness.events.HarnessEventBus
import top.wkbin.taixu.harness.subagent.SubagentLaneRunner

/**
 * 双智能体调度中枢（Dual-Agent Coordinator）。
 *
 * 核心设计（借鉴 DeepSeek-Reasonix v2）：
 * 1. 物理会话隔离：Planner 运行于纯净无工具 Lane，Executor 运行于独立的单步 Lane；
 * 2. 异构模型协同：Planner 使用推理模型深思熟虑，Executor 使用极速模型精准执行；
 * 3. 前缀缓存保护：海量工具日志停留在 Executor 内部，仅提炼紧凑交付物回传 Planner；
 * 4. DAG 依赖感知与并行调度：识别多工序依赖拓扑，无依赖步骤通过协程并发执行，提速 2~3 倍；
 * 5. 单步超时熔断：移动端单步限制 120 秒超时熔断，杜绝进程挂死；
 * 6. 事件总线透出：通过 HarnessEventBus 广播步骤状态变更，赋能 UI 步骤流实时呈现。
 */
class DualAgentCoordinator(
    private val providerClient: ProviderClient,
    private val laneRunner: SubagentLaneRunner,
    private val promptBuilder: PlannerPromptBuilder,
    private val sessionRepository: HarnessSessionRepository,
    private val eventBus: HarnessEventBus? = null,
) {

    /** Production tool entry point used by ToolExecutor. */
    suspend fun executeFromTool(
        args: JsonObject,
        sessionId: String,
        workspace: String,
    ): Pair<Boolean, String> {
        val prompt = args["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        require(prompt.isNotBlank()) { "Missing parameter: prompt" }
        val session = sessionRepository.findById(sessionId)
        val inheritedProfileId = session?.modelId
        val inheritedVariant = session?.modelVariant
        val plannerSelection = args["planner_model"]?.jsonPrimitive?.contentOrNull
        val executorSelection = args["executor_model"]?.jsonPrimitive?.contentOrNull
        val maxSteps = args["max_steps"]?.jsonPrimitive?.intOrNull
            ?.coerceIn(1, MAX_TOOL_STEPS) ?: DEFAULT_MAX_STEPS
        val plannerModel = providerClient.resolveRequestedModel(plannerSelection, inheritedProfileId, inheritedVariant)
        val executorModel = providerClient.resolveRequestedModel(executorSelection, inheritedProfileId, inheritedVariant)
        return when (val outcome = execute(
            sessionId = sessionId,
            userPrompt = prompt,
            workspace = workspace,
            plannerModel = plannerModel,
            executorModel = executorModel,
            maxSteps = maxSteps,
        )) {
            is DualAgentOutcome.Success -> true to buildString {
                appendLine(outcome.finalReport)
                appendLine()
                append("Dual-Agent execution complete: ${outcome.plan.count { it.status == StepStatus.COMPLETED }}/${outcome.plan.size} steps, ")
                append("${outcome.totalToolCalls} Tool calls, ${outcome.totalRounds} planning rounds.")
            }
            is DualAgentOutcome.Failed -> false to buildString {
                appendLine(outcome.message)
                if (outcome.plan.isNotEmpty()) {
                    append("Current progress: ${outcome.plan.count { it.status == StepStatus.COMPLETED }}/${outcome.plan.size} steps complete.")
                }
            }
        }
    }

    suspend fun execute(
        sessionId: String,
        userPrompt: String,
        workspace: String,
        plannerModel: ModelConfig,
        executorModel: ModelConfig,
        maxSteps: Int = DEFAULT_MAX_STEPS,
        onPlanUpdated: (List<PlanStep>) -> Unit = {},
        onStatusUpdate: (String) -> Unit = {},
    ): DualAgentOutcome = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val executionId = UUID.randomUUID().toString()
        val steps = mutableListOf<PlanStep>()
        var totalToolCalls = 0
        var roundCount = 0

        // Planner 上下文：保持极简与增量 append-only
        val plannerSystem = promptBuilder.buildSystemPrompt(workspace)
        val plannerMessages = mutableListOf<ApiMessage>(
            ApiMessage(role = "system", content = plannerSystem),
            ApiMessage(role = "user", content = userPrompt),
        )

        // Planner 纯规划模式：完全关闭工具调用注入
        val effectivePlannerModel = plannerModel.copy(
            pureChatMode = true,
            toolCallMode = ToolCallMode.DISABLED,
        )

        while (roundCount < maxSteps) {
            roundCount++
            onStatusUpdate("Planner is reasoning in depth… (round $roundCount/$maxSteps)")

            val plannerResult = runCatching {
                providerClient.chat(effectivePlannerModel, plannerMessages, sessionKey = sessionId)
            }.getOrElse { throwable ->
                if (throwable is kotlinx.coroutines.CancellationException) throw throwable
                return@withContext DualAgentOutcome.Failed(
                    message = "Planner Model call failed: ${throwable.message}",
                    plan = steps,
                    failedStep = steps.lastOrNull { it.status == StepStatus.RUNNING },
                )
            }

            val plannerText = plannerResult.content.orEmpty()
            plannerMessages.add(ApiMessage(role = "assistant", content = plannerText))

            // 2. 解析 Planner 决策
            val parsedDecision = PlannerProtocolParser.parseDetailed(plannerText, steps)
            val decision = parsedDecision.decision

            when (decision) {
                is PlannerDecision.Finish -> {
                    if (steps.isEmpty() && parsedDecision.isNaturalLanguageFallback) {
                        plannerMessages.add(
                            ApiMessage(
                                role = "user",
                                content = "No plan steps have been made or executed yet; completion cannot be declared from natural language alone." +
                                    "Output INIT_PLAN step breakdown per the JSON protocol, or output a standard JSON decision {\"action\":\"FINISH\",\"finalReport\":\"...\"}.",
                            ),
                        )
                        continue
                    }
                    val incomplete = steps.filter { it.status != StepStatus.COMPLETED }
                    if (incomplete.isNotEmpty()) {
                        plannerMessages.add(
                            ApiMessage(
                                role = "user",
                                content = "The plan still has incomplete steps: ${incomplete.joinToString { "${it.id}(${it.status})" }}." +
                                    "Do not FINISH early; continue executing ready steps or use REPLAN to fix dependencies.",
                            ),
                        )
                        continue
                    }
                    onPlanUpdated(steps)
                    onStatusUpdate("All steps completed, Task delivered!")
                    return@withContext DualAgentOutcome.Success(
                        finalReport = decision.finalReport.ifBlank { plannerText },
                        plan = steps,
                        totalRounds = roundCount,
                        totalToolCalls = totalToolCalls,
                        totalDurationMs = System.currentTimeMillis() - startedAt,
                    )
                }

                is PlannerDecision.Replan -> {
                    onStatusUpdate("Planner adjusted the execution plan: ${decision.reason}")
                    mergePlanPreservingCompleted(steps, decision.newSteps)
                    onPlanUpdated(steps)
                    steps.forEach { emitProgress(sessionId, it, it.status) }

                    val executedBatch = executeReadyBatch(
                        sessionId = sessionId,
                        executionId = executionId,
                        workspace = workspace,
                        steps = steps,
                        executorModel = executorModel,
                        onPlanUpdated = onPlanUpdated,
                        onStatusUpdate = onStatusUpdate,
                    )
                    totalToolCalls += executedBatch.sumOf { it.second.toolCallsCount }
                    feedBatchResultsToPlanner(plannerMessages, executedBatch, steps)
                }

                is PlannerDecision.InitializePlan -> {
                    onStatusUpdate("Planner created the global step breakdown (${decision.plan.size} steps total)")
                    mergePlanPreservingCompleted(steps, decision.plan)
                    onPlanUpdated(steps)
                    steps.forEach { emitProgress(sessionId, it, it.status) }

                    // 调度首轮已就绪的并发步骤波次
                    val executedBatch = executeReadyBatch(
                        sessionId = sessionId,
                        executionId = executionId,
                        workspace = workspace,
                        steps = steps,
                        executorModel = executorModel,
                        onPlanUpdated = onPlanUpdated,
                        onStatusUpdate = onStatusUpdate,
                    )
                    totalToolCalls += executedBatch.sumOf { it.second.toolCallsCount }
                    feedBatchResultsToPlanner(plannerMessages, executedBatch, steps)
                }

                is PlannerDecision.ExecuteStep -> {
                    val currentStep = decision.step
                    val stepIndex = steps.indexOfFirst { it.id == currentStep.id }.let {
                        if (it >= 0) it else { steps.add(currentStep); steps.lastIndex }
                    }
                    val previous = steps[stepIndex]
                    steps[stepIndex] = when (previous.status) {
                        // COMPLETED 不可重跑：保留旧状态与摘要，避免写文件等副作用被重复执行
                        StepStatus.COMPLETED -> currentStep.copy(status = previous.status, resultSummary = previous.resultSummary)
                        // FAILED 可重试：Planner 重新下发同 id 步骤即重试意图，重置为 PENDING 重新执行
                        StepStatus.FAILED -> currentStep.copy(status = StepStatus.PENDING, resultSummary = null)
                        else -> currentStep.copy(status = previous.status, resultSummary = previous.resultSummary)
                    }
                    onPlanUpdated(steps)

                    // 所有 Planner 指令统一进入 DAG 就绪队列；禁止绕过未完成依赖直接执行。
                    val executedBatch = executeReadyBatch(
                        sessionId = sessionId,
                        executionId = executionId,
                        workspace = workspace,
                        steps = steps,
                        executorModel = executorModel,
                        onPlanUpdated = onPlanUpdated,
                        onStatusUpdate = onStatusUpdate,
                    )
                    totalToolCalls += executedBatch.sumOf { it.second.toolCallsCount }
                    feedBatchResultsToPlanner(plannerMessages, executedBatch, steps)
                }
            }
        }

        DualAgentOutcome.Failed(
            message = "Reached the maximum planning step limit ($maxSteps steps); not everything was completed",
            plan = steps,
            failedStep = steps.lastOrNull { it.status != StepStatus.COMPLETED },
        )
    }

    /**
     * 识别当前拓扑中所有前置依赖已满足的就绪步骤，并在并发上限内并行执行。
     */
    private suspend fun executeReadyBatch(
        sessionId: String,
        executionId: String,
        workspace: String,
        steps: MutableList<PlanStep>,
        executorModel: ModelConfig,
        onPlanUpdated: (List<PlanStep>) -> Unit,
        onStatusUpdate: (String) -> Unit,
    ): List<Pair<PlanStep, StepExecutionResult>> = withContext(Dispatchers.IO) {
        cascadeStepFailures(steps) { emitProgress(sessionId, it, StepStatus.FAILED) }
        val completedStepIds = steps.filter { it.status == StepStatus.COMPLETED }.map { it.id }.toSet()
        val readySteps = steps.filter { it.isReady(completedStepIds) }

        if (readySteps.isEmpty()) {
            val deadlocked = failDeadlockedSteps(steps, completedStepIds) { emitProgress(sessionId, it, StepStatus.FAILED) }
            if (deadlocked.isNotEmpty()) onPlanUpdated(steps)
            return@withContext deadlocked
        }

        val batch = readySteps.take(MAX_CONCURRENT_STEPS)
        for (step in batch) {
            val idx = steps.indexOfFirst { it.id == step.id }
            if (idx >= 0) steps[idx] = steps[idx].copy(status = StepStatus.RUNNING)
        }
        onPlanUpdated(steps)

        val results = batch.map { step ->
            async {
                executeSingleStep(sessionId, executionId, workspace, step, executorModel, onStatusUpdate)
            }
        }.awaitAll()

        for ((updatedStep, _) in results) {
            val idx = steps.indexOfFirst { it.id == updatedStep.id }
            if (idx >= 0) steps[idx] = updatedStep
        }
        cascadeStepFailures(steps) { emitProgress(sessionId, it, StepStatus.FAILED) }
        onPlanUpdated(steps)

        results
    }

    /**
     * 执行单步工序，包含 120 秒超时熔断与 EventBus 事件通知。
     */
    private suspend fun executeSingleStep(
        sessionId: String,
        executionId: String,
        workspace: String,
        step: PlanStep,
        executorModel: ModelConfig,
        onStatusUpdate: (String) -> Unit,
    ): Pair<PlanStep, StepExecutionResult> {
        onStatusUpdate("Executor is running: ${step.title}")
        emitProgress(sessionId, step, StepStatus.RUNNING)

        val stepLaneName = "dual:$executionId:executor:${step.id}"
        val executorPrompt = buildString {
            appendLine("Strictly execute the following single step and report the result:")
            appendLine("[Step title]: ${step.title}")
            appendLine("[Detailed instructions]: ${step.instruction}")
            if (step.expectedOutcome.isNotBlank()) {
                appendLine("[Expected outcome]: ${step.expectedOutcome}")
            }
        }

        val startedAt = System.currentTimeMillis()
        val stepResult = withTimeoutOrNull(STEP_TIMEOUT_MS) {
            try {
                laneRunner.run(
                    sessionId = sessionId,
                    laneName = stepLaneName,
                    prompt = executorPrompt,
                    workspace = workspace,
                    modelConfig = executorModel,
                    deadlineAtMs = System.currentTimeMillis() + STEP_TIMEOUT_MS,
                )
            } catch (cancellation: CancellationException) {
                // 外部取消必须向上传播：runCatching 会连 CancellationException 一起吞成 null，
                // 导致取消被误判为步骤 FAILED。真正的步骤超时由 withTimeoutOrNull 自身捕获并返回 null，
                // 两者不能混淆。
                throw cancellation
            } catch (throwable: Throwable) {
                null
            }
        }

        val duration = System.currentTimeMillis() - startedAt
        val isSuccess = stepResult?.success == true
        val summary = when {
            stepResult == null -> "Execution timed out (exceeded ${STEP_TIMEOUT_MS / 1000} seconds) or was interrupted by a system error"
            stepResult.summary.isNotBlank() -> stepResult.summary
            isSuccess -> "Execution complete"
            else -> "Execution interrupted or hit an error"
        }

        val newStatus = if (isSuccess) StepStatus.COMPLETED else StepStatus.FAILED
        val updatedStep = step.copy(
            status = newStatus,
            resultSummary = summary,
        )
        emitProgress(sessionId, updatedStep, newStatus)

        val execResult = StepExecutionResult(
            stepId = step.id,
            success = isSuccess,
            summary = summary,
            diffStat = null,
            toolCallsCount = stepResult?.toolCallCount ?: 0,
            durationMs = duration,
        )
        return updatedStep to execResult
    }

    private fun feedBatchResultsToPlanner(
        plannerMessages: MutableList<ApiMessage>,
        batchResults: List<Pair<PlanStep, StepExecutionResult>>,
        allSteps: List<PlanStep>,
    ) {
        val feedbackText = buildString {
            if (batchResults.isEmpty()) {
                appendLine("[Note] No steps in the current plan currently have their dependencies satisfied.")
                appendLine("Review the current step statuses and adjust with REPLAN or FINISH:")
            } else {
                appendLine("[Parallel step execution report for this round (${batchResults.size} total)]")
                for ((step, res) in batchResults) {
                    appendLine("- Step ${step.id} (${step.title}): ${if (res.success) "✅ Success" else "❌ Failed"}")
                    appendLine("  Result summary: ${res.summary}")
                }
            }

            val allCompleted = allSteps.isNotEmpty() && allSteps.all { it.status == StepStatus.COMPLETED }
            if (allCompleted) {
                appendLine("All planned steps are complete! Evaluate the results and deliver the final report (FINISH).")
            } else {
                val remaining = allSteps.count { it.status == StepStatus.PENDING }
                val failed = allSteps.count { it.status == StepStatus.FAILED }
                appendLine("Current progress: $remaining remaining, $failed failed.")
                appendLine("Decide the next step: issue EXECUTE_STEP, adjust with REPLAN, or deliver early with FINISH.")
            }
        }
        plannerMessages.add(ApiMessage(role = "user", content = feedbackText))
    }

    private fun emitProgress(sessionId: String, step: PlanStep, status: StepStatus) {
        eventBus?.emit(
            HarnessEvent.PlanStepProgress(
                sessionId = sessionId,
                timestamp = System.currentTimeMillis(),
                stepId = step.id,
                title = step.title,
                status = status.name,
                dependencies = step.dependencies,
                resultSummary = step.resultSummary,
            )
        )
    }

    internal fun parsePlannerDecision(text: String, currentSteps: List<PlanStep>): PlannerDecision =
        PlannerProtocolParser.parse(text, currentSteps)

    companion object {
        const val DEFAULT_MAX_STEPS = 10
        const val MAX_TOOL_STEPS = 30
        const val MAX_CONCURRENT_STEPS = 3
        const val STEP_TIMEOUT_MS = 120_000L
    }
}

