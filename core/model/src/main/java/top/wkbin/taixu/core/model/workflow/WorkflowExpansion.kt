package top.wkbin.taixu.core.model.workflow

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
data class WorkflowExpansion(val nodes: List<WorkflowNode>, val edges: List<WorkflowEdge>)

/** Append-only proposals: no definition metadata, existing node, or existing edge can be changed. */
object WorkflowExpansions {
    const val SOURCE_KEY = "expansionResultNode"
    const val MAX_DEPTH = 4
    private val json = Json { encodeDefaults = true }
    private val allowed = WorkflowNodeType.entries.toSet() - setOf(WorkflowNodeType.TRIGGER,
        WorkflowNodeType.PROCESS_SERVICE, WorkflowNodeType.HOST_ACTION)

    fun decode(result: JsonObject): WorkflowExpansion {
        require(result.toString().length <= 65_536) { "Graph expansion proposal exceeds 64 KiB" }
        return json.decodeFromJsonElement(WorkflowExpansion.serializer(), result)
    }

    fun encode(patch: WorkflowExpansion): String = json.encodeToString(WorkflowExpansion.serializer(), patch)

    /** Namespaces are append-only; a nested approval always lives under its parent approval ID. */
    fun depth(definition: WorkflowDefinition, anchorId: String): Int = 1 + definition.nodes.count {
        SOURCE_KEY in it.config && anchorId.startsWith("${it.id}.")
    }

    fun append(definition: WorkflowDefinition, anchorId: String, patch: WorkflowExpansion): WorkflowDefinition {
        val anchor = definition.nodes.singleOrNull { it.id == anchorId }
        require(anchor?.type == WorkflowNodeType.HUMAN_APPROVAL && !anchor.config[SOURCE_KEY].isNullOrBlank()) { "Graph expansion must come from a manual approval node with a configured result source" }
        val depth = depth(definition, anchorId)
        require(depth <= MAX_DEPTH) { "Dynamic graph expansion allows at most $MAX_DEPTH levels" }
        require(encode(patch).length <= 65_536) { "Graph expansion proposal exceeds 64 KiB" }
        require(patch.nodes.size in 1..32 && patch.edges.size in 1..128) { "Each expansion requires 1–32 nodes and 1–128 edges" }
        require(definition.nodes.size + patch.nodes.size <= 256 && definition.edges.size + patch.edges.size <= 1024) { "Expanded workflow exceeds capacity limits" }
        val existing = definition.nodes.map { it.id }.toSet()
        val added = patch.nodes.map { it.id }.toSet()
        require(patch.nodes.all { it.id !in existing && it.id.startsWith("$anchorId.") &&
            it.id.removePrefix("$anchorId.").matches(Regex("[A-Za-z0-9_-]{1,64}")) }) { "New node IDs must use the approval node ID plus a dot as prefix, and must not reuse existing IDs" }
        require(patch.nodes.all { it.type in allowed }) { "Graph expansion does not support triggers, managed processes or host actions" }
        patch.nodes.filter { SOURCE_KEY in it.config }.forEach { next ->
            require(depth < MAX_DEPTH) { "Level $MAX_DEPTH can only append normal steps and cannot create another expansion approval" }
            require(next.type == WorkflowNodeType.HUMAN_APPROVAL && next.config[SOURCE_KEY] in added) { "Next-stage expansion approval must reference a result source within the same proposal" }
        }
        require(patch.edges.all { it.toNodeId in added && (it.fromNodeId in added ||
            it.fromNodeId == anchorId && it.fromPort == "success" && it.conditionExpression.isNullOrBlank()) }) { "New edges can only connect new nodes, and the entry must come from the approval node's success port" }
        val reachable = mutableSetOf(anchorId)
        var changed: Boolean
        do {
            changed = false
            patch.edges.forEach { if (it.fromNodeId in reachable && reachable.add(it.toNodeId)) changed = true }
        } while (changed)
        require(added.all { it in reachable }) { "All new nodes must be reachable from the approval node" }
        val expanded = definition.copy(nodes = definition.nodes + patch.nodes, edges = definition.edges + patch.edges)
        val issues = WorkflowValidator.validate(expanded)
        require(issues.isEmpty()) { issues.joinToString { it.message } }
        return expanded
    }

    /** Replay approvals to verify that the persisted graph has exactly the approved additions. */
    fun validateHistory(state: WorkflowRuntimeState) {
        val expansions = state.journal.filter { it.expansion != null }
        if (expansions.isEmpty()) {
            require(state.baseDefinition == null) { "Expansion history is missing approval records" }
            return
        }
        var graph = requireNotNull(state.baseDefinition) { "Expansion history is missing the original definition" }
        val applied = mutableSetOf<String>()
        val outputs = mutableMapOf<String, NodeExecutionOutput>()
        state.journal.forEach { entry ->
            require(graph.nodes.any { it.id == entry.nodeId }) { "Node already had execution records before expansion was confirmed" }
            if (entry.expansion == null) {
                entry.output?.let { outputs[entry.nodeId] = it }
                return@forEach
            }
            require(entry.kind == WorkflowJournalKind.SETTLED && entry.output?.status == NodeRunStatus.SUCCESS && applied.add(entry.nodeId)) { "Expansion approval record is invalid or duplicated" }
            val source = graph.nodes.single { it.id == entry.nodeId }.config.getValue(SOURCE_KEY)
            val proposal = outputs[source]
            require(proposal?.status == NodeRunStatus.SUCCESS && proposal.structuredResult?.let(::decode) == entry.expansion) { "Approval record does not match the result source proposal" }
            graph = append(graph, entry.nodeId, requireNotNull(entry.expansion))
            outputs[entry.nodeId] = requireNotNull(entry.output)
        }
        require(graph == state.definition) { "Historical definition does not match the confirmed expansion" }
    }
}
