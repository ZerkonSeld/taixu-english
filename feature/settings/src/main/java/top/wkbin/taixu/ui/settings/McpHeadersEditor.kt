package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun McpHeadersEditor(value: String, onChange: (String) -> Unit, error: String?) {
    var visible by remember { mutableStateOf(false) }
    Column {
        RuntimeFilledTextField(
            value = value,
            onValueChange = onChange,
            labelText = resolveLegacyString("HTTP request headers (JSON, optional)"),
            supportingText = { Text(error ?: "e.g. Authorization: Bearer <token>, entered as a JSON object; stored encrypted and never exported") },
            isError = error != null,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        RuntimeTextButton(onClick = { visible = !visible }) {
            Text(if (visible) "Hide request headers" else "Show request headers", style = RuntimeTheme.typography.labelSmall)
        }
    }
}
