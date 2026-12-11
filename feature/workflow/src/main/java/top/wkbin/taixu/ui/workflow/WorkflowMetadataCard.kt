package top.wkbin.taixu.ui.workflow

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.model.workflow.WorkflowDefinition
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton

internal fun updatedWorkflowMetadata(definition: WorkflowDefinition, name: String, description: String,
    category: String, maxParallelNodes: Int): WorkflowDefinition {
    require(maxParallelNodes in 1..8) { "Max execution concurrency must be between 1–8" }
    return definition.copy(name = name, description = description, category = category,
        maxParallelNodes = maxParallelNodes, updatedAt = System.currentTimeMillis())
}

@Composable
internal fun WorkflowMetadataCard(state: WorkflowEditorUiState, onApply: (String, String, String, Int) -> Unit) {
    var name by remember(state.definition.id, state.definition.name) { mutableStateOf(state.definition.name) }
    var description by remember(state.definition.id, state.definition.description) { mutableStateOf(state.definition.description) }
    var category by remember(state.definition.id, state.definition.category) { mutableStateOf(state.definition.category) }
    var parallel by remember(state.definition.id, state.definition.maxParallelNodes) { mutableStateOf(state.definition.maxParallelNodes.toString()) }
    var expanded by remember { mutableStateOf(false) }
    val parallelValue = parallel.toIntOrNull()?.takeIf { it in 1..8 }

    RuntimeCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Text("Workflow info", style = RuntimeTheme.typography.titleSmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(if (expanded) "Collapse" else "Modified", style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.primary)
            }
            WorkflowExportButton(state.definition, state.isDirty)
            if (expanded) {
                RuntimeFilledTextField(name, { name = it },
 labelText = "Workflow name", singleLine = true, modifier = Modifier.fillMaxWidth())
                RuntimeFilledTextField(category, { category = it },
 labelText = "Category", singleLine = true, modifier = Modifier.fillMaxWidth())
                RuntimeFilledTextField(description, { description = it },
 labelText = "Description", minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                RuntimeFilledTextField(parallel, { parallel = it },
 labelText = "Max parallel execution (1–8)",
                    supportingText = { Text(if (parallelValue == null) "Please enter an integer from 1–8" else "Manual approval nodes don't count toward the limit; set to 1 to run regular nodes serially.") },
                    isError = parallelValue == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                RuntimeOutlinedButton(enabled = parallelValue != null, onClick = { parallelValue?.let { onApply(name, description, category, it) } },
                    modifier = Modifier.align(Alignment.End)) { Text("Apply info") }
            } else {
                Text("${state.definition.name} · [${state.definition.category}] · max parallel ${state.definition.maxParallelNodes}",
                    style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
