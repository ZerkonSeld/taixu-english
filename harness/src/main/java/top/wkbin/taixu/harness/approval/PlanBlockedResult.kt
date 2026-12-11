package top.wkbin.taixu.harness.approval

import java.util.UUID
import top.wkbin.taixu.harness.ToolResult

/** PLAN 只读模式拦截的工具结果（从 ToolExecutor 抽出，拦截文案单一出处）。 */
fun planBlockedResult(now: Long, toolCallId: String, displayName: String, reason: String): ToolResult =
    ToolResult(
        id = UUID.randomUUID().toString(),
        createdAt = now,
        toolCallId = toolCallId,
        success = false,
        errorCode = "PLAN_BLOCKED",
        output = buildString {
            append("⛔ Read-only planning mode (PLAN) blocked this call: ").append(displayName).append('\n')
            append("Reason: ").append(reason).append('\n')
            append("This call was not executed and was not queued for approval.\n")
            append("Do not retry the same call, and do not claim the operation is done: ")
            append("add this action to the to-dos in your plan conclusion, to be run after the user switches to BUILD mode.")
        },
    )
