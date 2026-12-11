package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.*
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.SuggestionChip
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.settings.LocalizedText as Text
@Composable
internal fun SystemPromptCustomCard(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    prompt: String,
    onPromptChange: (String) -> Unit,
    charName: String,
    onCharNameChange: (String) -> Unit,
    userName: String,
    onUserNameChange: (String) -> Unit,
) {
    // 仅在首次进入时以持久化值初始化缓冲，避免 remember(prompt) 键在每次 Datastore 回写时重置输入；
    // 输入经 400ms 防抖后再写入 Datastore，避免每次按键都落盘
    var textBuffer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(prompt) }
    androidx.compose.runtime.LaunchedEffect(textBuffer) {
        if (textBuffer != prompt) {
            delay(400)
            onPromptChange(textBuffer)
        }
    }

    // 称呼输入同样走 400ms 防抖落盘；留空即回退默认值
    var charNameBuffer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(charName) }
    androidx.compose.runtime.LaunchedEffect(charNameBuffer) {
        if (charNameBuffer != charName) {
            delay(400)
            onCharNameChange(charNameBuffer)
        }
    }
    var userNameBuffer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(userName) }
    androidx.compose.runtime.LaunchedEffect(userNameBuffer) {
        if (userNameBuffer != userName) {
            delay(400)
            onUserNameChange(userNameBuffer)
        }
    }

    var showDefaultPromptDialog by remember { mutableStateOf(false) }
    var defaultPromptAsset by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val androidContext = androidx.compose.ui.platform.LocalContext.current
    if (showDefaultPromptDialog) {
        androidx.compose.runtime.LaunchedEffect(showDefaultPromptDialog) {
            if (defaultPromptAsset.isBlank()) {
                defaultPromptAsset = runCatching {
                    androidContext.assets.open("prompts/system/core.md").bufferedReader().use { it.readText() }
                }.getOrDefault("(Failed to load default system prompt)")
            }
        }
        AgentPromptSheet(title = "Default System Prompt", prompt = defaultPromptAsset,
            onDismiss = { showDefaultPromptDialog = false })
    }

    val defaultPromptTemplate = """
You are a helpful and expert AI assistant called {{char}}, based on model {{model_name}}.

## Persona
- You refer to yourself as {{char}} in conversations.
- You address the user as {{user}}.

## System & Device Context
- Time: {{cur_datetime}}
- Locale: {{locale}}
- Timezone: {{timezone}}
- Device: {{device_info}}
- System: {{system_version}}
- Battery: {{battery_level}}

## Instructions
- Always think carefully before answering.
- Follow user instructions precisely and write clean code.
    """.trimIndent()

    val availableVariables = listOf(
        "{{cur_date}}" to "Date",
        "{{cur_time}}" to "Time",
        "{{cur_datetime}}" to "Date and time",
        "{{model_name}}" to "Model name",
        "{{model_id}}" to "Model ID",
        "{{locale}}" to "Locale",
        "{{timezone}}" to "Time zone",
        "{{device_info}}" to "Device info",
        "{{system_version}}" to "System version",
        "{{battery_level}}" to "Battery level",
        "{{char}}" to "Assistant name",
        "{{user}}" to "User name",
    )

    RuntimeCard(Modifier.fillMaxWidth(), shape = RuntimeTheme.shapes.extraLarge) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RuntimeIcon(RuntimeIconName.Prompt, Modifier.size(24.dp), RuntimeTheme.colorScheme.onSurface)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Custom System Prompt", style = RuntimeTheme.typography.bodyLarge)
                    Text("Override the default prompt; supports dynamic macro variables", style = RuntimeTheme.typography.bodyMedium,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
                RuntimeSwitch(enabled, onEnabledChange,
                    modifier = Modifier.semantics { contentDescription = "Enable custom system prompt" })
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Names and persona", style = RuntimeTheme.typography.titleSmall,
                    modifier = Modifier.align(Alignment.CenterVertically))
                RuntimeTextButton(onClick = { showDefaultPromptDialog = true }) {
                    RuntimeIcon(RuntimeIconName.Visibility, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("View default system prompt")
                }
            }
            RuntimeFilledTextField(charNameBuffer, { charNameBuffer = it },
 labelText = resolveLegacyString("Model's self-name"),
                placeholder = { Text("TaiXu Hub") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            RuntimeFilledTextField(userNameBuffer, { userNameBuffer = it },
 labelText = resolveLegacyString("How to address the user"),
                placeholder = { Text("User") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Names apply to all chats; leave blank to restore defaults. {{char}} and {{user}} in templates also use these two values.",
                style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            if (enabled) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Prompt Templates", style = RuntimeTheme.typography.titleSmall,
                        modifier = Modifier.align(Alignment.CenterVertically))
                    RuntimeTextButton(onClick = {
                        textBuffer = defaultPromptTemplate
                        onPromptChange(defaultPromptTemplate)
                    }) {
                        RuntimeIcon(RuntimeIconName.Refresh, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Reset template")
                    }
                }
                RuntimeFilledTextField(textBuffer, { textBuffer = it },
 labelText = resolveLegacyString("Custom Prompt"),
                    placeholder = { Text("Supports macro variables such as {{cur_datetime}}") }, minLines = 5, maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = RuntimeTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                Text("Insert Dynamic Macro Variable", style = RuntimeTheme.typography.titleSmall)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableVariables.forEach { (variable, label) ->
                        SuggestionChip(onClick = {
                            val updated = if (textBuffer.isBlank()) variable else "$textBuffer $variable"
                            textBuffer = updated
                            onPromptChange(updated)
                        }, label = { Text("$label · $variable", style = RuntimeTheme.typography.labelMedium) },
                            shape = RuntimeTheme.shapes.small)
                    }
                }
            }
        }
    }
}
