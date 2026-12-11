package top.wkbin.taixu.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.model.*
import top.wkbin.taixu.feature.settings.R
import top.wkbin.taixu.ui.components.*
import java.util.UUID
@Composable
internal fun RemoteServerDialog(viewModel: RemoteServerViewModel, existing: RemoteServer? = null, onDismiss: () -> Unit) {
    val state by viewModel.connectionState.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var host by remember { mutableStateOf(existing?.host.orEmpty()) }
    var port by remember { mutableStateOf((existing?.port ?: 22).toString()) }
    var username by remember { mutableStateOf(existing?.username ?: "root") }
    var workspace by remember { mutableStateOf(existing?.workspace ?: "/root") }
    var keyMode by remember { mutableStateOf(existing?.authentication == SshAuthentication.PRIVATE_KEY) }
    var secret by remember { mutableStateOf("") }
    var phrase by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var showSecret by remember { mutableStateOf(false) }
    val serverId = remember { existing?.id ?: UUID.randomUUID().toString() }
    fun server() = RemoteServer(serverId, name.trim(), host.trim(), port.toIntOrNull() ?: 0,
        username.trim(), if (keyMode) SshAuthentication.PRIVATE_KEY else SshAuthentication.PASSWORD, workspace.trim(),
        existing?.takeIf { it.host == host.trim() && it.port == port.toIntOrNull() }?.fingerprint.orEmpty())
    val valid = name.isNotBlank() && host.isNotBlank() && (port.toIntOrNull() ?: 0) in 1..65535 &&
        username.isNotBlank() && workspace.startsWith('/') && secret.isNotBlank()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var localNetworkMessage by remember { mutableStateOf<String?>(null) }
    val localNetworkDenied = stringResource(R.string.settings_local_network_permission_required)
    val withLocalNetwork = rememberLocalNetworkPermission { localNetworkMessage = localNetworkDenied }
    LaunchedEffect(existing?.id) {
        if (existing != null) {
            try { val credentials = viewModel.credentials(existing.id); secret = credentials.secret; phrase = credentials.passphrase }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { importError = "Failed to read credentials; please re-enter authentication info" }
        }
    }
    val importKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val content = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use {
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (true) {
                            val count = it.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= 65536)
                            output.write(buffer, 0, count)
                        }
                        String(output.toByteArray(), Charsets.UTF_8)
                    } ?: error("File not readable")
                }
                secret = content
                importError = null
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { importError = "Failed to read private key (max 64 KiB)" }
        }
    }
    LaunchedEffect(state.saved) { if (state.saved) { secret = ""; phrase = ""; onDismiss(); viewModel.clear() } }
    if (state.fingerprint != null) {
        RuntimeAlertDialog(
            onDismissRequest = { viewModel.clear() },
            title = { Text("Confirm Server Identity") },
            text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("Please verify against the SSH host fingerprint provided by the server administrator. The password will only be sent or the private key used after confirmation.")
                Spacer(Modifier.height(12.dp))
                Text(state.fingerprint.orEmpty(), style = RuntimeTheme.typography.bodySmall)
            } },
            confirmButton = { RuntimeTextButton(onClick = viewModel::confirmFingerprint) { Text("Trust and connect") } },
            dismissButton = { RuntimeTextButton(onClick = viewModel::clear) { Text("Cancel") } },
        )
        return
    }
    RuntimeAlertDialog(
        onDismissRequest = { if (!state.busy) { viewModel.clear(); onDismiss() } },
        title = { Text(if (existing == null) "New connection" else "Edit connection") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("After saving an SSH connection profile, you can select it as the main system. Each profile stores its credentials separately.", style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant)
                RuntimeFilledTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(),
 labelText = "Name", singleLine = true, enabled = !state.busy)
                RuntimeFilledTextField(host, { host = it }, modifier = Modifier.fillMaxWidth(),
 labelText = "Host address", singleLine = true, enabled = !state.busy)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RuntimeFilledTextField(port, { port = it }, modifier = Modifier.weight(1f),
 labelText = "Port", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, enabled = !state.busy)
                    RuntimeFilledTextField(username, { username = it }, modifier = Modifier.weight(1f),
 labelText = "Username", singleLine = true, enabled = !state.busy)
                }
                RuntimeFilledTextField(workspace, { workspace = it }, modifier = Modifier.fillMaxWidth(),
 labelText = "Working directory", supportingText = { Text("An existing directory on the server, accessible to the current user") }, singleLine = true, enabled = !state.busy)
                Text("Authentication method", style = RuntimeTheme.typography.labelLarge)
                RuntimeActionRow() {
                    RuntimeOutlinedButton(modifier = Modifier, onClick = { if (keyMode) { keyMode = false; secret = "" } }, enabled = !state.busy) { Text(if (!keyMode) "✓ Password" else "Password") }
                    RuntimeOutlinedButton(modifier = Modifier, onClick = { if (!keyMode) { keyMode = true; secret = "" } }, enabled = !state.busy) { Text(if (keyMode) "✓ SSH private key" else "SSH private key") }
                }
                RuntimeFilledTextField(secret, { secret = it }, modifier = Modifier.fillMaxWidth(),
 labelText = if (keyMode) "PEM / OpenSSH private key" else "Password",
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(), singleLine = !keyMode, maxLines = 5, enabled = !state.busy,
                    trailingIcon = { RuntimeTextButton(onClick = { showSecret = !showSecret }) { Text(if (showSecret) "Hide" else "Show") } })
                if (keyMode) {
                    RuntimeTextButton(onClick = { importKey.launch(arrayOf("*/*")) }, enabled = !state.busy) { Text("Import private key from file") }
                    RuntimeFilledTextField(phrase, { phrase = it }, modifier = Modifier.fillMaxWidth(),
 labelText = "Private key passphrase (optional)", singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), enabled = !state.busy)
                }
                Text("Test connection", style = RuntimeTheme.typography.labelLarge)
                Text("Testing does not save the configuration. On first connection, verify the host fingerprint; the server must have SSH / SFTP enabled.", style = RuntimeTheme.typography.bodySmall)
                RuntimeOutlinedButton(enabled = valid && !state.busy, onClick = {
                    localNetworkMessage = null
                    val target = server()
                    val credentials = SshCredentials(secret, phrase)
                    withLocalNetwork(target.host) { viewModel.test(target, credentials) }
                }) { Text("Test connection") }
                (localNetworkMessage ?: state.message ?: importError)?.let { Text(it, color = if (state.tested && localNetworkMessage == null) RuntimeTheme.colorScheme.primary else RuntimeTheme.colorScheme.error) }
                if (state.busy) RuntimeLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { RuntimeTextButton(enabled = valid && !state.busy, onClick = {
            localNetworkMessage = null
            val target = server()
            val credentials = SshCredentials(secret, phrase)
            withLocalNetwork(target.host) { viewModel.connect(target, credentials) }
        }) { Text(if (state.busy) "Verifying…" else "Save") } },
        dismissButton = { RuntimeTextButton(enabled = !state.busy, onClick = { viewModel.clear(); onDismiss() }) { Text("Cancel") } },
    )
}
