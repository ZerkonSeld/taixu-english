package top.wkbin.taixu.harness.workflow

import java.util.UUID
import top.wkbin.taixu.core.model.workflow.*

internal data class ExpansionApproval(val output: NodeExecutionOutput, val patch: WorkflowExpansion? = null)

internal suspend fun approveExpansion(
    node: WorkflowNode,
    context: WorkflowRuntimeContext,
    definition: WorkflowDefinition,
    broker: WorkflowApprovalBroker,
    onProgress: suspend (NodeRunStatus, String) -> Unit,
): ExpansionApproval {
    val source = node.config.getValue(WorkflowExpansions.SOURCE_KEY)
    val output = context.nodeOutputs[source]
    require(output?.status == NodeRunStatus.SUCCESS && source in context.upstreamNodeIds.orEmpty()) { "Graph expansion result source did not run successfully or is inactive" }
    val patch = WorkflowExpansions.decode(requireNotNull(output.structuredResult) { "Graph expansion result source has no structured result" })
    WorkflowExpansions.append(definition, node.id, patch)
    val depth = WorkflowExpansions.depth(definition, node.id)
    val nextStages = patch.nodes.count { WorkflowExpansions.SOURCE_KEY in it.config }
    val review = buildString {
        appendLine("The following steps will be appended to this run. After confirmation they may run commands, call Agents or modify files; please review all configuration. Variable references are resolved in the context at execution time.")
        appendLine("Workspace: ${context.workspacePath}")
        appendLine("Graph expansion level $depth / ${WorkflowExpansions.MAX_DEPTH}.")
        if (nextStages > 0) appendLine("Includes $nextStages follow-up expansion approvals; this confirmation covers only the steps below, and later proposals still need separate confirmation.")
        appendLine(node.description)
        appendLine("Full proposal (including node types, configuration, failure policies and connections):")
        append(WorkflowExpansions.encode(patch))
    }
    onProgress(NodeRunStatus.WAITING_APPROVAL, "Awaiting confirmation to add ${patch.nodes.size} steps")
    val decision = broker.await(WorkflowApprovalRequest(context.executionId, node.id,
        "Confirm adding ${patch.nodes.size} steps at level $depth", review, reviewToken = UUID.randomUUID().toString()))
    return if (decision.approved) ExpansionApproval(NodeExecutionOutput(NodeRunStatus.SUCCESS, textOutput = "Confirmed adding ${patch.nodes.size} steps"), patch)
    else ExpansionApproval(NodeExecutionOutput(NodeRunStatus.FAILED, exitCode = 130, error = "User declined graph expansion"))
}
