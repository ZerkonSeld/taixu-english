package top.wkbin.taixu.ui.workflow

import top.wkbin.taixu.core.model.workflow.WorkflowNodeType

internal fun WorkflowNodeType.defaultTitle(): String = when (this) {
    WorkflowNodeType.PLUGIN_ACTION -> "Plugin action"
    WorkflowNodeType.TRIGGER -> "Trigger"
    WorkflowNodeType.BASH_COMMAND -> "Run command"
    WorkflowNodeType.PROCESS_SERVICE -> "Start service"
    WorkflowNodeType.AGENT_INFERENCE -> "Agent reasoning"
    WorkflowNodeType.SUBAGENT_DELEGATE -> "Delegate sub-Agent"
    WorkflowNodeType.TAIXU_BUILD -> "TaiXu Build"
    WorkflowNodeType.CONDITION_BRANCH -> "Conditional branch"
    WorkflowNodeType.HUMAN_APPROVAL -> "Manual approval"
    WorkflowNodeType.HOST_ACTION -> "Host action"
    WorkflowNodeType.DELAY -> "Delay"
    WorkflowNodeType.SET_VARIABLE -> "Set variables"
    WorkflowNodeType.TERMINAL_OUTPUT -> "Output result"
}

internal fun WorkflowNodeType.defaultConfig(): Map<String, String> = when (this) {
    WorkflowNodeType.PLUGIN_ACTION -> mapOf("plugin" to "taixu.harness", "extension" to "text-result", "arguments" to "{\"text\":\"Hello\"}")
    WorkflowNodeType.AGENT_INFERENCE -> mapOf(
        "prompt" to "Please analyze the following upstream result and give a clear conclusion:\n\${previous.output}",
    )
    WorkflowNodeType.SUBAGENT_DELEGATE -> mapOf(
        "taskName" to "Workflow subtask",
        "prompt" to "Please complete the following Task and return the result:\n\${previous.output}",
        "role" to "",
        "writePaths" to "",
    )
    WorkflowNodeType.HOST_ACTION -> mapOf("action" to "status")
    WorkflowNodeType.CONDITION_BRANCH -> mapOf("expression" to "exitCode == 0")
    WorkflowNodeType.DELAY -> mapOf("seconds" to "1")
    WorkflowNodeType.SET_VARIABLE -> mapOf("variables" to "EXAMPLE_KEY=example_value")
    else -> emptyMap()
}
