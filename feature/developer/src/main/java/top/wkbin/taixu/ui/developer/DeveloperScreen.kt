package top.wkbin.taixu.ui.developer

import top.wkbin.taixu.ui.miuix.*
import androidx.compose.runtime.*

import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeLinearProgressIndicator as LinearProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.developer.LocalizedText as Text
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.wkbin.taixu.core.model.InstalledRuntime
import top.wkbin.taixu.core.model.RuntimeState
import top.wkbin.taixu.ui.components.IconTile
import top.wkbin.taixu.ui.components.InfoRow
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeTopBar
import top.wkbin.taixu.ui.components.SectionHeader
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.runtime.bridge.adb.EmbeddedAdbManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.widget.Toast
import top.wkbin.taixu.runtime.RootfsUpdateInfo
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeListScrollEffects
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.wkbin.taixu.ui.theme.semanticColors

@Composable
internal fun LocalDeveloperScreen(
    onBack: () -> Unit,
    viewModel: DeveloperViewModel? = previewOrNull { koinViewModel() },
) {
    val runtimeState by viewModel?.runtimeState?.collectAsStateWithLifecycle() ?: previewStateOf(RuntimeState.Ready)
    val busy by viewModel?.busy?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val commandInput by viewModel?.commandInput?.collectAsStateWithLifecycle() ?: previewStateOf("")
    val health by viewModel?.health?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val commandResult by viewModel?.commandResult?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val message by viewModel?.message?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val messageIsError by viewModel?.messageIsError?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val registryStatusIsError by viewModel?.registryStatusIsError?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val unusedRuntimes by viewModel?.unusedRuntimes?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val processes by viewModel?.processes?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val rootfsVersion by viewModel?.rootfsVersion?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val rootfsUpdate by viewModel?.rootfsUpdate?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val savedManifestUrl by viewModel?.registryManifestUrl?.collectAsStateWithLifecycle() ?: previewStateOf("")
    val savedSignatureUrl by viewModel?.registrySignatureUrl?.collectAsStateWithLifecycle() ?: previewStateOf("")
    val savedPublicKey by viewModel?.registryPublicKey?.collectAsStateWithLifecycle() ?: previewStateOf("")
    val registryStatus by viewModel?.registryStatus?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val agentLoggingEnabled by viewModel?.agentLoggingEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val agentLogSize by viewModel?.agentLogSize?.collectAsStateWithLifecycle() ?: previewStateOf(0L)
    val agentLogLocation by viewModel?.agentLogLocation?.collectAsStateWithLifecycle() ?: previewStateOf("")
    var manifestUrl by remember(savedManifestUrl) { mutableStateOf(savedManifestUrl) }
    var signatureUrl by remember(savedSignatureUrl) { mutableStateOf(savedSignatureUrl) }
    var publicKey by remember(savedPublicKey) { mutableStateOf(savedPublicKey) }
    var cleanupTarget by remember { mutableStateOf<InstalledRuntime?>(null) }
    var showRootfsUpdateConfirmation by remember { mutableStateOf(false) }
    var showResetConfirmation by remember { mutableStateOf(false) }
    var showAgentLogDialog by remember { mutableStateOf(false) }
    var agentLogText by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current

    Scaffold(
        containerColor = RuntimeTheme.colorScheme.background,
        topBar = { RuntimeTopBar("Developer Console", onBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().then(runtimeScrollViewport(innerPadding))
                .runtimeListScrollEffects().verticalScroll(rememberScrollState())
                .padding(runtimeScrollContentPadding(innerPadding, runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom))),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        ) {
            RuntimeControlCard(
                state = runtimeState,
                rootfsVersion = rootfsVersion,
                rootfsUpdate = rootfsUpdate,
                busy = busy,
                onInitialize = { viewModel?.initialize() },
                onCancel = { viewModel?.cancelInitialization() },
                onUpdate = { showRootfsUpdateConfirmation = true },
                onCheckUpdate = { viewModel?.checkRootfsUpdate() },
                onHealthCheck = { viewModel?.runHealthCheck() },
                onReset = { showResetConfirmation = true },
            )

            message?.let { NoticeBanner(it, isError = messageIsError) }

            health?.let { result ->
                RuntimeCard(
                    Modifier.fillMaxWidth(),
                    containerColor = if (result.isHealthy) RuntimeTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    else RuntimeTheme.colorScheme.error.copy(alpha = 0.08f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(
                            if (result.isHealthy) RuntimeIconName.Shield else RuntimeIconName.Alert,
                            color = if (result.isHealthy) RuntimeTheme.colorScheme.onSurface else RuntimeTheme.colorScheme.error,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(if (result.isHealthy) "Health check passed" else "Health check issues", style = RuntimeTheme.typography.titleLarge)
                            Text(result.detail ?: "Runtime core capabilities checked", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    InfoRow("System", result.osRelease ?: "-")
                    Spacer(Modifier.height(8.dp))
                    InfoRow("Architecture", result.architecture ?: "-")
                    Spacer(Modifier.height(8.dp))
                    InfoRow("Workspace writable", if (result.workspaceWritable) "Yes" else "No")
                }
            }

            SectionHeader("Tool source", "Remote manifest update: HTTPS + Ed25519 signature verification (a custom public key only guards against transfer corruption, not a tamper-proof trust anchor)")
            RuntimeCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // 保存前校验：两个地址必须是 HTTPS，公钥不能为空
                    val manifestUrlValid = manifestUrl.trim().startsWith("https://")
                    val signatureUrlValid = signatureUrl.trim().startsWith("https://")
                    val publicKeyValid = publicKey.isNotBlank()
                    RuntimeFilledTextField(
                        value = manifestUrl,
                        onValueChange = { manifestUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        labelText = resolveLocalizedString("Manifest HTTPS URL"),
                        isError = manifestUrl.isNotBlank() && !manifestUrlValid,
                        supportingText = {
                            if (manifestUrl.isNotBlank() && !manifestUrlValid) Text("URL must start with https://")
                        },
                        singleLine = true,
                    )
                    RuntimeFilledTextField(
                        value = signatureUrl,
                        onValueChange = { signatureUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        labelText = resolveLocalizedString("Signature HTTPS URL"),
                        isError = signatureUrl.isNotBlank() && !signatureUrlValid,
                        supportingText = {
                            if (signatureUrl.isNotBlank() && !signatureUrlValid) Text("URL must start with https://")
                        },
                        singleLine = true,
                    )
                    RuntimeFilledTextField(
                        value = publicKey,
                        onValueChange = { publicKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        labelText = resolveLocalizedString("Ed25519 public key (Base64)"),
                        isError = !publicKeyValid,
                        supportingText = {
                            if (!publicKeyValid) Text("Public key cannot be empty")
                        },
                        minLines = 2,
                    )
                    Text(
                        "Note: whoever controls the manifest URL can also supply the public key; a self-provided key only guards against transfer corruption / verifies content consistency and does not provide end-to-end tamper protection. For a real trust anchor, embed a fixed public key in the APK.",
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    RuntimeActionRow() {
                        Button(
                            onClick = { viewModel?.saveRegistryConfig(manifestUrl.trim(), signatureUrl.trim(), publicKey.trim()) },
                            enabled = manifestUrlValid && signatureUrlValid && publicKeyValid,
                        ) { Text("Save configuration") }
                        OutlinedButton(
                            onClick = { viewModel?.updateRegistry() },
                            enabled = manifestUrlValid && signatureUrlValid && publicKeyValid,
                        ) { Text("Check for updates") }
                    }
                    registryStatus?.let { NoticeBanner(it, isError = registryStatusIsError) }
                }
            }

            SectionHeader("Resource management", "Background Linux processes & shared dependencies")

            RuntimeCard(Modifier.fillMaxWidth()) {
                ResourceHeader(RuntimeIconName.Cpu, "Background processes", "${processes.size} active processes", { viewModel?.refreshProcesses() })
                Spacer(Modifier.height(14.dp))
                if (processes.isEmpty()) {
                    Text("No registered background processes.", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                } else {
                    processes.forEachIndexed { index, process ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(process.toolId ?: process.id, style = RuntimeTheme.typography.titleMedium)
                                Text("${process.type} · PID ${process.pid ?: "unknown"}", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { viewModel?.stopProcess(process.id) }, enabled = !busy) { Text("Stop") }
                        }
                    }
                }
            }

            RuntimeCard(Modifier.fillMaxWidth()) {
                ResourceHeader(RuntimeIconName.Package, "Cleanable Runtimes", "Reference count is 0", { viewModel?.refreshUnusedRuntimes() })
                Spacer(Modifier.height(8.dp))
                Text("Only shared dependencies not referenced by any tool are listed here; cleanup runs package manager cleanup inside the Linux sandbox.", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                if (unusedRuntimes.isEmpty()) {
                    Text("No shared Runtime can be safely cleaned right now.", color = RuntimeTheme.colorScheme.onSurfaceVariant)
                } else {
                    unusedRuntimes.forEachIndexed { index, runtime ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(runtime.name.name, style = RuntimeTheme.typography.titleMedium)
                                Text(runtime.version ?: "Unknown version", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { cleanupTarget = runtime }, enabled = !busy) { Text("Clean up") }
                        }
                    }
                }
            }

            AgentDiagnosticsSection(
                agentLoggingEnabled = agentLoggingEnabled,
                agentLogSize = agentLogSize,
                agentLogLocation = agentLogLocation,
                onToggleLogging = { viewModel?.setAgentLoggingEnabled(it) },
                onViewLogs = {
                    agentLogText = viewModel?.readAgentLogs().orEmpty()
                    showAgentLogDialog = true
                },
                onCopyLogs = {
                    val logs = viewModel?.readAgentLogs().orEmpty()
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("TaiXu Agent Logs", logs))
                    Toast.makeText(context, "Logs copied to clipboard", Toast.LENGTH_SHORT).show()
                },
                onClearLogs = { viewModel?.clearAgentLogs() },
            )

            RuntimeReliabilityPanel()

            DeveloperShellRunnerCard(
                commandInput = commandInput,
                busy = busy,
                commandResult = commandResult,
                onCommandInputChanged = { viewModel?.onCommandInputChanged(it) },
                onRunCommand = { viewModel?.runCommand() },
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    cleanupTarget?.let { runtime ->
        RuntimeAlertDialog(
            onDismissRequest = { cleanupTarget = null },
            title = { Text("Clean ${runtime.name.name}?") },
            text = { Text("This removes shared Runtimes not referenced by any tool and cannot be automatically restored.") },
            confirmButton = { TextButton(onClick = { cleanupTarget = null; viewModel?.cleanupRuntime(runtime.id) }) { Text("Confirm cleanup") } },
            dismissButton = { TextButton(onClick = { cleanupTarget = null }) { Text("Cancel") } },
        )
    }
    if (showResetConfirmation) {
        var countdown by remember { mutableStateOf(3) }
        LaunchedEffect(Unit) {
            while (countdown > 0) {
                delay(1000)
                countdown--
            }
        }
        RuntimeAlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text("Reset current sandbox?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• Removes self-installed packages and system modifications", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                    Text("• After reset you'll return to the first-run setup to reinitialize the sandbox", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                    Text("• Project code in /workspace will not be deleted", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showResetConfirmation = false; viewModel?.resetLinuxEnvironment() },
                    enabled = countdown == 0,
                ) {
                    Text(
                        if (countdown > 0) "Confirm reset (${countdown}s)" else "Confirm reset",
                        color = if (countdown == 0) RuntimeTheme.colorScheme.error else RuntimeTheme.colorScheme.error.copy(alpha = 0.4f),
                    )
                }
            },
            dismissButton = { TextButton(onClick = { showResetConfirmation = false }) { Text("Cancel") } },
        )
    }
    if (showRootfsUpdateConfirmation) {
        RuntimeAlertDialog(
            onDismissRequest = { showRootfsUpdateConfirmation = false },
            title = { Text("Update Linux RootFS?") },
            text = { Text("Downloads and verifies the new version online, keeping /root and /opt/taixu. Background Linux processes stop during the update; the old version is restored automatically on failure.") },
            confirmButton = { TextButton(onClick = { showRootfsUpdateConfirmation = false; viewModel?.updateRootfs() }) { Text("Confirm update") } },
            dismissButton = { TextButton(onClick = { showRootfsUpdateConfirmation = false }) { Text("Cancel") } },
        )
    }
    if (showAgentLogDialog) {
        RuntimeAlertDialog(
            onDismissRequest = { showAgentLogDialog = false },
            title = { Text("Agent local debug log") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        agentLogText.ifBlank { "No logs yet" },
                        style = RuntimeTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAgentLogDialog = false }) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("TaiXu Agent Logs", agentLogText))
                    Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy") }
            },
        )
    }
}

@Composable
private fun RuntimeControlCard(
    state: RuntimeState,
    rootfsVersion: String?,
    rootfsUpdate: RootfsUpdateInfo?,
    busy: Boolean,
    onInitialize: () -> Unit,
    onCancel: () -> Unit,
    onUpdate: () -> Unit,
    onCheckUpdate: () -> Unit,
    onHealthCheck: () -> Unit,
    onReset: () -> Unit,
) {
    val color = when (state) {
        RuntimeState.Ready -> RuntimeTheme.colorScheme.secondary
        is RuntimeState.Error -> RuntimeTheme.colorScheme.error
        else -> RuntimeTheme.colorScheme.primary
    }
    RuntimeCard(Modifier.fillMaxWidth(), containerColor = color.copy(alpha = 0.08f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(RuntimeIconName.Terminal, color = color)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Linux Runtime", style = RuntimeTheme.typography.titleLarge)
                Text("RootFS ${rootfsVersion ?: "not installed"}", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                rootfsUpdate?.let { info ->
                    Text(
                        if (info.hasUpdate) "Update available" else "Up to date",
                        style = RuntimeTheme.typography.labelSmall,
                        color = if (info.hasUpdate) RuntimeTheme.colorScheme.primary else RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            StatusBadge(describeState(state), color)
        }
        val initializing = state as? RuntimeState.Initializing
        if (initializing != null) {
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(progress = { initializing.progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(displayStep(initializing.step), style = RuntimeTheme.typography.bodySmall)
                Text("${(initializing.progress * 100).toInt()}%", style = RuntimeTheme.typography.labelLarge)
            }
            initializing.detail?.let { Text(it, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel download") }
        } else {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onInitialize, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (state is RuntimeState.Error) "Retry initialization" else if (state is RuntimeState.Ready) "Re-check initialization" else "Download and initialize")
            }
            RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onHealthCheck,
                    enabled = !busy,
                    modifier = Modifier,
                ) {
                    Text("Health check", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onCheckUpdate,
                    enabled = !busy && state is RuntimeState.Ready,
                    modifier = Modifier,
                ) {
                    Text("Check for updates", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onUpdate,
                    enabled = !busy && state is RuntimeState.Ready,
                    modifier = Modifier,
                ) {
                    Text("Update RootFS", maxLines = 1)
                }
            }
            Spacer(Modifier.height(9.dp))
            OutlinedButton(
                onClick = onReset,
                enabled = !busy && state !is RuntimeState.Initializing,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Restore Linux to initial state", color = RuntimeTheme.colorScheme.error) }
        }
        (state as? RuntimeState.Error)?.let {
            Spacer(Modifier.height(12.dp))
            // 面向用户的提示与原始异常解耦：原始异常进日志，避免技术文本直接展示
            androidx.compose.runtime.LaunchedEffect(it.throwable) {
                Log.w("DeveloperScreen", "Runtime error: ${it.throwable.message}")
            }
            NoticeBanner("Runtime initialization failed; check network and storage, then tap \"Retry initialization\"", isError = true)
        }
    }
}

@Composable
private fun ResourceHeader(icon: RuntimeIconName, title: String, detail: String, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = RuntimeTheme.typography.titleMedium)
            Text(detail, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onRefresh) { Text("Refresh") }
    }
}

private fun describeState(state: RuntimeState): String = when (state) {
    RuntimeState.NotInitialized -> "Not initialized"
    is RuntimeState.Initializing -> "Initializing"
    RuntimeState.Ready -> "Ready"
    is RuntimeState.Error -> "Error"
}

private fun displayStep(step: String): String = when (step) {
    "detectArchitecture" -> "Detect device architecture"
    "checkStorage" -> "Check free space"
    "createDirectories" -> "Create runtime directory"
    "Prepare PRoot" -> "Prepare PRoot launch components"
    "configureRootfs" -> "Configure Linux system"
    "configureDns" -> "Configure DNS"
    "configureEnvironment" -> "Configure environment variables"
    "createWorkspace" -> "Create workspace"
    "runHealthCheck" -> "Run health check"
    else -> step
}
