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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.*
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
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
import top.wkbin.taixu.runtime.FtpServiceState
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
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
fun FtpSettingsScreen(
    onBack: () -> Unit,
    viewModel: FtpSettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val settings by viewModel?.settings?.collectAsStateWithLifecycle() ?: previewStateOf(FtpSettingsUiState())
    val serviceState by viewModel?.serviceState?.collectAsStateWithLifecycle() ?: previewStateOf(FtpServiceState.Stopped("ubuntu"))
    val operating by viewModel?.operating?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val message by viewModel?.message?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val messageIsError by viewModel?.messageIsError?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val logs by viewModel?.logs?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val vpnActive by viewModel?.vpnActive?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val context = LocalContext.current

    var portText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(settings.port.toString()) }
    var usernameText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(settings.username) }
    var showPasswordDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showUsernameDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings.distroId, settings.port) { portText = settings.port.toString() }
    LaunchedEffect(settings.distroId, settings.username) { usernameText = settings.username }

    message?.let { current ->
        RuntimeAlertDialog(
            onDismissRequest = { viewModel?.consumeMessage() },
            title = { Text(if (messageIsError) "FTP operation not completed" else "FTP remote file service") },
            text = { Text(current) },
            confirmButton = { RuntimeTextButton(onClick = { viewModel?.consumeMessage() }) { Text("Got it") } },
        )
    }

    if (showPasswordDialog) {
        FtpPasswordDialog(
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

    if (showUsernameDialog) {
        FtpUsernameDialog(
            currentUsername = settings.username,
            onDismiss = { showUsernameDialog = false },
            onSave = { user ->
                showUsernameDialog = false
                viewModel?.saveUsername(user)
            },
        )
    }

    val statusText = when (serviceState) {
        is FtpServiceState.Stopped -> "Stopped"
        is FtpServiceState.Starting -> "Starting"
        is FtpServiceState.Running -> "Running"
        is FtpServiceState.Failed -> "Failed to start"
    }
    val busy = operating || serviceState is FtpServiceState.Starting

    RuntimeSettingsScaffold(
        title = "FTP remote file access", onBack = onBack,
        statusText = statusText,
    ) {
        item {
            NoticeBanner(
                text = "FTP connects directly to the current Linux container root file system (/). On the same Wi-Fi or network, use FileZilla, Cyberduck or Windows Explorer on a computer to quickly upload/download large files and manage directories.",
            )
        }

        item {
            RuntimeSectionTitle("Service status")
            PreferenceSurface {
                SettingsRow(
                    icon = RuntimeIconName.Server,
                    title = "Enable FTP service",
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
            (serviceState as? FtpServiceState.Failed)?.let { failed ->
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
            RuntimeSectionTitle("Connection address and client settings")
            SettingsDetailCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                borderColor = Color.Transparent,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "External app connection settings (fill in each field):",
                        style = RuntimeTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = RuntimeTheme.colorScheme.onSurface,
                    )
                    ParamRow(
                        label = "Service port (Port)",
                        value = settings.port.toString(),
                        highlight = true,
                        onCopy = { copyText(context, settings.port.toString(), "FTP port (${settings.port}) copied") },
                    )
                    ParamRow(
                        label = "Local host IP (Host - for other apps on this phone)",
                        value = "127.0.0.1",
                        highlight = true,
                        onCopy = { copyText(context, "127.0.0.1", "Local IP (127.0.0.1) copied") },
                    )
                    ParamRow(
                        label = "LAN host IP (Host - for computers/external devices)",
                        value = settings.connectionHost,
                        onCopy = { copyText(context, settings.connectionHost, "LAN IP (${settings.connectionHost}) copied") },
                    )
                    ParamRow(
                        label = "Login username (Username)",
                        value = settings.username,
                        onCopy = { copyText(context, settings.username, "Username (${settings.username}) copied") },
                    )


                    Text(
                        text = "Quick connect URL:",
                        style = RuntimeTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = RuntimeTheme.colorScheme.onSurface,
                    )
                    ParamRow(
                        label = "LAN / computer access URL",
                        value = settings.connectionUrl,
                        onCopy = { copyText(context, settings.connectionUrl, "LAN FTP address copied") },
                    )
                    ParamRow(
                        label = "URL for other apps on this phone",
                        value = settings.localUrl,
                        onCopy = { copyText(context, settings.localUrl, "Local FTP address copied") },
                    )

                    Text(
                        text = "Tip: when adding FTP in a third-party file manager on the phone (e.g. MT Manager/Solid Explorer/CX File Explorer), set host to 127.0.0.1 and port to ${settings.port}; a computer on the same Wi-Fi should use host ${settings.connectionHost}.",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (vpnActive) {
            item {
                NoticeBanner(
                    text = "The phone appears to be connected to a VPN. The VPN may take over LAN traffic so external devices cannot connect. If connections time out, pause the VPN first or add this app to the direct-connection allowlist.",
                    isError = true,
                )
            }
        }

        item {
            RuntimeSectionTitle("Login authentication and permissions")
            PreferenceSegments {
                row { SettingsRow(RuntimeIconName.Admin, "Login username", "Username used by FTP clients when connecting", onClick = { showUsernameDialog = true }) }
                val passwordSubtitle = when {
                    settings.passwordConfigured -> "Password is configured separately and stored encrypted; tap to change or clear"
                    settings.sshPasswordConfigured -> "Not set separately; using the SSH login password automatically"
                    else -> "No password set (passwordless login; leave the client password empty or enter anything)"
                }
                row { SettingsRow(RuntimeIconName.Key, "Login password", passwordSubtitle, onClick = { showPasswordDialog = true }) }
                row {
                    ToggleRow(RuntimeIconName.Shield, "Allow anonymous access",
                        if (settings.anonymousEnabled) "External clients can log in without username/password" else "Require username and password authentication",
                        settings.anonymousEnabled, { viewModel?.toggleAnonymous(it) }, !busy)
                }
                row {
                    ToggleRow(RuntimeIconName.Storage, "Read-only protection mode",
                        if (settings.readOnly) "Read-only mode active: external writing, modifying, renaming or deleting files is blocked" else "Read-write mode: external clients may freely upload, rename and delete files",
                        settings.readOnly, { viewModel?.toggleReadOnly(it) }, !busy)
                }
            }
        }

        item {
            RuntimeSectionTitle("Network settings")
            PreferenceSurface {
                val portValue = portText.toIntOrNull()
                val portValid = portValue != null && portValue in 1024..65535
                SettingsPortEditor(
                    label = "FTP port", value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    isError = portText.isNotBlank() && !portValid,
                    supportingText = if (portText.isNotBlank() && !portValid) "Port must be in the range 1024–65535" else "Default port: 2121 (range 1024–65535)",
                ) {
                    RuntimeOutlinedButton(
                        onClick = { copyText(context, settings.port.toString(), "FTP port (${settings.port}) copied") },
                    ) {
                        RuntimeIcon(RuntimeIconName.Copy, Modifier.size(14.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Copy")
                    }
                    RuntimeOutlinedButton(
                        onClick = { viewModel?.savePort(portText) },
                        enabled = !busy && portValid && portText != settings.port.toString(),
                    ) {
                        Text("Save")
                    }
                }
            }
        }

        if (logs.isNotEmpty()) {
            item {
                RuntimeSectionTitle("Recent access log")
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
    clipboard?.setPrimaryClip(ClipData.newPlainText("FTP URL", text))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

@Composable
private fun FtpPasswordDialog(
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
        title = { Text(if (passwordConfigured) "Change FTP login password" else "Set FTP login password") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "The password is stored encrypted via Android Keystore; external clients must enter it when connecting.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                RuntimeFilledTextField(
                    value = password,
                    onValueChange = { password = it.take(128) },
                    labelText = resolveLegacyString("New password"),
                    supportingText = { Text("At least 4 characters") },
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
                enabled = password.length >= 4 && matches,
            ) { Text("Save") }
        },
        dismissButton = {

                if (passwordConfigured) {
                    RuntimeTextButton(onClick = onClear) { Text("Clear password") }
                }
                RuntimeTextButton(onClick = onDismiss) { Text("Cancel") }

        },
    )
}

@Composable
private fun FtpUsernameDialog(
    currentUsername: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var username by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(currentUsername) }
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change FTP login username") },
        text = { SettingsDialogForm {
            RuntimeFilledTextField(
                value = username,
                onValueChange = { username = it.take(32) },
                labelText = resolveLegacyString("Username"),
                supportingText = { Text("Default is root") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } },
        confirmButton = {
            RuntimeTextButton(
                onClick = { onSave(username.trim().ifBlank { "root" }) },
                enabled = username.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = {
            RuntimeTextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ParamRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = label,
                style = RuntimeTheme.typography.labelSmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = RuntimeTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (highlight) RuntimeTheme.colorScheme.primary else RuntimeTheme.colorScheme.onSurface,
            )
        }
        RuntimeOutlinedButton(
            onClick = onCopy,
            modifier = Modifier,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            RuntimeIcon(RuntimeIconName.Copy, Modifier.size(13.dp))
            Spacer(Modifier.size(4.dp))
            Text("Copy", style = RuntimeTheme.typography.labelSmall)
        }
    }
}
