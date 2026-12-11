package top.wkbin.taixu.ui.settings

import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.settings.LocalizedText as Text
@Composable
internal fun AddSkillDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String, systemPrompt: String, command: String?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var prompt by rememberSaveable { mutableStateOf("") }
    var command by rememberSaveable { mutableStateOf("") }
    val valid = name.isNotBlank() && prompt.isNotBlank()
    RuntimeSelectionSheet(title = "Add custom Skill", onDismissRequest = onDismiss,
        actions = {
            RuntimeActionRow(modifier = Modifier.fillMaxWidth(), spacing = RuntimeSpacing.dialogActionGap, scrollable = true) {
                RuntimeTextButton(onDismiss) { Text("Cancel") }
                RuntimeButton(onClick = { if (valid) onConfirm(name, description, prompt, command) }, enabled = valid) {
                    Text("Add and enable")
                }
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap)) {
            RuntimeFilledTextField(name, { name = it },
 labelText = resolveLegacyString("Skill name"),
                placeholder = { Text("e.g. Rust compilation expert") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            RuntimeFilledTextField(description, { description = it },
 labelText = resolveLegacyString("Short description"),
                singleLine = true, modifier = Modifier.fillMaxWidth())
            RuntimeFilledTextField(command, { command = it },
 labelText = resolveLegacyString("Trigger command (optional)"),
                placeholder = { Text("e.g. /rust") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            RuntimeFilledTextField(prompt, { prompt = it },
 labelText = resolveLegacyString("System prompt rules"),
                minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth())
        }
    }
}
