package top.wkbin.taixu.ui.developer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.wkbin.taixu.runtime.rootfs.SnapshotFileInfo
import top.wkbin.taixu.ui.components.IconTile
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.developer.LocalizedText as Text
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.squircle.squircleBackground

@Composable
internal fun RuntimeSnapshotCard(
    state: RuntimeReliabilityUiState,
    viewModel: RuntimeReliabilityViewModel?,
) {
    val context = LocalContext.current
    var pendingRestore by remember { mutableStateOf<SnapshotFileInfo?>(null) }
    var pendingDelete by remember { mutableStateOf<SnapshotFileInfo?>(null) }
    var pendingSafSave by remember { mutableStateOf<SnapshotFileInfo?>(null) }
    var pendingExternalUri by remember { mutableStateOf<Uri?>(null) }
    var importTargetDistro by remember { mutableStateOf("ubuntu-imported") }
    var showCloneDialog by remember { mutableStateOf(false) }
    var cloneTargetDistro by remember(state.selectedDistro) { mutableStateOf("${state.selectedDistro}-lab") }

    val saveToDeviceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val info = pendingSafSave
        pendingSafSave = null
        if (uri != null && info != null) {
            viewModel?.exportSnapshotToUri(context, uri, info)
        }
    }
    val importFromDeviceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            importTargetDistro = "${state.selectedDistro}-imported"
            pendingExternalUri = uri
        }
    }

    pendingRestore?.let { info ->
        val targetDistro = info.manifest?.distroId ?: state.selectedDistro
        RuntimeAlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore container snapshot?") },
            text = {
                Text("This will use ${info.file.name} (SHA-256 verified + atomic switch) to overwrite and restore the \"${targetDistro}\" RootFS and home directory.")
            },
            confirmButton = {
                RuntimeButton(onClick = { pendingRestore = null; viewModel?.restoreSnapshot(info, targetDistro) }) {
                    Text("Confirm restore")
                }
            },
            dismissButton = { RuntimeTextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
    }

    pendingDelete?.let { info ->
        RuntimeAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete snapshot file?") },
            text = { Text("This will permanently delete the local snapshot ${info.file.name} and its `.sha256` checksum file.") },
            confirmButton = {
                RuntimeButton(onClick = { pendingDelete = null; viewModel?.deleteSnapshot(info) }) { Text("Delete") }
            },
            dismissButton = { RuntimeTextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }

    pendingExternalUri?.let { uri ->
        RuntimeAlertDialog(
            onDismissRequest = { pendingExternalUri = null },
            title = { Text("Import Sandbox from external snapshot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Specify the target Sandbox ID (a separate instance is created if it doesn't exist; an existing one with the same name is atomically overwritten).",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    RuntimeFilledTextField(
                        value = importTargetDistro,
                        onValueChange = { importTargetDistro = it },
                        modifier = Modifier.fillMaxWidth(),
                        labelText = resolveLocalizedString("Target Sandbox ID"),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                RuntimeButton(
                    onClick = {
                        pendingExternalUri = null
                        viewModel?.importSnapshotFromUri(context, uri, importTargetDistro)
                    },
                    enabled = importTargetDistro.isNotBlank(),
                ) { Text("Start import") }
            },
            dismissButton = { RuntimeTextButton(onClick = { pendingExternalUri = null }) { Text("Cancel") } },
        )
    }

    if (showCloneDialog) {
        RuntimeAlertDialog(
            onDismissRequest = { showCloneDialog = false },
            title = { Text("Clone \"${state.selectedDistro}\" as a separate Sandbox") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Fully copies the RootFS and user home directory into a new Sandbox; the two are fully independent.",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    RuntimeFilledTextField(
                        value = cloneTargetDistro,
                        onValueChange = { cloneTargetDistro = it },
                        modifier = Modifier.fillMaxWidth(),
                        labelText = resolveLocalizedString("New Sandbox ID"),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                RuntimeButton(
                    onClick = {
                        showCloneDialog = false
                        viewModel?.cloneCurrentDistro(cloneTargetDistro)
                    },
                    enabled = cloneTargetDistro.isNotBlank() && cloneTargetDistro.trim() != state.selectedDistro,
                ) { Text("Start clone") }
            },
            dismissButton = { RuntimeTextButton(onClick = { showCloneDialog = false }) { Text("Cancel") } },
        )
    }

    RuntimeCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconTile(RuntimeIconName.Package)
            Column(modifier = Modifier.weight(1f)) {
                Text("Container snapshot backup, migration and cloning", style = RuntimeTheme.typography.titleMedium)
                Text(
                    "Export to shared device storage for cross-device migration, import external snapshots, and clone Sandboxes in one tap",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
            RuntimeButton(
                onClick = { viewModel?.exportSnapshot() },
                enabled = !state.busy && state.selectedDistro in state.installedDistros,
            ) { Text("Export snapshot") }
            RuntimeOutlinedButton(
                onClick = { showCloneDialog = true },
                enabled = !state.busy && state.selectedDistro in state.installedDistros,
            ) { Text("Clone Sandbox") }
            RuntimeOutlinedButton(
                onClick = {
                    importFromDeviceLauncher.launch(arrayOf("application/gzip", "application/x-gzip", "application/x-xz", "application/zstd", "application/octet-stream"))
                },
                enabled = !state.busy,
            ) { Text("Import external snapshot") }
        }
        Spacer(Modifier.height(12.dp))
        if (state.snapshots.isEmpty()) {
            Text("No local container snapshots yet.", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.snapshots.forEach { info ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleBackground(RuntimeTheme.colorScheme.surfaceContainer, 12.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                info.file.name,
                                style = RuntimeTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sizeMb = String.format("%.1f MB", info.sizeBytes.toDouble() / (1024.0 * 1024.0))
                            val distroLabel = info.manifest?.distroId ?: "Unknown system"
                            Text(
                                "$distroLabel · $sizeMb · ${formatSnapshotTs(info.manifest?.createdAtMs ?: info.lastModifiedMs)}",
                                style = RuntimeTheme.typography.labelSmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        RuntimeOutlinedButton(
                            onClick = {
                                pendingSafSave = info
                                saveToDeviceLauncher.launch(info.file.name)
                            },
                            enabled = !state.busy,
                        ) { Text("Save as") }
                        RuntimeOutlinedButton(onClick = { pendingRestore = info }, enabled = !state.busy) { Text("Restore") }
                        RuntimeTextButton(onClick = { pendingDelete = info }, enabled = !state.busy) { Text("Delete") }
                    }
                }
            }
        }
    }
}

private fun formatSnapshotTs(ms: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
