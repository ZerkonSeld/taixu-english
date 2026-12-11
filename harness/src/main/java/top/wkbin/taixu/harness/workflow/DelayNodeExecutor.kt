package top.wkbin.taixu.harness.workflow

import kotlinx.coroutines.delay
import top.wkbin.taixu.core.model.workflow.NodeExecutionOutput
import top.wkbin.taixu.core.model.workflow.NodeRunStatus
import top.wkbin.taixu.core.model.workflow.WorkflowNode
import top.wkbin.taixu.core.model.workflow.WorkflowNodeType
import top.wkbin.taixu.core.model.workflow.WorkflowRuntimeContext

class DelayNodeExecutor : NodeExecutor {
    override val supportedTypes = setOf(WorkflowNodeType.DELAY)

    override suspend fun execute(
        node: WorkflowNode, context: WorkflowRuntimeContext,
        onProgress: suspend (NodeRunStatus, String) -> Unit,
    ): NodeExecutionOutput {
        val millis = if ("milliseconds" in node.config) {
            interpolate(node.config.getValue("milliseconds"), context).trim().toLongOrNull()
                ?.also { require(it in 0L..600_000L) { "Wait time must be within 0–600000ms" } }
                ?: error("Wait milliseconds must be an integer")
        } else {
            val seconds = interpolate(node.config["seconds"] ?: node.config["delaySeconds"] ?: "1", context)
                .trim().toDoubleOrNull() ?: error("Wait seconds must be a number")
            require(seconds.isFinite() && seconds in 0.0..600.0) { "Wait time must be 0–600 seconds" }
            (seconds * 1000).toLong()
        }
        onProgress(NodeRunStatus.RUNNING, "Waiting ${millis}ms…")
        delay(millis)
        return NodeExecutionOutput(
            status = NodeRunStatus.SUCCESS, textOutput = "Waited ${millis}ms",
            variables = mapOf("DELAY_SECONDS" to (millis / 1000.0).toString(), "DELAY_MS" to millis.toString()),
            durationMs = millis,
        )
    }
}
