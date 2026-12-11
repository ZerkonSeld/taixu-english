package top.wkbin.taixu.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.datastore.LightweightAiConfig
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceSttConfigDialog(
    initial: LightweightAiConfig,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onSave: (baseUrl: String, model: String, apiKey: String) -> Unit,
) {
    val context = LocalContext.current
    var baseUrl by remember(initial) { mutableStateOf(initial.sttBaseUrl) }
    var model by remember(initial) { mutableStateOf(initial.sttModel) }
    var apiKey by remember(initial) { mutableStateOf(initial.sttApiKey) }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure long-press speech-to-text") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Most China-market phones do not ship a system RecognitionService; enter an OpenAI-compatible /v1/audio/transcriptions endpoint to use press-and-hold kitty voice input directly.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SttPresetChip("SiliconFlow SenseVoice") {
                        baseUrl = "https://api.siliconflow.cn/v1"
                        model = "FunAudioLLM/SenseVoiceSmall"
                    }
                    SttPresetChip("OpenAI Whisper") {
                        baseUrl = "https://api.openai.com/v1"
                        model = "whisper-1"
                    }
                }
                RuntimeFilledTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("OpenAI v1 Base URL"),
                    placeholder = { Text("https://api.siliconflow.cn/v1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                RuntimeFilledTextField(
                    value = model,
                    onValueChange = { model = it },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("Speech model name"),
                    placeholder = { Text("FunAudioLLM/SenseVoiceSmall") },
                    singleLine = true,
                )
                RuntimeFilledTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("API Key (stored with AES-GCM encryption)"),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                )
                RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                    RuntimeOutlinedButton(onClick = { openVoiceInputSettings(context) }) {
                        Text("System voice input settings")
                    }
                    if (initial.hasRemoteStt || baseUrl.isNotBlank() || model.isNotBlank()) {
                        RuntimeTextButton(onClick = onClear) {
                            Text("Revert to system default")
                        }
                    }
                }
            }
        },
        dismissButton = {
            RuntimeTextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            RuntimeButton(onClick = { onSave(baseUrl, model, apiKey) }) { Text("Save") }
        },
    )
}

@Composable
private fun SttPresetChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RuntimeTheme.shapes.small,
        color = RuntimeTheme.colorScheme.secondaryContainer,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = RuntimeTheme.typography.labelSmall,
            color = RuntimeTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

private fun openVoiceInputSettings(context: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in candidates) {
        val launched = runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.isSuccess
        if (launched) return
    }
    Toast.makeText(context, "Search for \"Voice input\" in system Settings", Toast.LENGTH_LONG).show()
}
