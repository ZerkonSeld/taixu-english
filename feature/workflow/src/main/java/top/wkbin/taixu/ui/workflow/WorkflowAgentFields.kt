package top.wkbin.taixu.ui.workflow

import androidx.compose.foundation.layout.fillMaxWidth
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.wkbin.taixu.core.model.workflow.WorkflowResultSchema

@Composable
internal fun WorkflowAgentFields(config: MutableMap<String, String>, delegate: Boolean) {
    RuntimeFilledTextField(value = config["prompt"].orEmpty(), onValueChange = { config["prompt"] = it },
        labelText = if (delegate) "Subtask requirement (required)" else "Task requirement / prompt (required)",
        supportingText = { Text("Use \${previous.output} to reference upstream node output") },
        minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
    RuntimeFilledTextField(value = config["role"].orEmpty(), onValueChange = { config["role"] = it },
        labelText = "Agent role (optional)", singleLine = true, modifier = Modifier.fillMaxWidth())
    if (!delegate) RuntimeFilledTextField(value = config["modelId"].orEmpty(), onValueChange = { config["modelId"] = it },
        labelText = "Fixed model config ID (optional)", supportingText = { Text("Leave empty to use the WORKFLOW_MODEL_ID chosen at Runtime") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    RuntimeFilledTextField(value = config[WorkflowResultSchema.CONFIG_KEY].orEmpty(), onValueChange = {
        if (it.isBlank()) config.remove(WorkflowResultSchema.CONFIG_KEY) else config[WorkflowResultSchema.CONFIG_KEY] = it
    },
 labelText = "Structured result JSON Schema (optional)",
        supportingText = { Text("Dynamic graph expansion must declare nodes and edges; see the Workflow docs for details and examples.") },
        minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth())
}
