package top.wkbin.taixu.ui.workflow

import androidx.compose.foundation.layout.fillMaxWidth
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.wkbin.taixu.core.model.workflow.WorkflowExpansions
import top.wkbin.taixu.core.model.workflow.WorkflowApprovalTimeout

@Composable
internal fun WorkflowApprovalFields(config: MutableMap<String, String>) {
    RuntimeFilledTextField(value = config[WorkflowApprovalTimeout.CONFIG_KEY].orEmpty(), onValueChange = {
        if (it.isBlank()) config.remove(WorkflowApprovalTimeout.CONFIG_KEY) else config[WorkflowApprovalTimeout.CONFIG_KEY] = it.trim()
    },
 labelText = "Approval wait limit (seconds, optional)",
        isError = WorkflowApprovalTimeout.validationError(config[WorkflowApprovalTimeout.CONFIG_KEY]) != null,
        supportingText = { Text("Leave empty for no limit; enter 1–3600 seconds, timeouts are handled by the failure policy. The generic node timeout does not apply to approval waits.") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    RuntimeFilledTextField(value = config["prompt"].orEmpty(), onValueChange = { config["prompt"] = it },
        labelText = "Approval confirmation note (required)", minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
    RuntimeFilledTextField(value = config[WorkflowExpansions.SOURCE_KEY].orEmpty(), onValueChange = {
        if (it.isBlank()) config.remove(WorkflowExpansions.SOURCE_KEY) else config[WorkflowExpansions.SOURCE_KEY] = it.trim()
    },
 labelText = "Dynamic expansion result source node ID (optional)",
        supportingText = { Text("When set, confirms this Agent's structured nodes/edges proposal; must be connected directly via a success edge.") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
}
