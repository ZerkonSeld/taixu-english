package top.wkbin.taixu.ui.workflow

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.model.workflow.WorkflowDefinition
import top.wkbin.taixu.core.model.workflow.WorkflowDefinitionImport
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun WorkflowCatalogEntry(onCreate: () -> Unit, onImport: (WorkflowDefinition) -> Unit) {
    var importing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Orchestrate Build, diagnostics, reverse engineering and Git operations into an observable, pausable DAG.",
            style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
        RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
            RuntimeButton(onClick = onCreate, modifier = Modifier) { Text("create", maxLines = 1) }
            RuntimeOutlinedButton(onClick = { importing = true }, modifier = Modifier) { Text("Import JSON", maxLines = 1) }
        }
    }
    if (importing) WorkflowImportDialog(onDismiss = { importing = false }, onImport = { definition ->
        importing = false
        onImport(definition)
    })
}

@Composable
private fun WorkflowImportDialog(onDismiss: () -> Unit, onImport: (WorkflowDefinition) -> Unit) {
    var raw by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<WorkflowDefinition?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var fileError by remember { mutableStateOf<String?>(null) }
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) reading = false
        else scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    val coroutine = currentCoroutineContext()
                    coroutine.ensureActive()
                    val stream = resolver.openInputStream(uri) ?: error("Cannot open the selected JSON file")
                    WorkflowDocumentTransfer.read(stream) { coroutine.ensureActive() }
                }
                require(text.isNotBlank()) { "JSON file is empty" }
                if (raw != text) {
                    preview = null
                    error = null
                    raw = text
                    checking = true
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { fileError = error.message ?: "Failed to read JSON file" }
            finally { reading = false }
        }
    }
    LaunchedEffect(raw) {
        val input = raw
        preview = null
        error = null
        if (input.isBlank()) { checking = false; return@LaunchedEffect }
        checking = true
        delay(250)
        val result = withContext(Dispatchers.Default) { runCatching { WorkflowDefinitionImport.parse(input) } }
        if (raw != input) return@LaunchedEffect
        preview = result.getOrNull()
        error = result.exceptionOrNull()?.message
        checking = false
    }
    RuntimeAlertDialog(onDismissRequest = onDismiss, title = { Text("Import Workflow JSON") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Select a UTF-8 JSON file or paste a full definition; after validation it opens in the editor as a new Workflow, then save and run it. Imports use manual trigger; node IDs and variable references are kept as-is.")
            RuntimeOutlinedButton(enabled = !reading, modifier = Modifier.fillMaxWidth(), onClick = {
                if (reading) return@RuntimeOutlinedButton
                reading = true
                fileError = null
                try { picker.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
                catch (_: Exception) { reading = false; fileError = "Cannot open the system file picker" }
            }) { Text(if (reading) "Reading…" else "Select JSON file", maxLines = 1) }
            RuntimeFilledTextField(value = raw, onValueChange = { if (!reading) { raw = it; preview = null; error = null; fileError = null; checking = it.isNotBlank() } },
                enabled = !reading,
 labelText = "Workflow JSON", minLines = 4, maxLines = 8, isError = error != null || fileError != null,
                modifier = Modifier.fillMaxWidth())
            if (checking) Text("Validating…", style = RuntimeTheme.typography.bodySmall)
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall) }
            fileError?.let { Text(it, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall) }
            preview?.let { Text("${it.name}\n${it.nodes.size} nodes · ${it.edges.size} connections · max parallel ${it.maxParallelNodes}",
                style = RuntimeTheme.typography.bodyMedium) }
        }
    }, dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel", maxLines = 1) } },
        confirmButton = { RuntimeTextButton(enabled = preview != null && !checking && !reading && fileError == null,
            onClick = { if (!checking && !reading && fileError == null) preview?.let(onImport) }) { Text("Import and edit", maxLines = 1) } })
}
