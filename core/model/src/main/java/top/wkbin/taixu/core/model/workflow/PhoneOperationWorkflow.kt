package top.wkbin.taixu.core.model.workflow

data class PhoneWorkflowOperation(
    val action: String,
    val parameters: Map<String, String> = emptyMap(),
    val waitMs: Long = 0,
)

/** Builds a strict success-only chain. Input contents become editable run variables. */
object PhoneOperationWorkflow {
    fun create(id: String, name: String, operations: List<PhoneWorkflowOperation>): WorkflowDefinition {
        val variables = linkedMapOf<String, String>()
        var inputIndex = 0
        val nodes = buildList {
            add(WorkflowNode("start", WorkflowNodeType.TRIGGER, "Start"))
            add(WorkflowNode("screen", WorkflowNodeType.HOST_ACTION, "Create virtual display",
                config = mapOf("action" to "virtual_screen_ensure")))
            operations.forEachIndexed { index, operation ->
                val def = VirtualScreenWorkflowActions.all.firstOrNull { it.id == operation.action }
                    ?: error("Unsupported recorded action: ${operation.action}")
                require(operation.waitMs in 0..600_000) { "Wait time must be within 0–600000ms" }
                val parameters = operation.parameters.toMutableMap()
                if (operation.action in setOf("virtual_screen_set_text", "virtual_screen_input_text")) {
                    val key = "TEXT_${++inputIndex}"
                    variables[key] = parameters["text"].orEmpty()
                    parameters["text"] = "\${$key}"
                }
                val wait = if (operation.action == "virtual_screen_wait")
                    parameters["duration_ms"]?.toLongOrNull() ?: 1000 else 0
                require(wait in 0..600_000) { "Wait time must be within 0–600000ms" }
                add(WorkflowNode(
                    "step_${index + 1}", WorkflowNodeType.HOST_ACTION, "${index + 1}. ${def.label}",
                    config = parameters + mapOf("action" to operation.action, "wait_ms" to operation.waitMs.toString()),
                    timeoutSeconds = ((wait + operation.waitMs) / 1000 + 30).toInt(),
                    failurePolicy = FailurePolicy.ABORT,
                ))
            }
            add(WorkflowNode("done", WorkflowNodeType.TERMINAL_OUTPUT, "Action steps sent, please verify the page"))
        }
        return WorkflowLayout.arrange(WorkflowDefinition(
            id, name.trim().ifBlank { "Phone operation workflow" },
            description = "Generated from phone Model operation records. Taps, swipes, inputs and waits are all editable; replay requires the same app page, and input being sent does not mean the business action succeeded.",
            category = "Virtual display", nodes = nodes,
            edges = nodes.zipWithNext().mapIndexed { index, (from, to) ->
                WorkflowEdge("edge_$index", from.id, "success", to.id)
            },
            defaultVariables = variables,
        ))
    }
}
