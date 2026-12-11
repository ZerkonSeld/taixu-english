package top.wkbin.taixu.ui.settings

import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.model.QuickPhrase
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun QuickPhraseEditorDialog(
    phrase: QuickPhrase?,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String, String, String?, Boolean) -> Unit,
) {
    var title by rememberSaveable(phrase?.id) { mutableStateOf(phrase?.title.orEmpty()) }
    var description by rememberSaveable(phrase?.id) { mutableStateOf(phrase?.description.orEmpty()) }
    var content by rememberSaveable(phrase?.id) { mutableStateOf(phrase?.content.orEmpty()) }
    var iconName by rememberSaveable(phrase?.id) { mutableStateOf(phrase?.iconName ?: "Play") }
    var targetProjectType by rememberSaveable(phrase?.id) { mutableStateOf(phrase?.targetProjectType) }
    val isEnabled = phrase?.isEnabled ?: true
    val valid = title.isNotBlank() && content.isNotBlank()
    val iconOptions = listOf(
        "Play" to "Run", "Check" to "Inspect", "Alert" to "Reminder", "Code" to "Code",
        "Plus" to "Added", "Package" to "Component", "Search" to "Search", "Brain" to "Think", "Bot" to "Agent",
        "Chat" to "Chat", "Refresh" to "Refresh", "Terminal" to "Terminal", "Tool" to "Tools",
    )
    RuntimeSelectionSheet(
        title = if (phrase == null) "New Quick Phrase" else "Edit Quick Phrase",
        onDismissRequest = onDismiss,
        actions = {
            RuntimeActionRow(modifier = Modifier.fillMaxWidth(), spacing = RuntimeSpacing.dialogActionGap, scrollable = true) {
                RuntimeTextButton(onDismiss) { Text("Cancel") }
                RuntimeButton(
                    onClick = {
                        if (valid) onSave(phrase?.id, title, content, description, iconName, targetProjectType, isEnabled)
                    },
                    enabled = valid,
                ) { Text("Save") }
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RuntimeFilledTextField(
                title,
                { title = it },
                labelText = resolveLegacyString("Phrase title"),
                placeholder = { Text("e.g. Run Code / Code Review") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            RuntimeFilledTextField(
                description,
                { description = it },
                labelText = resolveLegacyString("Short description (optional)"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            RuntimeFilledTextField(
                content,
                { content = it },
                labelText = resolveLegacyString("Prompt / Command template"),
                placeholder = { Text("Enter the prompt or command to insert") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            // 分段：标题贴近芯片，两段之间用外层 16.dp 拉开。
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Applicable project types", style = RuntimeTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        null to "General",
                        "ANDROID" to "Android",
                        "FLUTTER" to "Flutter",
                        "REVERSE" to "Reverse Engineering",
                    ).forEach { (key, label) ->
                        RuntimeFilterChip(
                            selected = targetProjectType == key,
                            onClick = { targetProjectType = key },
                            label = { Text(label) },
                            shape = RuntimeTheme.shapes.small,
                        )
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Choose Icon", style = RuntimeTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    iconOptions.forEach { (key, label) ->
                        RuntimeFilterChip(
                            selected = iconName == key,
                            onClick = { iconName = key },
                            label = { Text(label) },
                            leadingIcon = { RuntimeIcon(parseIconName(key), Modifier.size(18.dp)) },
                            shape = RuntimeTheme.shapes.small,
                        )
                    }
                }
            }
        }
    }
}
