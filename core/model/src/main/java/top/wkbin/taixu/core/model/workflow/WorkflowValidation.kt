package top.wkbin.taixu.core.model.workflow

data class WorkflowValidationIssue(val field: String, val message: String)

object WorkflowValidator {
    fun validate(definition: WorkflowDefinition): List<WorkflowValidationIssue> {
        val issues = mutableListOf<WorkflowValidationIssue>()
        if (definition.id.isBlank()) issues += WorkflowValidationIssue("id", "Workflow ID cannot be empty")
        if (definition.name.isBlank()) issues += WorkflowValidationIssue("name", "Workflow name cannot be empty")
        if (definition.maxParallelNodes !in 1..8) issues += WorkflowValidationIssue("maxParallelNodes", "Max execution concurrency must be between 1–8")
        if (definition.nodes.isEmpty()) issues += WorkflowValidationIssue("nodes", "A workflow needs at least one node")

        val nodeIds = definition.nodes.map { it.id }
        if (nodeIds.size != nodeIds.distinct().size) {
            issues += WorkflowValidationIssue("nodes", "Node IDs must be unique")
        }
        definition.nodes.forEach { node ->
            if (node.type == WorkflowNodeType.PLUGIN_ACTION &&
                (node.config["plugin"].orEmpty().matches(Regex("[a-z][a-z0-9]*(?:\\.[a-z][a-z0-9-]*)+")) != true ||
                    !node.config["extension"].orEmpty().matches(Regex("[a-z][a-z0-9]*(?:[.-][a-z0-9]+)*")))) {
                issues += WorkflowValidationIssue("nodes.${node.id}.config", "Plugin action requires valid plugin and extension identity")
            }
            if (node.type == WorkflowNodeType.HUMAN_APPROVAL) {
                WorkflowApprovalTimeout.validationError(node.config[WorkflowApprovalTimeout.CONFIG_KEY])?.let {
                    issues += WorkflowValidationIssue("nodes.${node.id}.config.timeoutSeconds", it)
                }
            }
            node.config[WorkflowExpansions.SOURCE_KEY]?.let { source ->
                val sourceNode = definition.nodes.singleOrNull { it.id == source }
                if (node.type != WorkflowNodeType.HUMAN_APPROVAL || sourceNode?.type !in setOf(WorkflowNodeType.AGENT_INFERENCE, WorkflowNodeType.SUBAGENT_DELEGATE) ||
                    sourceNode?.config?.get(WorkflowResultSchema.CONFIG_KEY).isNullOrBlank() ||
                    definition.edges.none { it.fromNodeId == source && it.toNodeId == node.id && it.fromPort == "success" && it.conditionExpression.isNullOrBlank() }) {
                    issues += WorkflowValidationIssue("nodes.${node.id}.expansionResultNode", "Expansion approval must connect directly via a success edge to an Agent result source with resultSchema")
                }
                if (node.config["requestedVariables"].orEmpty().isNotBlank()) issues += WorkflowValidationIssue("nodes.${node.id}", "Expansion approval cannot modify variables at the same time")
            }
            node.config[WorkflowResultSchema.CONFIG_KEY]?.let { raw ->
                val error = if (node.type !in setOf(WorkflowNodeType.AGENT_INFERENCE, WorkflowNodeType.SUBAGENT_DELEGATE))
                    "Only Agent nodes support resultSchema"
                else runCatching { WorkflowResultSchema.parse(raw) }.exceptionOrNull()?.message
                error?.let { issues += WorkflowValidationIssue("nodes.${node.id}.resultSchema", it) }
            }
            if (node.id.isBlank()) issues += WorkflowValidationIssue("nodes", "Node ID cannot be empty")
            if (node.title.isBlank()) issues += WorkflowValidationIssue("nodes.${node.id}.title", "Node title cannot be empty")
            if (node.timeoutSeconds !in 1..3600) {
                issues += WorkflowValidationIssue("nodes.${node.id}.timeoutSeconds", "Timeout must be between 1–3600 seconds")
            }
            if (node.type == WorkflowNodeType.CONDITION_BRANCH) {
                val expression = node.config["expression"] ?: node.config["condition"]
                WorkflowConditionEvaluator.validationError(expression)?.let { message ->
                    issues += WorkflowValidationIssue("nodes.${node.id}.expression", message)
                }
            }
            if (node.type == WorkflowNodeType.HOST_ACTION) {
                issues += VirtualScreenWorkflowValidation.issues(node)
                val action = node.config["action"].orEmpty().ifBlank { "status" }
                val def = HostWorkflowActions.find(action)
                if (def == null && node.config["command"].isNullOrBlank()) {
                    issues += WorkflowValidationIssue(
                        "nodes.${node.id}.action",
                        "Unknown host action: $action (use a known action instead, or provide command as an escape hatch)",
                    )
                }
                def?.fields?.filter { it.required }?.forEach { field ->
                    val missing = if (action == "virtual_screen_input_text" && field.key == "text")
                        node.config[field.key].isNullOrEmpty() else node.config[field.key].isNullOrBlank()
                    if (missing) {
                        issues += WorkflowValidationIssue(
                            "nodes.${node.id}.${field.key}",
                            "Host action \"${def.label}\" is missing required parameter: ${field.label}",
                        )
                    }
                }
            }
            if (node.type == WorkflowNodeType.DELAY) {
                val seconds = node.config["seconds"] ?: node.config["delaySeconds"]
                if (seconds != null && !seconds.contains("\${") &&
                    seconds.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..600.0 } != true) {
                    issues += WorkflowValidationIssue("nodes.${node.id}.seconds", "Wait seconds must be between 0–600")
                }
                node.config["milliseconds"]?.takeUnless { it.contains("\${") }?.let { raw ->
                    if (raw.toLongOrNull()?.let { it in 0L..600_000L } != true) {
                        issues += WorkflowValidationIssue("nodes.${node.id}.milliseconds", "Wait milliseconds must be an integer of 0–600000")
                    }
                }
            }
        }

        val known = nodeIds.toSet()
        val edgeIds = definition.edges.map { it.id }
        if (edgeIds.size != edgeIds.distinct().size) {
            issues += WorkflowValidationIssue("edges", "Connection IDs must be unique")
        }
        definition.edges.forEach { edge ->
            if (edge.id.isBlank()) issues += WorkflowValidationIssue("edges", "Connection ID cannot be empty")
            if (edge.fromNodeId !in known || edge.toNodeId !in known) {
                issues += WorkflowValidationIssue("edges.${edge.id}", "Edge references a nonexistent node")
            }
            if (edge.fromNodeId == edge.toNodeId) {
                issues += WorkflowValidationIssue("edges.${edge.id}", "A node cannot connect to itself")
            }
            WorkflowEdgeCondition.validationError(edge)?.let { message ->
                issues += WorkflowValidationIssue("edges.${edge.id}.condition", message)
            }
        }

        if (known.isNotEmpty() && containsCycle(definition)) {
            issues += WorkflowValidationIssue("edges", "Workflow must be an acyclic graph (DAG)")
        }
        return issues
    }

    private fun containsCycle(definition: WorkflowDefinition): Boolean {
        val indegree = definition.nodes.associate { it.id to 0 }.toMutableMap()
        val outgoing = definition.edges.groupBy { it.fromNodeId }
        definition.edges.forEach { edge ->
            if (edge.toNodeId in indegree && edge.fromNodeId in indegree) {
                indegree[edge.toNodeId] = (indegree[edge.toNodeId] ?: 0) + 1
            }
        }
        val ready = ArrayDeque(indegree.filterValues { it == 0 }.keys)
        var visited = 0
        while (ready.isNotEmpty()) {
            val id = ready.removeFirst()
            visited++
            outgoing[id].orEmpty().forEach { edge ->
                if (edge.toNodeId in indegree) {
                    val next = (indegree[edge.toNodeId] ?: 1) - 1
                    indegree[edge.toNodeId] = next
                    if (next == 0) ready.add(edge.toNodeId)
                }
            }
        }
        return visited != definition.nodes.size
    }
}
