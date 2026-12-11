package top.wkbin.taixu.harness.approval

import java.util.UUID
import top.wkbin.taixu.core.database.AgentApprovalRequestEntity
import top.wkbin.taixu.harness.ApprovalPolicyEngine
import top.wkbin.taixu.harness.AskUserQuestions
import top.wkbin.taixu.harness.ToolResult
/** Timeout defaults answer questions only; they never approve an expired tool invocation. */
internal suspend fun expiredRequestResult(
    request: AgentApprovalRequestEntity,
    now: Long,
    policy: ApprovalResumePolicy,
): ToolResult {
    val isQuestion = request.toolName == AskUserQuestions.TOOL_NAME
    val invalid = if (isQuestion) policy.invalidationOf(request, now, automaticQuestionTimeout = true) else null
    val fallback = if (isQuestion && invalid == null) runCatching { AskUserQuestions.timeoutOutput(request.argumentsJson) }.getOrNull() else null
    return ToolResult(
        id = UUID.randomUUID().toString(), createdAt = now, toolCallId = request.toolCallId,
        success = fallback != null,
        output = fallback ?: if (isQuestion) {
            "The question timed out and the default answer is unavailable: ${invalid ?: "question parameters corrupted"}. Continue based on the existing valid context; do not wait again."
        } else policy.invalidationResultMessage("This approval has expired (unhandled for more than ${ApprovalPolicyEngine.APPROVAL_TTL_MS / 60_000L} minutes)"),
    )
}
