package top.wkbin.taixu.ui.terminal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.wkbin.taixu.ui.components.*

@Composable
internal fun TerminalRestoreWarnings(viewModel: TerminalViewModel?) {
    if (viewModel == null) return
    val failures by viewModel.restoreFailures.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    if (failures.isEmpty()) return
    RuntimeTextButton(onClick = { expanded = true }) { Text("${failures.size} Terminals not restored · View records") }
    if (expanded) RuntimeAlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text("Unrestored Terminals") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("The original connection identity is kept. These Terminals will not reconnect to other servers; removing a record only deletes the local Terminal config.", style = RuntimeTheme.typography.bodySmall)
                RuntimeTextButton(onClick = viewModel::retryFailedRestorations) { Text("Retry restore") }
                failures.forEach { failure ->
                    Text(failure.label, style = RuntimeTheme.typography.titleSmall)
                    Text(failure.message, style = RuntimeTheme.typography.bodySmall)
                    RuntimeTextButton(onClick = { viewModel.removeFailedRestoration(failure.id) }) {
                        Text("Remove record", color = RuntimeTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { RuntimeTextButton(onClick = { expanded = false }) { Text("Close") } },
    )
}
