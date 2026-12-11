package top.wkbin.taixu.harness

import java.util.UUID
import top.wkbin.taixu.core.database.AgentApprovalRepository
import top.wkbin.taixu.harness.core.ToolBackend
import top.wkbin.taixu.harness.effects.safeTake

data class AskUserRequest(
    val toolCall: ToolCall,
    val sessionId: String,
    val workspace: String,
    val operationId: String?,
    /** 子智能体 Lane 没有可暂停的问题 UI，为 false 时直接采用推荐项继续。 */
    val allowApprovalRequest: Boolean,
    val now: Long,
)

/**
 * Agent 工具后端：ask_user 向用户提问。
 *
 * ask_user 是向用户提问的动作本身，不走审批门控（策略引擎对它亦豁免）：
 * 校验参数 → 落一条 pending 请求（复用审批请求的暂停/恢复管道）→ 返回
 * awaitingApproval 让整轮暂停；UI 渲染问题卡，答案由 HarnessLoop.resolveQuestion
 * 直接作为工具结果落库并续跑，无需重执行。
 *
 * 后台子智能体 Lane 不支持暂停：直接采用推荐答案，不创建悬挂请求。
 */
class AskUserToolBackend(
    private val approvalPolicyEngine: ApprovalPolicyEngine,
    private val approvalRepository: AgentApprovalRepository? = null,
) : ToolBackend<AskUserRequest, ToolResult> {

    override suspend fun execute(request: AskUserRequest): ToolResult {
        fun failure(output: String) = ToolResult(
            id = UUID.randomUUID().toString(),
            createdAt = request.now,
            toolCallId = request.toolCall.id,
            success = false,
            output = output,
        )
        if (request.sessionId.isBlank()) return failure("ask_user requires session context (sessionId is empty)")
        val questions = runCatching { AskUserQuestions.parse(request.toolCall.args) }.getOrElse { error ->
            return failure("ask_user argument validation failed: ${error.message}. Fix the arguments and call again.")
        }
        if (!request.allowApprovalRequest) return ToolResult(
            id = UUID.randomUUID().toString(), createdAt = request.now, toolCallId = request.toolCall.id,
            success = true, output = AskUserQuestions.timeoutOutput(request.toolCall.args.toString(), waited = false),
        )
        val repository = approvalRepository ?: return failure("Approval repository not initialized; cannot ask the user")
        val approvalRequest = approvalPolicyEngine.createRequest(
            sessionId = request.sessionId,
            toolCall = ToolCall(
                id = request.toolCall.id,
                createdAt = request.now,
                tool = HarnessTool.ASK_USER,
                args = request.toolCall.args,
                rawToolName = AskUserQuestions.TOOL_NAME,
            ),
            workspace = request.workspace,
            decision = ApprovalDecision(
                required = true,
                riskLevel = "none",
                reason = questions.first().question.safeTake(200),
                summary = "The Agent has questions for you (${questions.size} questions)",
            ),
            operationId = request.operationId,
        )
        // 用户可能离开界面；到期采用推荐答案并继续同一任务。
        runCatching { repository.create(approvalRequest.copy(expiresAt = request.now + QUESTION_TTL_MS)) }
            .getOrElse { throwable ->
                return failure("Failed to persist question request: ${throwable.message ?: throwable::class.simpleName}")
            }
        return ToolResult(
            id = UUID.randomUUID().toString(),
            createdAt = request.now,
            toolCallId = request.toolCall.id,
            success = true,
            output = "Asked the user ${questions.size} questions, waiting up to 60 seconds; if there is no reply, the recommended answers will be used.",
            awaitingApproval = true,
            approvalRequestId = approvalRequest.id,
        )
    }

    companion object {
        const val QUESTION_TTL_MS: Long = 60_000L
    }
}
