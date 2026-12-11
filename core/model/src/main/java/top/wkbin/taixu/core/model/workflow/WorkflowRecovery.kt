package top.wkbin.taixu.core.model.workflow

import kotlinx.serialization.Serializable

@Serializable
enum class WorkflowJournalKind { STARTED, SETTLED, INTERRUPTED }

@Serializable
data class WorkflowJournalEntry(
    val sequence: Int,
    val nodeId: String,
    val attempt: Int,
    val kind: WorkflowJournalKind,
    val timestamp: Long,
    val output: NodeExecutionOutput? = null,
    val expansion: WorkflowExpansion? = null,
)

data class WorkflowRecoveryPlan(
    val cachedOutputs: Map<String, NodeExecutionOutput> = emptyMap(),
    val retryNodeIds: Set<String> = emptySet(),
    val pendingNodeIds: Set<String> = emptySet(),
    val blockedReason: String? = null,
) {
    val canResume: Boolean get() = blockedReason == null
}

/** Resume only snapshots with write-ahead execution evidence; never infer safety from UI status. */
object WorkflowRecovery {
    fun inspect(state: WorkflowRuntimeState): WorkflowRecoveryPlan {
        fun blocked(reason: String) = WorkflowRecoveryPlan(blockedReason = reason)
        if (state.status !in setOf(WorkflowRunStatus.FAILED, WorkflowRunStatus.CANCELLED)) return blocked("Only failed or cancelled runs can be continued")
        if (state.journalVersion != 1 || state.context == null) return blocked("Old record lacks pre-execution logs, please rerun the whole workflow")
        if (state.context.executionId != state.executionId || state.context.workflowId != state.definition.id) return blocked("Run context does not match the historical definition")
        if (WorkflowValidator.validate(state.definition).isNotEmpty()) return blocked("Historical workflow definition is invalid")
        runCatching { WorkflowExpansions.validateHistory(state) }.exceptionOrNull()?.let { return blocked(it.message ?: "Expansion history is invalid") }
        val nodes = state.definition.nodes.associateBy { it.id }
        // These resources do not survive process death; cached creation/start is not reusable.
        if (nodes.values.any { it.type == WorkflowNodeType.PROCESS_SERVICE ||
                it.type == WorkflowNodeType.HOST_ACTION &&
                (it.config["action"].orEmpty().startsWith("virtual_screen_") || it.config["action"] == "gui_pilot") }) {
            return blocked("This workflow depends on managed processes or screen sessions, please run again to rebuild resources")
        }
        val latest = mutableMapOf<String, WorkflowJournalEntry>()
        state.journal.forEachIndexed { index, entry ->
            if (entry.sequence != index + 1 || entry.nodeId !in nodes || entry.attempt < 1) return blocked("Execution log is incomplete, cannot safely continue")
            val previous = latest[entry.nodeId]
            when (entry.kind) {
                WorkflowJournalKind.STARTED -> {
                    if (entry.output != null || entry.attempt != (previous?.attempt ?: 0) + 1 || previous?.kind == WorkflowJournalKind.STARTED)
                        return blocked("Execution log attempt order is invalid")
                }
                WorkflowJournalKind.SETTLED -> {
                    if (previous?.kind != WorkflowJournalKind.STARTED || previous.attempt != entry.attempt ||
                        entry.output?.status !in setOf(NodeRunStatus.SUCCESS, NodeRunStatus.FAILED)) return blocked("Execution log is missing a matching start or result")
                }
                WorkflowJournalKind.INTERRUPTED -> {
                    if (previous?.kind != WorkflowJournalKind.STARTED || previous.attempt != entry.attempt || entry.output != null)
                        return blocked("Execution log interruption record is invalid")
                }
            }
            latest[entry.nodeId] = entry
        }
        if (state.journal.size + latest.values.count { it.kind == WorkflowJournalKind.STARTED } >= 10_000) return blocked("Execution log capacity is full, please start a new run")
        val cached = linkedMapOf<String, NodeExecutionOutput>()
        val retry = linkedSetOf<String>()
        nodes.forEach { (id, node) ->
            val entry = latest[id]
            if (WorkflowExpansions.SOURCE_KEY in node.config && entry?.output?.status == NodeRunStatus.SUCCESS && entry.expansion == null)
                return blocked("Expansion approval is missing confirmed new steps")
            if (entry?.kind in setOf(WorkflowJournalKind.STARTED, WorkflowJournalKind.INTERRUPTED)) {
                if (node.type !in setOf(WorkflowNodeType.HUMAN_APPROVAL, WorkflowNodeType.DELAY, WorkflowNodeType.CONDITION_BRANCH, WorkflowNodeType.TRIGGER, WorkflowNodeType.TERMINAL_OUTPUT, WorkflowNodeType.SET_VARIABLE)) retry += id
            } else if (entry?.output != null) {
                if (entry.output.status == NodeRunStatus.SUCCESS || node.failurePolicy == FailurePolicy.CONTINUE) cached[id] = entry.output
                else retry += id
            }
        }
        // Cached results must not depend on an operation we are about to retry.
        val downstream = retry.toMutableSet()
        var changed: Boolean
        do {
            changed = false
            state.definition.edges.forEach { if (it.fromNodeId in downstream && downstream.add(it.toNodeId)) changed = true }
        } while (changed)
        if (cached.keys.any { it in downstream }) return blocked("Retry node already has completed successors, please rerun the whole workflow and check side effects")
        if (nodes.keys.all { it in cached || state.context.nodeOutputs[it]?.status == NodeRunStatus.SKIPPED })
            return blocked("All nodes already have results; no steps left to continue")
        return WorkflowRecoveryPlan(cached, retry, nodes.keys - cached.keys)
    }
}
