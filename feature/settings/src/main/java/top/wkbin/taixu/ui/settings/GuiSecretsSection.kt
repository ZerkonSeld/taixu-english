package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.datastore.GuiSecretMeta
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.settings.LocalizedText as Text

/**
 * 零明文 GUI 凭据保险箱设置区块：
 * 用户在此预存登录密码/测试 Token，手机操作模型只见 `secret_id`，通过 `type_secret` 安全填入。
 */
@Composable
internal fun GuiSecretsSection(
    secrets: List<GuiSecretMeta>,
    onSaveSecret: (id: String, label: String, secret: String, onError: (String?) -> Unit) -> Unit,
    onDeleteSecret: (id: String) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RuntimeSectionTitle(text = "Zero-plaintext credential vault (type_secret)")
        RuntimeCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "After pre-storing test account passwords or verification code secrets, the phone-operating model only sees the credential ID (e.g. login_pwd); at execution time it is filled in securely locally, and the plaintext is never uploaded to the LLM or written to trace logs.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                if (secrets.isEmpty()) {
                    Text(
                        "No credentials added yet.",
                        style = RuntimeTheme.typography.bodyMedium,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    secrets.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.id,
                                    style = RuntimeTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.label.isNotBlank()) {
                                    Text(
                                        text = item.label,
                                        style = RuntimeTheme.typography.bodySmall,
                                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            RuntimeTextButton(onClick = { onDeleteSecret(item.id) }) {
                                Text("Delete")
                            }
                        }
                    }
                }
                RuntimeOutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add credential")
                }
            }
        }
    }

    if (showAddDialog) {
        AddGuiSecretDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { id, label, secret, onError ->
                onSaveSecret(id, label, secret) { err ->
                    if (err == null) showAddDialog = false else onError(err)
                }
            },
        )
    }
}

@Composable
private fun AddGuiSecretDialog(
    onDismiss: () -> Unit,
    onConfirm: (id: String, label: String, secret: String, onError: (String) -> Unit) -> Unit,
) {
    var secretId by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var secretValue by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add GUI credential") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RuntimeFilledTextField(
                    value = secretId,
                    onValueChange = { secretId = it; errorText = null },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("Credential ID (English letters/digits/_/- only)"),
                    placeholder = { Text("login_password") },
                    singleLine = true,
                )
                RuntimeFilledTextField(
                    value = label,
                    onValueChange = { label = it; errorText = null },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("Purpose note (visible to the model, do not enter passwords)"),
                    placeholder = { Text("Test environment account login password") },
                    singleLine = true,
                )
                RuntimeFilledTextField(
                    value = secretValue,
                    onValueChange = { secretValue = it; errorText = null },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("Credential secret content (hidden from the model)"),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                )
                errorText?.let { err ->
                    Text(
                        text = err,
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                RuntimeTextButton(onClick = onDismiss) { Text("Cancel") }
                RuntimeButton(
                    onClick = {
                        onConfirm(secretId, label, secretValue) { errorText = it }
                    },
                ) { Text("Save") }
            }
        },
    )
}
