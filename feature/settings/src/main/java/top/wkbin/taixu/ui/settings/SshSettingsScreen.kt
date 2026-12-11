package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import org.koin.compose.viewmodel.koinViewModel
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.miuix.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.wkbin.taixu.runtime.SshServiceState
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeSwitch
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.RuntimeSettingsScaffold
import top.wkbin.taixu.ui.settings.LocalizedText as Text
@Composable
fun SshSettingsScreen(
    onBack: () -> Unit,
    viewModel: SshSettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val settings by viewModel?.settings?.collectAsStateWithLifecycle() ?: previewStateOf(SshSettingsUiState())
    val serviceState by viewModel?.serviceState?.collectAsStateWithLifecycle() ?: previewStateOf(SshServiceState.Stopped("ubuntu"))
    val operating by viewModel?.operating?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val message by viewModel?.message?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val messageIsError by viewModel?.messageIsError?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val logs by viewModel?.logs?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val vpnActive by viewModel?.vpnActive?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val context = LocalContext.current

    var portText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(settings.port.toString()) }
    var authorizedKeysText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(settings.authorizedKeys) }
    var showPasswordDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.distroId, settings.port) { portText = settings.port.toString() }
    LaunchedEffect(settings.distroId, settings.authorizedKeys) { authorizedKeysText = settings.authorizedKeys }

    message?.let { current ->
        RuntimeAlertDialog(
            onDismissRequest = { viewModel?.consumeMessage() },
            title = { Text(if (messageIsError) "SSH operation not completed" else "SSH remote access") },
            text = { Text(current) },
            confirmButton = { RuntimeTextButton(onClick = { viewModel?.consumeMessage() }) { Text("Got it") } },
        )
    }

    if (showPasswordDialog) {
        PasswordSettingsDialog(
            passwordConfigured = settings.passwordConfigured,
            onDismiss = { showPasswordDialog = false },
            onSave = { password ->
                showPasswordDialog = false
                viewModel?.savePassword(password)
            },
            onClear = {
                showPasswordDialog = false
                viewModel?.clearPassword()
            },
        )
    }

    val statusText = when (serviceState) {
        is SshServiceState.Stopped -> "Stopped"
        is SshServiceState.Installing -> "Installing OpenSSH"
        is SshServiceState.Starting -> "Starting"
        is SshServiceState.Running -> "Running"
        is SshServiceState.Failed -> "Failed to start"
    }
    val busy = operating || serviceState is SshServiceState.Installing || serviceState is SshServiceState.Starting

    RuntimeSettingsScaffold(
        title = "SSH remote access", onBack = onBack,
        statusText = statusText,
    ) {
        item {
            NoticeBanner(
                text = "SSH is configured separately for each Linux distribution. First enable installs OpenSSH on demand; classic root + password login is supported, and public keys can also be used.",
            )
        }

        item {
            RuntimeSectionTitle("Service status")
            PreferenceSurface {
                SettingsRow(
                    icon = RuntimeIconName.Server,
                    title = "Enable SSH service",
                    subtitle = "Keep enabled and start automatically with the Linux Runtime",
                    trailing = {
                        if (busy) {
                            RuntimeCircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            RuntimeSwitch(
                                checked = settings.enabled,
                                onCheckedChange = { arg0 -> viewModel?.toggleEnabled(arg0) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = RuntimeTheme.colorScheme.onPrimary,
                                    checkedTrackColor = RuntimeTheme.colorScheme.primary,
                                ),
                            )
                        }
                    },
                )
            }
            (serviceState as? SshServiceState.Failed)?.let { failed ->
                SettingsDetailCard(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    containerColor = RuntimeTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    borderColor = RuntimeTheme.colorScheme.error,
                ) {
                    Text(failed.message, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall)
                }
            }
        }

        item {
            RuntimeSectionTitle("Login authentication")
            PreferenceSegments {
                row {
                    SettingsRow(
                        icon = RuntimeIconName.Admin,
                        title = "Login username",
                        subtitle = "PRoot Linux Sandbox administrator account",
                    )
                }
                row {
                    SettingsRow(
                        icon = RuntimeIconName.Key,
                        title = "Login password",
                        subtitle = if (settings.passwordConfigured) "Password is stored encrypted; tap to change or clear" else "Not set; must be configured before password login",
                        onClick = { showPasswordDialog = true },
                    )
                }
                row {
                    SettingsRow(
                        icon = RuntimeIconName.Shield,
                        title = "Allow password login",
                        subtitle = if (settings.passwordAuthEnabled) "Enter the root password when connecting" else "Password authentication disabled",
                        trailing = {
                            RuntimeSwitch(
                                checked = settings.passwordAuthEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !settings.passwordConfigured) {
                                        showPasswordDialog = true
                                    } else {
                                        viewModel?.setPasswordAuthEnabled(enabled)
                                    }
                                },
                                enabled = !busy,
                            )
                        },
                    )
                }
            }
        }

        item {
            RuntimeSectionTitle("Connect")
            SettingsDetailCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                borderColor = Color.Transparent,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = settings.connectionCommand,
                        style = RuntimeTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                        color = RuntimeTheme.colorScheme.primary,
                    )
                    Text(
                        text = "On first connect, type yes to confirm the server fingerprint, then enter the root login password",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    RuntimeOutlinedButton(
                        onClick = { copyText(context, settings.connectionCommand, "SSH command copied") },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        RuntimeIcon(RuntimeIconName.Copy, Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Copy command")
                    }
                }
            }
        }

        if (vpnActive) {
            item {
                NoticeBanner(
                    text = "Your phone is connected to a VPN. The VPN takes over this app's traffic, so connections from computers on the same LAN may time out. Turn off the VPN first, or add this app to the VPN bypass/exclusion list.",
                    isError = true,
                )
            }
        }

        item {
            RuntimeSectionTitle("Network settings")
            PreferenceSurface {
                val portValue = portText.toIntOrNull()
                val portValid = portValue != null && portValue in 1024..65535
                SettingsPortEditor(
                    label = "SSH port", value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    isError = portText.isNotBlank() && !portValid,
                    supportingText = if (portText.isNotBlank() && !portValid) "Port must be in the range 1024–65535" else "Allowed range: 1024–65535",
                ) {
                    RuntimeOutlinedButton(onClick = { viewModel?.savePort(portText) }, enabled = !busy && portValid) { Text("Save") }
                }
            }
        }

        item {
            RuntimeSectionTitle("Public key login (optional)")
            SettingsDetailCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                borderColor = Color.Transparent,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Password login works without a public key. For passwordless connections, add one OpenSSH public key per line.",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    RuntimeFilledTextField(
                        value = authorizedKeysText,
                        onValueChange = { authorizedKeysText = it },
                        labelText = resolveLegacyString("authorized_keys"),
                        placeholder = { Text("ssh-ed25519 AAAAC3... user@device") },
                        minLines = 4,
                        maxLines = 8,
                        textStyle = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    RuntimeButton(
                        onClick = { viewModel?.saveAuthorizedKeys(authorizedKeysText) },
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.End),
                        shape = RuntimeTheme.shapes.medium,
                    ) {
                        RuntimeIcon(RuntimeIconName.Save, Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Save public keys")
                    }
                }
            }
        }

        if (logs.isNotEmpty()) {
            item {
                RuntimeSectionTitle("Recent logs")
                SettingsDetailCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                    borderColor = Color.Transparent,
                ) {
                    Text(
                        logs.takeLast(12).joinToString("\n"),
                        style = RuntimeTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun copyText(context: Context, text: String, toast: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("SSH command", text))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

@Composable
private fun PasswordSettingsDialog(
    passwordConfigured: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
) {
    var password by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var confirmation by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val matches = password == confirmation
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (passwordConfigured) "Change SSH login password" else "Set SSH login password") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "The password is stored encrypted via Android Keystore and applied to the root account of the current Linux distribution.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                RuntimeFilledTextField(
                    value = password,
                    onValueChange = { password = it.take(128) },
                    labelText = resolveLegacyString("New password"),
                    supportingText = { Text("At least 8 characters, no colons") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                RuntimeFilledTextField(
                    value = confirmation,
                    onValueChange = { confirmation = it.take(128) },
                    labelText = resolveLegacyString("Re-enter password"),
                    isError = confirmation.isNotEmpty() && !matches,
                    supportingText = {
                        if (confirmation.isNotEmpty() && !matches) Text("The passwords do not match")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            RuntimeTextButton(
                onClick = { onSave(password) },
                enabled = password.length >= 8 && matches && ':' !in password,
            ) { Text("Save and enable") }
        },
        dismissButton = {

                if (passwordConfigured) {
                    RuntimeTextButton(onClick = onClear) { Text("Clear password") }
                }
                RuntimeTextButton(onClick = onDismiss) { Text("Cancel") }

        },
    )
}
