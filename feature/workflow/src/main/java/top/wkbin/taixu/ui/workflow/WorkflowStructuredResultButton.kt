package top.wkbin.taixu.ui.workflow

import android.content.ClipData
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import top.wkbin.taixu.ui.components.*

@Composable
internal fun WorkflowStructuredResultButton(result: JsonObject) {
    var snapshot by remember { mutableStateOf<JsonObject?>(null) }
    RuntimeOutlinedButton(onClick = { snapshot = result }, modifier = Modifier.fillMaxWidth()) {
        Text("View structured result", maxLines = 1)
    }
    snapshot?.let { source -> WorkflowStructuredResultDialog(source) { snapshot = null } }
}

@Composable
private fun WorkflowStructuredResultDialog(result: JsonObject, onDismiss: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var raw by remember(result) { mutableStateOf<String?>(null) }
    var pages by remember(result) { mutableStateOf(emptyList<String>()) }
    var page by remember(result) { mutableIntStateOf(0) }
    var error by remember(result) { mutableStateOf<String?>(null) }
    var copying by remember(result) { mutableStateOf(false) }
    var copied by remember(result) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(page) { scroll.scrollTo(0) }
    LaunchedEffect(result) {
        try {
            val document = withContext(Dispatchers.Default) {
                val text = WorkflowResultDocument.encode(result)
                text to WorkflowResultDocument.pages(text)
            }
            pages = document.second
            raw = document.first
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "Cannot generate result JSON" }
    }
    RuntimeAlertDialog(onDismissRequest = onDismiss, title = { Text("Structured result JSON") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Shows the result as of when the window was opened. Copy and save include the full JSON; the result file is for review and analysis, not a Workflow definition.", style = RuntimeTheme.typography.bodySmall)
            raw?.let { text ->
                Text("${text.length} characters · page ${page + 1} / ${pages.size}", style = RuntimeTheme.typography.labelSmall)
                RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                    RuntimeOutlinedButton(enabled = page > 0, onClick = { if (page > 0) page-- }, modifier = Modifier) { Text("Previous", maxLines = 1) }
                    RuntimeOutlinedButton(enabled = page < pages.lastIndex, onClick = { if (page < pages.lastIndex) page++ }, modifier = Modifier) { Text("Next", maxLines = 1) }
                }
                key(page) {
                    SelectionContainer { Text(pages[page], style = RuntimeTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                }
                WorkflowSaveDocumentButton(text, "workflow_result")
            }
            if (raw == null && error == null) Text("Generating…")
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall) }
            if (copied) Text("Full result JSON copied", style = RuntimeTheme.typography.bodySmall)
        }
    }, dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Close", maxLines = 1) } }, confirmButton = {
        RuntimeTextButton(enabled = raw != null && !copying, onClick = {
            if (copying) return@RuntimeTextButton
            val text = raw ?: return@RuntimeTextButton
            copying = true
            copied = false
            scope.launch {
                try {
                    val clip = ClipData.newPlainText("workflow_result", text).apply {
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
