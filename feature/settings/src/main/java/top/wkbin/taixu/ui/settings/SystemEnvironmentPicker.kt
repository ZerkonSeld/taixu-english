package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.model.RemoteServer
import top.wkbin.taixu.ui.components.*

@Composable
internal fun SystemEnvironmentPicker(
    localCount: Int,
    onInstallLocal: () -> Unit,
    onOpenRemoteMetrics: (serverId: String) -> Unit = {},
    viewModel: RemoteServerViewModel? = previewOrNull { koinViewModel() },
) {
    if (viewModel == null) {
        Text("Runtime Backend", style = RuntimeTheme.typography.titleMedium)
        return
    }
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val configurationError by viewModel.configurationError.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()
    var addRemote by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<RemoteServer?>(null) }
    var editing by remember { mutableStateOf<RemoteServer?>(null) }
    var choose by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        configurationError?.let { NoticeBanner(text = it, isError = true) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Runtime Backend", style = RuntimeTheme.typography.titleMedium)
            RuntimeButton(onClick = { choose = true }) { Text("Add System") }
        }
        NoticeBanner(text = "Home, Workshop and system status always use the local PRoot. SSH connection profiles appear in the chat sidebar, where you can start a new chat per server without switching the main system.")
        BackendChoiceCard(
            title = "Local PRoot",
            detail = if (localCount > 0) "Local main system ($localCount installed)" else "Run Linux on the phone using the local Workspace.",
            icon = RuntimeIconName.Linux,
            selected = true,
            onClick = { viewModel.select(null) },
        )
        connection.message?.let { Text(it, color = if (connection.tested) RuntimeTheme.colorScheme.primary else RuntimeTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Connection profiles (${servers.size})", style = RuntimeTheme.typography.titleSmall, color = RuntimeTheme.colorScheme.primary)
            RuntimeTextButton(onClick = { viewModel.clear(); addRemote = true }) { Text("New connection") }
        }
        if (servers.isEmpty()) {
            Text(
                "After adding an SSH connection, you can start new chats per server in the chat sidebar.",
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
        }
        servers.forEach { server ->
            ConnectionProfileCard(
                server = server,
                onEdit = { viewModel.clear(); editing = server },
                onRemove = { remove = server },
                onOpenMetrics = { onOpenRemoteMetrics(server.id) },
            )
        }
    }
    if (choose) RuntimeAlertDialog(
        onDismissRequest = { choose = false }, title = { Text("Choose System Source") },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RuntimeOutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { choose = false; onInstallLocal() }) { Text("Install Local Linux") }
            RuntimeOutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { choose = false; viewModel.clear(); addRemote = true }) { Text("Connect Server") }
        } },
        confirmButton = {},
        dismissButton = { RuntimeTextButton(onClick = { choose = false }) { Text("Cancel") } },
    )
    if (addRemote) RemoteServerDialog(viewModel) { addRemote = false }
    editing?.let { target -> key(target.id) { RemoteServerDialog(viewModel, target) { editing = null } } }
    remove?.let { server -> RuntimeAlertDialog(
        onDismissRequest = { remove = null }, title = { Text("Remove ${server.name}?") },
        text = { Text("Only the connection and credentials saved on the phone are removed; server files are kept. Sessions bound to this server must be ended and a new environment chosen.") },
        confirmButton = {
            RuntimeTextButton(
                onClick = { viewModel.remove(server.id); remove = null },
                colors = top.wkbin.taixu.ui.miuix.ButtonDefaults.buttonColors(
                    containerColor = RuntimeTheme.colorScheme.error,
                    contentColor = RuntimeTheme.colorScheme.onError,
                ),
            ) { Text("Remove", color = RuntimeTheme.colorScheme.onError) }
        },
        dismissButton = { RuntimeTextButton(onClick = { remove = null }) { Text("Cancel") } },
    ) }
}
