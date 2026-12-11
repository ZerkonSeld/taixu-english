package top.wkbin.taixu.ui.workflow

import android.content.ClipData
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.model.workflow.WorkflowDefinition
import top.wkbin.taixu.core.model.workflow.WorkflowDefinitionExport
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton

@Composable
internal fun WorkflowExportButton(definition: WorkflowDefinition, isDirty: Boolean) {
    var snapshot by remember { mutableStateOf<Pair<WorkflowDefinition, Boolean>?>(null) }
    RuntimeOutlinedButton(onClick = { snapshot = definition to isDirty }, modifier = Modifier.fillMaxWidth()) { Text("Export JSON", maxLines = 1) }
    snapshot?.let { (source, dirty) -> WorkflowExportDialog(source, dirty, onDismiss = { snapshot = null }) }
}

@Composable
private fun WorkflowExportDialog(definition: WorkflowDefinition, isDirty: Boolean, onDismiss: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var raw by remember(definition) { mutableStateOf<String?>(null) }
    var error by remember(definition) { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(definition) {
        val result = withContext(Dispatchers.Default) { runCatching { WorkflowDefinitionExport.encode(definition) } }
        raw = result.getOrNull()
        error = result.exceptionOrNull()?.message
    }
    RuntimeAlertDialog(onDismissRequest = onDismiss, title = { Text("Export Workflow JSON") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isDirty) "Exports the currently applied edit draft, including unsaved changes." else "Exports the Workflow definition in the current editor.")
            Text("The JSON contains node configuration and default variables; you can review it here before copying. Importing it again creates a new manual Workflow.", style = RuntimeTheme.typography.bodySmall)
            raw?.let { text ->
                Text("${definition.nodes.size} nodes · ${definition.edges.size} connections · ${text.length} characters", style = RuntimeTheme.typography.labelSmall)
                RuntimeFilledTextField(value = text.take(24_000), onValueChange = {}, readOnly = true,
                    labelText = "JSON preview", minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth())
                if (text.length > 24_000) Text("The preview shows the first 24000 characters; \"Copy full JSON\" copies everything.", style = RuntimeTheme.typography.bodySmall)
            }
            if (raw == null && error == null) Text("Generating…", style = RuntimeTheme.typography.bodySmall)
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall) }
            if (copied) Text("Full JSON copied", style = RuntimeTheme.typography.bodySmall)
            WorkflowSaveDocumentButton(raw, definition.name)
        }
    }, dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Close", maxLines = 1) } }, confirmButton = {
        RuntimeTextButton(enabled = raw != null && !copying, onClick = {
            val text = raw ?: return@RuntimeTextButton
            copying = true
            scope.launch {
                try {
                    val clip = ClipData.newPlainText("workflow_definition", text).apply {
                        description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                    }
                    clipboard.setClipEntry(ClipEntry(clip))
                    copied = true
                    error = null
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { error = "Copy failed, please try again" }
                finally { copying = false }
            }
        }) { Text(if (copying) "Copying" else "Copy full JSON", maxLines = 1) }
    })
}
