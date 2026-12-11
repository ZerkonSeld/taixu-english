package top.wkbin.taixu.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.ui.components.*

/** Generate off the UI thread; failures leave the dialog open and never echo credential-bearing errors. */
@Composable
fun ModelExportDialog(
    title: String,
    subtitle: String,
    defaultFileName: String = "taixu_models_export.json",
    onDismiss: () -> Unit,
    onGenerateJson: suspend (includeKeys: Boolean) -> String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var includeKeys by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pendingFile by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val content = pendingFile
        pendingFile = null
        if (uri != null && content != null) {
            scope.launch {
                busy = true
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri) ?: error("Export destination unavailable")
                        output.bufferedWriter().use { it.write(content) }
                    }
                    Toast.makeText(context, "Export file saved successfully", Toast.LENGTH_SHORT).show()
                    onDismiss()
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (_: Exception) { failed = true
                } finally { busy = false }
            }
        }
    }
    fun generate(action: (String) -> Unit) {
        if (busy) return
        val credentials = includeKeys
        busy = true
        failed = false
        scope.launch {
            try {
                val content = withContext(Dispatchers.IO) { onGenerateJson(credentials) }
                check(content.isNotBlank())
                action(content)
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { failed = true
            } finally { busy = false }
        }
    }
    RuntimeSelectionSheet(title = title, subtitle = subtitle, onDismissRequest = onDismiss, dismissEnabled = !busy) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().toggleable(includeKeys, enabled = !busy,
                role = Role.Checkbox, onValueChange = { includeKeys = it }).heightIn(min = 80.dp).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RuntimeCheckbox(checked = includeKeys, enabled = !busy, onCheckedChange = null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Include API Key and custom request headers", style = RuntimeTheme.typography.bodyLarge)
                    Text(if (includeKeys) "Contains sensitive credentials; keep it safe and never share it publicly" else "API Keys and custom request headers are not exported by default",
                        style = RuntimeTheme.typography.bodyMedium,
                        color = if (includeKeys) RuntimeTheme.colorScheme.error else RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
            RuntimeCard(contentPadding = PaddingValues(0.dp), shape = RuntimeTheme.shapes.extraLarge,
                containerColor = RuntimeTheme.colorScheme.surfaceContainer) {
                SettingsRow(RuntimeIconName.Copy, "Copy JSON", "Copy config to clipboard", enabled = !busy, onClick = {
                    generate { content ->
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            ?: error("Clipboard unavailable")
                        clipboard.setPrimaryClip(ClipData.newPlainText("TaiXu Model Config", content))
                        Toast.makeText(context, "JSON config copied to clipboard", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                })
                SettingsRow(RuntimeIconName.Document, "Save as file", defaultFileName, enabled = !busy, onClick = {
                    generate { content -> pendingFile = content; createFile.launch(defaultFileName) }
                })
                SettingsRow(RuntimeIconName.OpenInNew, "System share", "Choose an app to share the config", enabled = !busy, onClick = {
                    generate { content ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "TaiXu Model Profiles")
                            putExtra(Intent.EXTRA_TEXT, content)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Model config"))
                        onDismiss()
                    }
                })
            }
            if (busy) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RuntimeCircularProgressIndicator(Modifier.size(24.dp))
                Text("Exporting config…", style = RuntimeTheme.typography.bodyMedium)
            }
            if (failed) Text("Export failed; check credentials, config and file access permissions and try again", color = RuntimeTheme.colorScheme.error,
                style = RuntimeTheme.typography.bodyMedium)
        }
    }
}
