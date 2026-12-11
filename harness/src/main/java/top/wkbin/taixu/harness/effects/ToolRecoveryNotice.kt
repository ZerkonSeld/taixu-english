package top.wkbin.taixu.harness.effects

import top.wkbin.taixu.harness.ToolResult
import top.wkbin.taixu.harness.withRecoveryAdvice

/** A missing result is not evidence that a side effect failed or never happened. */
data class ToolRecoveryNotice(val code: String, val output: String) {
    fun result(id: String, createdAt: Long, toolCallId: String) = ToolResult(
        id = id,
        createdAt = createdAt,
        toolCallId = toolCallId,
        success = false,
        output = output,
        errorCode = code,
    ).withRecoveryAdvice()

    companion object {
        const val OUTCOME_UNKNOWN = "TOOL_OUTCOME_UNKNOWN"
        const val INTERRUPTED = "TOOL_INTERRUPTED"

        fun unknown(userStopped: Boolean = false) = ToolRecoveryNotice(
            OUTCOME_UNKNOWN,
            "[$OUTCOME_UNKNOWN] " +
                (if (userStopped) "The user stopped this run." else "This run was interrupted; Tool results were not fully persisted.") +
                "The Tool's result is unknown and it may have produced all or some side effects; this does not mean it failed or did not run." +
                "This Tool cannot be replayed automatically and was not run again. First verify the actual state of files, processes or external systems with read-only queries; " +
                "if it cannot be verified, explain the uncertainty to the user and get confirmation first; never directly re-run operations with side effects.",
        )

        fun cancelled(userStopped: Boolean = true) = ToolRecoveryNotice(
            INTERRUPTED,
            "[$INTERRUPTED] " + (if (userStopped) "The user stopped this run." else "This run was interrupted.") +
                "Read-only Tool was interrupted and not replayed automatically.",
        )
    }
}
