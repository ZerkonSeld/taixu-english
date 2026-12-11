package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSwitch as Switch
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.RuntimeSettingsScaffold
import top.wkbin.taixu.ui.theme.semanticColors
import top.wkbin.taixu.ui.components.SectionHeader
import top.wkbin.taixu.core.model.EnvironmentVariable
import top.wkbin.taixu.core.model.RuntimeState
@Composable
fun EnvironmentVariableSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val entries by viewModel?.environmentVariables?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val values by viewModel?.environmentValues?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val effectiveEntries by viewModel?.effectiveEnvironment?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val privacyMode by viewModel?.environmentPrivacyMode?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val loading by viewModel?.environmentLoading?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val error by viewModel?.environmentError?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val activeDistroId by viewModel?.activeDistroId?.collectAsStateWithLifecycle() ?: previewStateOf("ubuntu")
    val runtimeState by viewModel?.runtimeState?.collectAsStateWithLifecycle() ?: previewStateOf(RuntimeState.Ready)
    // 对象状态仅保存可 Bundle 化的字段，旋转后按 key/entry 恢复
    var showEditor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var editingKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var editorInitialKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var editorInitialValue by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var deleteKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val editing = editingKey?.let { key -> entries.firstOrNull { it.id == key } }
    val showDelete = deleteKey?.let { key -> entries.firstOrNull { it.id == key } }

    fun openEnvironmentEditor(
        entry: EnvironmentVariable?,
        key: String,
        value: String,
    ) {
        viewModel?.clearEnvironmentError()
        editingKey = entry?.id
        editorInitialKey = key
        editorInitialValue = value
        showEditor = true
    }

    if (showEditor) {
        EnvironmentVariableEditor(
            entry = editing,
            initialKey = editorInitialKey,
            currentValue = editorInitialValue,
            error = error,
            onDismiss = {
                viewModel?.clearEnvironmentError()
                showEditor = false
                editingKey = null
            },
            onSave = { key, value, note ->
                if (editing == null) viewModel?.addEnvironmentVariable(key, value, note) { if (it) { showEditor = false } }
                else viewModel?.updateEnvironmentVariable(editing.id, key, value, note) { if (it) { showEditor = false; editingKey = null } }
            },
        )
    }
    showDelete?.let { entry ->
        RuntimeAlertDialog(
            onDismissRequest = { deleteKey = null },
            title = { Text("Delete environment variable") },
            text = { Text("Delete ${entry.key}?") },
            confirmButton = { TextButton(onClick = { viewModel?.deleteEnvironmentVariable(entry.id); deleteKey = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteKey = null }) { Text("Cancel") } },
        )
    }

    RuntimeSettingsScaffold(
        title = "Environment variables", onBack = onBack,
        actions = {
            IconButton(onClick = { viewModel?.refreshEnvironmentVariables() }, contentDescription = "Refresh environment variables", enabled = !loading && runtimeState is RuntimeState.Ready) {
                RuntimeIcon(RuntimeIconName.Refresh)
            }
            IconButton(onClick = { openEnvironmentEditor(null, "", "") }, contentDescription = "Add environment variable", enabled = !loading && runtimeState is RuntimeState.Ready) {
                RuntimeIcon(RuntimeIconName.Plus)
            }
        },
    ) {
        item {
            PreferenceSurface {
                SettingsRow(
                    icon = RuntimeIconName.Shield,
                    title = "Agent privacy masking",
                    subtitle = "Only masks variable values sent to the Agent and written into conversations; this page still shows plain text",
                    trailing = { Switch(checked = privacyMode, onCheckedChange = { arg0 -> viewModel?.setEnvironmentPrivacyMode(arg0) }) },
                )
            }
        }
        item {
            SettingsDetailCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = semanticColors().warningContainer,
                borderColor = RuntimeTheme.colorScheme.tertiary,
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    RuntimeIcon(RuntimeIconName.Alert, tint = semanticColors().warning)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Warning · Changing environment variables may cause runtime problems",
                            style = RuntimeTheme.typography.titleSmall,
                            color = semanticColors().onWarningContainer,
                        )
                        Text(
                            "Wrongly overriding variables such as JAVA_HOME, GRADLE_HOME or LANG may prevent the Terminal, Build tools or Plugins from starting. Only change variables whose purpose you clearly understand; TaiXu Runtime critical variables are force-protected.",
                            style = RuntimeTheme.typography.bodySmall,
                            color = semanticColors().onWarningContainer,
                        )
                    }
                }
            }
        }
        item {
            Text(
                "User variables are stored in /etc/profile.d of Linux $activeDistroId and take effect when the next command or Terminal session starts. Values are saved with restricted file permissions.",
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
        }
        error?.let { message ->
            item {
                SettingsDetailCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        message,
                        modifier = Modifier.padding(16.dp),
                        style = RuntimeTheme.typography.bodyMedium,
                        color = RuntimeTheme.colorScheme.error,
                    )
                }
            }
        }
        item {
            SectionHeader(
                title = "User variables",
                subtitle = "Editable TaiXu user configuration",
                trailing = { Text(entries.size.toString(), style = RuntimeTheme.typography.labelLarge, color = RuntimeTheme.colorScheme.onSurfaceVariant) },
            )
        }
        if (loading && entries.isEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        } else if (entries.isEmpty()) {
            item { SettingsDetailCard(modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("No user variables yet", style = RuntimeTheme.typography.titleMedium); Text("Tap + in the top-right corner to add", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant) } } }
        } else {
            items(entries, key = { it.id }) { entry ->
                SettingsDetailCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { openEnvironmentEditor(entry, entry.key, values[entry.key].orEmpty()) },
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.key,
                                style = RuntimeTheme.typography.titleMedium,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (entry.note.isNotBlank()) {
                                Text(
                                    entry.note,
                                    style = RuntimeTheme.typography.bodySmall,
                                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                values[entry.key].orEmpty().ifEmpty { "(empty value)" },
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { openEnvironmentEditor(entry, entry.key, values[entry.key].orEmpty()) }, contentDescription = "Edit ${entry.key}") { RuntimeIcon(RuntimeIconName.Edit) }
                        IconButton(onClick = { deleteKey = entry.id }, contentDescription = "Delete ${entry.key}") { RuntimeIcon(RuntimeIconName.Trash, tint = RuntimeTheme.colorScheme.error) }
                    }
                }
            }
        }
        item {
            SectionHeader(
                title = "Current effective environment",
                subtitle = "Variables and values actually visible to new commands",
                trailing = { Text(effectiveEntries.size.toString(), style = RuntimeTheme.typography.labelLarge, color = RuntimeTheme.colorScheme.onSurfaceVariant) },
            )
        }
        if (loading && effectiveEntries.isEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        } else if (effectiveEntries.isEmpty()) {
            item {
                SettingsDetailCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No readable Runtime environment", modifier = Modifier.padding(20.dp), color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            item {
                PreferenceSegments {
                    effectiveEntries.forEach { entry ->
                        val managedEntry = entries.firstOrNull { it.key == entry.key }
                        row {
                            SettingsRow(
                                icon = RuntimeIconName.Key,
                                title = entry.key,
                                subtitle = entry.value.ifEmpty { "(empty value)" },
                                onClick = {
                                    if (managedEntry == null) {
                                        openEnvironmentEditor(null, entry.key, entry.value)
                                    } else {
                                        openEnvironmentEditor(managedEntry, managedEntry.key, values[managedEntry.key].orEmpty())
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EnvironmentVariableEditor(
    entry: EnvironmentVariable?,
    initialKey: String,
    currentValue: String,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var key by androidx.compose.runtime.saveable.rememberSaveable(entry?.id, initialKey) { mutableStateOf(initialKey) }
    var value by androidx.compose.runtime.saveable.rememberSaveable(entry?.id, initialKey) { mutableStateOf(currentValue) }
    var note by androidx.compose.runtime.saveable.rememberSaveable(entry?.id, initialKey) { mutableStateOf(entry?.note.orEmpty()) }
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (entry != null) "Edit environment variable" else if (initialKey.isNotBlank()) "Configure environment variables" else "Add environment variable") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    RuntimeIcon(RuntimeIconName.Alert, Modifier.size(18.dp), RuntimeTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (entry == null && initialKey.isNotBlank()) {
                            "This overrides the current Linux value in the user configuration. A wrong setting may stop related commands from running."
                        } else {
                            "Changes affect newly started commands and Terminals. Please confirm the variable name and value are correct."
                        },
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.tertiary,
                    )
                }
                RuntimeFilledTextField(value = key, onValueChange = { key = it.uppercase() },
 labelText = resolveLegacyString("Name"), singleLine = true, modifier = Modifier.fillMaxWidth())
                RuntimeFilledTextField(value = value, onValueChange = { value = it },
 labelText = resolveLegacyString("Value"), singleLine = true, modifier = Modifier.fillMaxWidth())
                RuntimeFilledTextField(value = note, onValueChange = { note = it },
 labelText = resolveLegacyString("Note (optional)"), singleLine = true, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(key, value, note) }, enabled = key.isNotBlank() && (entry != null || value.isNotEmpty())) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
