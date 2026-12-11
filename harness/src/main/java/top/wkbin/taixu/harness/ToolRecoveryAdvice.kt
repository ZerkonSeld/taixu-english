package top.wkbin.taixu.harness

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import top.wkbin.taixu.harness.effects.ToolRecoveryNotice

/** Recovery suggestions are evidence for the model, never permission or an automatic replay policy. */
@Serializable
data class ToolRecoveryAdvice(
    /** There is a suggested inspection/recovery path; this does not mean the failed operation is safe to retry. */
    val recoverable: Boolean,
    val retrySameArguments: Boolean,
    val nextActions: List<ToolRecoveryAction>,
)

@Serializable
data class ToolRecoveryAction(val kind: String, val instruction: String, val tool: String? = null)

internal fun ToolResult.withRecoveryAdvice(tool: HarnessTool? = null): ToolResult {
    if (success || recovery != null) return this
    val hashlineCode = errorCode ?: metadata["hashline_error"]
    val actions = when {
        errorCode == "PLAN_BLOCKED" -> listOf(ToolRecoveryAction("respect_plan", "Only planning is allowed right now; list changes as to-dos and let the user decide whether to switch to execution mode."))
        errorCode == "TOOL_CHECKPOINT_BLOCKED" -> listOf(ToolRecoveryAction("respect_checkpoint", "This call was blocked by a trusted checkpoint; adjust the task according to the reason and do not bypass the checkpoint."))
        errorCode == ToolRecoveryNotice.OUTCOME_UNKNOWN -> listOf(
            ToolRecoveryAction("verify_state", "First verify actual side effects with read-only queries; if they cannot be verified, explain the uncertainty and get user confirmation. Do not replay directly."),
        )
        awaitingApproval -> listOf(ToolRecoveryAction("wait_approval", "Wait for the current approval or question result; do not create duplicate requests."))
        approvalDeferred -> listOf(ToolRecoveryAction("return_to_parent", "Hand the unexecuted operation to the main Session to initiate and wait for approval."))
        errorCode == ToolRecoveryNotice.INTERRUPTED -> listOf(
            ToolRecoveryAction("resume_read", "Read-only query interrupted; query again only if the task still needs to continue and has not been stopped by the user."),
        )
        hashlineCode == "HASHLINE_STALE" || hashlineCode == "stale" -> listOf(
            ToolRecoveryAction(
                "reread_anchors",
                "Anchors are stale: immediately read the same path (with a suitable offset/limit) to get the latest n:h anchors, then build ops with the new anchors; do not blindly retry the same spot with a guessed oldText.",
                "read",
            ),
        )
        hashlineCode == "HASHLINE_BAD_ANCHOR" || hashlineCode == "HASHLINE_INVALID" ||
            hashlineCode == "HASHLINE_OVERLAP" || hashlineCode == "HASHLINE_EMPTY_OPS" ||
            hashlineCode == "HASHLINE_MISSING_ARGS" || hashlineCode == "HASHLINE_MIXED_MODE" ||
            hashlineCode == "HASHLINE_FAILURE" -> listOf(
            ToolRecoveryAction(
                "fix_hashline_args",
                "Fix ops according to the HASHLINE_* error (anchor format, non-overlapping ranges, mutually exclusive with oldText, non-empty ops); read first and then edit if needed.",
                "read",
            ),
        )
        hashlineCode == "HASHLINE_OPS_DISABLED" || hashlineCode == "ops_disabled" -> listOf(
            ToolRecoveryAction(
                "use_legacy_or_enable_ops",
                "Hashline ops are disabled: use oldText/newText instead, or enable \"Allow Hashline ops editing\" in Settings.",
            ),
        )
        hashlineCode == "HASHLINE_LEGACY_DISABLED" || hashlineCode == "legacy_disabled" -> listOf(
            ToolRecoveryAction(
                "use_hashline_ops",
                "Legacy oldText is disabled: first read to get n:h anchors, then edit with ops; for the start of a file or an empty file use insert_after after=0:00.",
                "read",
            ),
        )
        tool == HarnessTool.EDIT || tool == HarnessTool.WRITE -> listOf(
            ToolRecoveryAction("inspect_current_file", "First read the current content of the target file and check the path, the matched text, and whether some changes were already applied.", "read"),
            ToolRecoveryAction("correct_arguments", "Correct the arguments based on observations; do not interpret a failure as meaning no change occurred."),
        )
        tool == HarnessTool.BASE -> listOf(
            ToolRecoveryAction("inspect_failure", "Read the logs and verify any partial side effects the command may have produced; distinguish path, dependency, syntax and timeout issues."),
            ToolRecoveryAction("change_strategy", "Fix the cause before deciding the next step; a failed command exit does not prove that earlier operations had no effect."),
        )
        tool == HarnessTool.MCP -> {
            val diagnosis = top.wkbin.taixu.harness.core.McpLifecycleDiagnostics.diagnoseError(output)
            listOf(ToolRecoveryAction(diagnosis.actionKind, "[phase=${diagnosis.phase.wireName}] ${diagnosis.guidance}"))
        }
        else -> listOf(ToolRecoveryAction("inspect_failure", "Check arguments, capabilities and current state against the error message, adjust strategy and then continue."))
    }
    val mcpNonRecoverable = tool == HarnessTool.MCP &&
        !top.wkbin.taixu.harness.core.McpLifecycleDiagnostics.diagnoseError(output).recoverable
    val blocked = errorCode == "PLAN_BLOCKED" || errorCode == "TOOL_CHECKPOINT_BLOCKED" || mcpNonRecoverable
    return copy(recovery = ToolRecoveryAdvice(recoverable = !blocked, retrySameArguments = false, nextActions = actions))
}

/** Append only at model projection: UI output stays concise and the durable advice survives truncation. */
internal fun ToolResult.modelOutput(): String = recovery?.let {
    output + "\n\n[Tool recovery advice]\n" + Json.encodeToString(ToolRecoveryAdvice.serializer(), it)
} ?: output
