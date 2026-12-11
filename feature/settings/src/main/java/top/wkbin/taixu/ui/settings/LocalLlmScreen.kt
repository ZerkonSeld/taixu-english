package top.wkbin.taixu.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.runtime.LocalGgufModel
import top.wkbin.taixu.runtime.LocalLlmServiceState
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeLinearProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeSettingsScaffold
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.miuix.ButtonDefaults
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import top.wkbin.taixu.ui.settings.LocalizedText as Text
@Composable
internal fun LocalLlmContent(
    onBack: () -> Unit,
    onOpenEngine: () -> Unit,
    viewModel: LocalLlmViewModel? = previewOrNull { koinViewModel() },
) {
    val models by viewModel?.models?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val serviceState by viewModel?.serviceState?.collectAsStateWithLifecycle() ?: previewStateOf(LocalLlmServiceState.Stopped)
    val transfer by viewModel?.transfer?.collectAsStateWithLifecycle() ?: previewStateOf(LocalModelTransferUiState())
    val message by viewModel?.message?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val messageIsError by viewModel?.messageIsError?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val engineInstalled by viewModel?.engineInstalled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val deviceRamBytes = viewModel?.deviceRamBytes ?: 0L
    val mobileModelPresets = viewModel?.mobileModelPresets.orEmpty()
    val topBarStatus = when (val state = serviceState) {
        LocalLlmServiceState.Stopped -> "Service not started"
        is LocalLlmServiceState.Starting -> "Starting · ${state.fileName}"
        is LocalLlmServiceState.Running -> "Running · ${state.fileName}"
        is LocalLlmServiceState.Failed -> "Failed to start"
    }

    var showDownloadDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showPathDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // 待确认删除的模型文件名（破坏性操作二次确认）
    var pendingDeleteModel by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let({ arg0 -> viewModel?.importUri(arg0) })
    }

    message?.let { currentMessage ->
        RuntimeAlertDialog(
            onDismissRequest = { viewModel?.consumeMessage() },
            title = { Text(if (messageIsError) "Operation not completed" else "Local LLM") },
            text = { Text(currentMessage) },
            confirmButton = {
                RuntimeTextButton(onClick = { viewModel?.consumeMessage() }) { Text("Got it") }
            },
        )
    }

    if (showDownloadDialog) {
        DownloadModelDialog(
            onDismiss = { showDownloadDialog = false },
            onDownload = { url, checksum ->
                showDownloadDialog = false
                viewModel?.download(url, checksum)
            },
        )
    }

    if (showPathDialog) {
        ImportPathDialog(
            onDismiss = { showPathDialog = false },
            onImport = { path ->
                showPathDialog = false
                viewModel?.importPath(path)
            },
        )
    }

    pendingDeleteModel?.let { fileName ->
        DeleteModelConfirmDialog(
            fileName = fileName,
            onConfirm = {
                pendingDeleteModel = null
                viewModel?.delete(fileName)
            },
            onDismiss = { pendingDeleteModel = null },
        )
    }

    RuntimeSettingsScaffold(
        title = "Local LLM", onBack = onBack,
        statusText = topBarStatus,
    ) {
        item {
            RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                RuntimeOutlinedButton(
                    onClick = { showDownloadDialog = true },
                    enabled = !transfer.running,
                    modifier = Modifier,
                ) {
                    RuntimeIcon(RuntimeIconName.Download, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Download from network", maxLines = 1)
                }
                RuntimeOutlinedButton(
                    onClick = { showPathDialog = true },
                    enabled = !transfer.running,
                    modifier = Modifier,
                ) {
                    RuntimeIcon(RuntimeIconName.Folder, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Import from path", maxLines = 1)
                }
                RuntimeOutlinedButton(
                    onClick = { filePicker.launch(arrayOf("application/octet-stream", "application/*", "*/*")) },
                    enabled = !transfer.running,
                    modifier = Modifier,
                ) {
                    RuntimeIcon(RuntimeIconName.File, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Choose file", maxLines = 1)
                }
            }
        }

        if (transfer.running) {
            item {
                SettingsDetailCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = RuntimeTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    borderColor = RuntimeTheme.colorScheme.primary,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                transfer.label,
                                style = RuntimeTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                transfer.totalBytes?.let { "${formatBytes(transfer.copiedBytes)} / ${formatBytes(it)}" }
                                    ?: formatBytes(transfer.copiedBytes),
                                style = RuntimeTheme.typography.labelSmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        RuntimeLinearProgressIndicator(
                            progress = transfer.fraction?.let { fraction -> { fraction } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        RuntimeTextButton(onClick = { viewModel?.cancelTransfer() }, modifier = Modifier.align(Alignment.End)) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }

        item {
            SettingsDetailCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RuntimeIcon(RuntimeIconName.Info, Modifier.size(22.dp), RuntimeTheme.colorScheme.onSurface)
                        Text("Local LLM inference", style = RuntimeTheme.typography.titleMedium)
                    }
                    Text(
                        "Runs GGUF models inside the Linux Sandbox via llama.cpp; inference data never leaves the device. Supports resumable downloads from HTTPS / Hugging Face direct links, or import from the phone's file picker.",
                        style = RuntimeTheme.typography.bodyMedium,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!engineInstalled) {
                        Surface(
                            shape = RuntimeTheme.shapes.small,
                            color = RuntimeTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("The llama.cpp inference engine must be installed first", fontWeight = FontWeight.Medium)
                                RuntimeActionRow() {
                                    RuntimeButton(onClick = { viewModel?.installEngine() }) { Text("One-tap install") }
                                    RuntimeOutlinedButton(onClick = onOpenEngine) { Text("View details") }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RuntimeSectionTitle("Recommended small models for phones")
                Text(
                    "Device memory ${formatBytes(deviceRamBytes)} · Q4_K_M recommended by default, balancing size, speed and quality",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = RuntimeSpacing.cardContent),
                )
            }
        }

        items(mobileModelPresets, key = MobileModelPreset::id) { preset ->
            val suitable = viewModel?.isDeviceSuitable(preset) == true
            val alreadyDownloaded = models.any { model ->
                preset.url.substringBefore('?').substringAfterLast('/').equals(model.fileName, ignoreCase = true)
            }
            MobileModelPresetCard(
                preset = preset,
                suitable = suitable,
                alreadyDownloaded = alreadyDownloaded,
                transferRunning = transfer.running,
                download = { viewModel?.downloadPreset(preset) },
            )
        }

        item {
            ServiceStatusCard(serviceState = serviceState, stop = { viewModel?.stop() })
        }

        item {
            RuntimeSectionTitle("Imported models")
        }

        if (models.isEmpty()) {
            item {
                SettingsDetailCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                    borderColor = Color.Transparent,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RuntimeIcon(RuntimeIconName.Model, Modifier.size(44.dp), RuntimeTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
                        Text("No models yet", style = RuntimeTheme.typography.titleSmall)
                        Text("Use the buttons above to download or import a GGUF model", color = RuntimeTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(models, key = LocalGgufModel::fileName) { model ->
                ModelCard(
                    model = model,
                    serviceState = serviceState,
                    engineInstalled = engineInstalled,
                    start = { viewModel?.start(model.fileName) },
                    stop = { viewModel?.stop() },
                    delete = { pendingDeleteModel = model.fileName },
                )
            }
        }
    }
}

@Composable
private fun MobileModelPresetCard(
    preset: MobileModelPreset,
    suitable: Boolean,
    alreadyDownloaded: Boolean,
    transferRunning: Boolean,
    download: () -> Unit,
) {
    SettingsDetailCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        borderColor = if (suitable) RuntimeTheme.colorScheme.primary else Color.Transparent,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuntimeIcon(RuntimeIconName.Cpu, Modifier.size(22.dp), RuntimeTheme.colorScheme.onSurface)
                Text(
                    preset.name,
                    style = RuntimeTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RuntimeTheme.shapes.chip,
                    color = if (suitable) {
                        RuntimeTheme.colorScheme.primaryContainer
                    } else {
                        RuntimeTheme.colorScheme.errorContainer
                    },
                ) {
                    Text(
                        if (suitable) "Fits this device" else "Insufficient memory",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (suitable) {
                            RuntimeTheme.colorScheme.onPrimaryContainer
                        } else {
                            RuntimeTheme.colorScheme.onErrorContainer
                        },
                    )
                }
            }
            Text(preset.purpose, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ModelSpecChip(preset.parameterCount)
                        ModelSpecChip(preset.quantization)
                        ModelSpecChip(formatBytes(preset.downloadBytes))
                    }
                    Text(
                        "Recommended device memory ${formatRam(preset.minimumDeviceRamBytes)} or more",
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RuntimeButton(
                    onClick = download,
                    enabled = suitable && !alreadyDownloaded && !transferRunning,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    RuntimeIcon(
                        if (alreadyDownloaded) RuntimeIconName.Check else RuntimeIconName.Download,
                        Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(if (alreadyDownloaded) "Downloaded" else "Download")
                }
            }
        }
    }
}

@Composable
private fun ModelSpecChip(text: String) {
    Surface(
        shape = RuntimeTheme.shapes.chip,
        color = RuntimeTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            style = RuntimeTheme.typography.labelSmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ServiceStatusCard(
    serviceState: LocalLlmServiceState,
    stop: () -> Unit,
) {
    val running = serviceState as? LocalLlmServiceState.Running
    val color = when (serviceState) {
        LocalLlmServiceState.Stopped -> RuntimeTheme.colorScheme.onSurfaceVariant
        is LocalLlmServiceState.Starting -> RuntimeTheme.colorScheme.tertiary
        is LocalLlmServiceState.Running -> successStatusColor()
        is LocalLlmServiceState.Failed -> RuntimeTheme.colorScheme.error
    }
    SettingsDetailCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        borderColor = when (serviceState) {
            LocalLlmServiceState.Stopped -> Color.Transparent
            else -> color
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(modifier = Modifier.size(10.dp), shape = CircleShape, color = color) {}
                Text(
                    when (serviceState) {
                        LocalLlmServiceState.Stopped -> "Not running"
                        is LocalLlmServiceState.Starting -> "Starting · ${serviceState.fileName}"
                        is LocalLlmServiceState.Running -> "Running · ${serviceState.fileName}"
                        is LocalLlmServiceState.Failed -> "Failed to start"
                    },
                    style = RuntimeTheme.typography.titleMedium,
                )
                Spacer(Modifier.weight(1f))
                if (running != null) {
                    RuntimeOutlinedButton(onClick = stop, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                        RuntimeIcon(RuntimeIconName.Stop, Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Stop")
                    }
                }
            }
            Text(
                running?.endpoint ?: when (serviceState) {
                    is LocalLlmServiceState.Failed -> serviceState.message
                    else -> "Choose a model below to start the service; once started it is automatically set as the current chat Model"
                },
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ModelCard(
    model: LocalGgufModel,
    serviceState: LocalLlmServiceState,
    engineInstalled: Boolean,
    start: () -> Unit,
    stop: () -> Unit,
    delete: () -> Unit,
) {
    val isRunning = (serviceState as? LocalLlmServiceState.Running)?.fileName == model.fileName
    val isStarting = (serviceState as? LocalLlmServiceState.Starting)?.fileName == model.fileName
    SettingsDetailCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        borderColor = if (isRunning) RuntimeTheme.colorScheme.primary else Color.Transparent,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RuntimeIcon(RuntimeIconName.Model, Modifier.size(28.dp), RuntimeTheme.colorScheme.onSurface)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    model.fileName,
                    style = RuntimeTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(formatBytes(model.sizeBytes), style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            }
            if (isRunning) {
                RuntimeOutlinedButton(onClick = stop, modifier = Modifier.size(48.dp), contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)) {
                    RuntimeIcon(RuntimeIconName.Stop, Modifier.size(17.dp))
                }
            } else {
                RuntimeButton(
                    onClick = start,
                    modifier = if (isStarting) Modifier else Modifier.size(48.dp),
                    enabled = engineInstalled && (
                        serviceState is LocalLlmServiceState.Stopped ||
                            serviceState is LocalLlmServiceState.Failed
                        ),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp),
                ) {
                    RuntimeIcon(RuntimeIconName.Play, Modifier.size(17.dp))
                    if (isStarting) {
                        Spacer(Modifier.size(4.dp))
                        Text("Starting")
                    }
                }
            }
            RuntimeIconButton(onClick = delete, modifier = Modifier.size(48.dp), enabled = !isRunning && !isStarting) {
                RuntimeIcon(RuntimeIconName.Trash, Modifier.size(19.dp), RuntimeTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DownloadModelDialog(
    onDismiss: () -> Unit,
    onDownload: (String, String?) -> Unit,
) {
    var url by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var sha256 by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // URL 校验：必须是 http(s) 直链且指向 .gguf 文件（允许携带 ?download=true 之类查询参数）
    val urlValid = (url.startsWith("http://") || url.startsWith("https://")) &&
        url.substringBefore('?').lowercase().endsWith(".gguf")
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download GGUF from network") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Paste an HTTPS direct link ending in .gguf. On a Hugging Face file page, copy the Download link.")
                RuntimeFilledTextField(
                    value = url,
                    onValueChange = { url = it },
                    labelText = resolveLegacyString("GGUF download URL"),
                    placeholder = { Text("https://.../model.gguf") },
                    isError = url.isNotBlank() && !urlValid,
                    supportingText = {
                        if (url.isNotBlank() && !urlValid) {
                            Text("Enter a direct link starting with http(s):// that points to a .gguf file")
                        }
                    },
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                RuntimeFilledTextField(
                    value = sha256,
                    onValueChange = { sha256 = it },
                    labelText = resolveLegacyString("SHA-256 (optional)"),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            RuntimeTextButton(onClick = { onDownload(url, sha256.ifBlank { null }) }, enabled = urlValid) { Text("Start download") }
        },
        dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ImportPathDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var path by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val pathValid = path.substringBefore('?').lowercase().endsWith(".gguf")
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import from path") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Enter an absolute path the app can read, e.g. /storage/emulated/0/Download/model.gguf. If blocked by Android storage permissions, use \"Choose file\" instead.")
                RuntimeFilledTextField(
                    value = path,
                    onValueChange = { path = it },
                    labelText = resolveLegacyString("GGUF file path"),
                    isError = path.isNotBlank() && !pathValid,
                    supportingText = {
                        if (path.isNotBlank() && !pathValid) {
                            Text("Path must point to a .gguf model file")
                        }
                    },
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            RuntimeTextButton(onClick = { onImport(path) }, enabled = pathValid) { Text("Import") }
        },
        dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** 删除 GGUF 模型二次确认弹窗（与 DistroManagementScreen 删除确认同款倒计时锁样式） */
@Composable
private fun DeleteModelConfirmDialog(
    fileName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var countdown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(3) }

    LaunchedEffect(fileName) {
        while (countdown > 0) {
            delay(1000)
            countdown--
        }
    }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Delete model $fileName?",
                style = RuntimeTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "• This GGUF model file will be deleted from the Sandbox, freeing its storage space",
                    style = RuntimeTheme.typography.bodyMedium,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "• After deletion you must download or import it again to use it",
                    style = RuntimeTheme.typography.bodyMedium,
                    color = RuntimeTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            RuntimeTextButton(
                onClick = onConfirm,
                enabled = countdown == 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RuntimeTheme.colorScheme.error,
                    disabledContainerColor = RuntimeTheme.colorScheme.error.copy(alpha = 0.3f),
                ),
            ) {
                Text(
                    text = if (countdown > 0) "Confirm delete (" + countdown + "s)" else "Confirm delete",
                    color = if (countdown == 0) RuntimeTheme.colorScheme.onError else RuntimeTheme.colorScheme.onError.copy(alpha = 0.6f),
                )
            }
        },
        dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatRam(bytes: Long): String = "${kotlin.math.ceil(bytes / (1024.0 * 1024.0 * 1024.0)).toInt()} GB"
