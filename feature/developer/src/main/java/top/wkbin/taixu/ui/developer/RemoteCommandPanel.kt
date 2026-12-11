package top.wkbin.taixu.ui.developer

import androidx.compose.foundation.layout.*
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.wkbin.taixu.runtime.remote.RemoteSystemService
import top.wkbin.taixu.ui.components.*

@Composable
internal fun RemoteCommandPanel(serverId: String, service: RemoteSystemService) {
    var command by remember { mutableStateOf("cat /etc/os-release") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val target = runCatching { service.server(serverId) }.getOrNull()
    RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Server command", style = RuntimeTheme.typography.titleMedium)
            Text("Commands run in the current server's working directory with the connected user's actual permissions.", style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant)
            RuntimeFilledTextField(command, { command = it }, modifier = Modifier.fillMaxWidth(), enabled = !busy,
                labelText = "Command", maxLines = 5, textStyle = RuntimeTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
            RuntimeButton(enabled = !busy && command.isNotBlank(), onClick = {
                val snapshot = command
                scope.launch {
                    busy = true; output = ""
                    try { output = service.execute(serverId, snapshot, target) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { output = "Execution failed; check server connection and permissions" }
                    finally { busy = false }
                }
            }) { Text(if (busy) "Running…" else "Executing") }
            if (busy) RuntimeLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (output.isNotBlank()) Text(output, style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        }
    }
}
