package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.model.ExecutionMode
import top.wkbin.taixu.feature.settings.R
import top.wkbin.taixu.runtime.privilege.PrivilegeState
import top.wkbin.taixu.runtime.webchat.WebChatServerStatus
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import top.wkbin.taixu.ui.settings.LocalizedText as Text
/**
 * 二级子页 2：Linux 容器沙箱与存储
 */
@Composable
fun LinuxEnvironmentSettingsScreen(
    onBack: () -> Unit,
    onOpenDistroManagement: () -> Unit,
    onOpenStorageMounts: () -> Unit,
    onOpenStorageUsage: () -> Unit,
    onOpenAppManagement: () -> Unit,
    onOpenEnvironmentVariables: () -> Unit,
    onOpenSshSettings: () -> Unit,
    onOpenFtpSettings: () -> Unit,
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val executionMode by viewModel?.executionMode?.collectAsStateWithLifecycle() ?: previewStateOf(ExecutionMode.PROOT)
    val effectiveExecutionMode by viewModel?.effectiveExecutionMode?.collectAsStateWithLifecycle() ?: previewStateOf(ExecutionMode.PROOT)
    val privilegeState by viewModel?.privilegeState?.collectAsStateWithLifecycle() ?: previewStateOf(PrivilegeState())
    val switchingMode by viewModel?.switchingMode?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val webChatStatus by viewModel?.webChatStatus?.collectAsStateWithLifecycle() ?: previewStateOf(WebChatServerStatus())

    var showExecutionModeDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showWebChatDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var privilegeResultMessage by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    // Web 开关切换进行中指示，防止重复点击
    var webChatToggling by remember { mutableStateOf(false) }
    LaunchedEffect(webChatStatus.isRunning) { webChatToggling = false }

    if (showExecutionModeDialog) {
        ExecutionModeDialog(
            currentMode = executionMode,
            switching = switchingMode,
            onSelectMode = { mode ->
                showExecutionModeDialog = false
                viewModel?.switchExecutionMode(mode) { success, msg ->
                    privilegeResultMessage = if (success) null else msg
                }
            },
            onDismiss = { showExecutionModeDialog = false },
        )
    }

    privilegeResultMessage?.let { errorMsg ->
        RuntimeAlertDialog(
            onDismissRequest = { privilegeResultMessage = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeIcon(RuntimeIconName.Alert, Modifier.size(22.dp), tint = RuntimeTheme.colorScheme.error)
                    Text("Run mode authorization failed")
                }
            },
            text = { Text(errorMsg, style = RuntimeTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { privilegeResultMessage = null }) {
                    Text("Got it")
                }
            },
        )
    }

    if (showWebChatDialog) {
        WebChatBridgeDialog(
            status = webChatStatus,
            toggling = webChatToggling,
            onToggle = { enabled ->
                webChatToggling = true
                viewModel?.toggleWebChatServer(enabled)
            },
            onDismiss = { showWebChatDialog = false },
        )
    }

    PersonalizationScaffold(stringResource(R.string.personal_linux_title), onBack) {
        item {
            PersonalizationSection("Container systems and Sandbox management") {
                PreferenceSurface(first = true, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Server,
                        title = "Linux distro management",
                        subtitle = "Multiple Sandboxes · Image pulls · One-tap primary system switch",
                        onClick = onOpenDistroManagement,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Storage,
                        title = "Storage management",
                        subtitle = "Analyze usage by Linux, Plugins, projects and Skills",
                        onClick = onOpenStorageUsage,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.SdCard,
                        title = "Storage mounts and sharing",
                        subtitle = "PRoot Host storage mapping (-b /sdcard)",
                        onClick = onOpenStorageMounts,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Key,
                        title = "Environment variables",
                        subtitle = "Inject user variables into the Terminal, Agent and Tools",
                        onClick = onOpenEnvironmentVariables,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Network,
                        title = "SSH remote access",
                        subtitle = "Public key auth · Port and LAN listening · Starts with Runtime",
                        onClick = onOpenSshSettings,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.FolderOpen,
                        title = "FTP remote file access",
                        subtitle = "Mount Linux root (/) · Direct connect from FileZilla / Explorer",
                        onClick = onOpenFtpSettings,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Globe,
                        title = "TaiXu Hub Web workspace",
                        subtitle = if (webChatStatus.isRunning) {
                            "Running · ${webChatStatus.accessUrl} (PIN: ${webChatStatus.pinCode})"
                        } else {
                            "Use a computer browser on the same Wi-Fi to access the TaiXu Agent and Workspace"
                        },
                        onClick = { showWebChatDialog = true },
                    )
                }
                PreferenceSurface(first = false, last = true) {
                    SettingsRow(
                        icon = RuntimeIconName.Package,
                        title = "App management",
                        subtitle = "Sync system/user apps and view disabled, frozen and background network restriction status",
                        onClick = onOpenAppManagement,
                    )
                }
            }
        }

        item {
            PersonalizationSection("Low-level system privileges") {
                PreferenceSurface(first = true, last = true) {
                    SettingsRow(
                        icon = RuntimeIconName.Key,
                        title = "System run privilege mode",
                        subtitle = if (executionMode != effectiveExecutionMode) {
                            "Preferred ${executionMode.shortLabel} is unavailable: ${privilegeState.reason}"
                        } else {
                            "PRoot user-space Sandbox · Shizuku · Root"
                        },
                        onClick = { showExecutionModeDialog = true },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExecutionModeDialog(
    currentMode: ExecutionMode,
    switching: Boolean,
    onSelectMode: (ExecutionMode) -> Unit,
    onDismiss: () -> Unit,
) {
    RuntimeAlertDialog(
        onDismissRequest = { if (!switching) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuntimeIcon(RuntimeIconName.Shield, Modifier.size(24.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text("Choose system run mode", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Switching privilege mode automatically starts an authorization check; once authorized, the corresponding advanced system and hardware capabilities are unlocked immediately.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                if (switching) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(12.dp))
                        Text("Probing privileges and requesting authorization…", style = RuntimeTheme.typography.bodyMedium)
                    }
                }
                ExecutionMode.entries.forEach { mode ->
                    ExecutionModeOptionItem(
                        mode = mode,
                        selected = currentMode == mode,
                        enabled = !switching,
                        onClick = { onSelectMode(mode) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !switching) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun ExecutionModeOptionItem(
    mode: ExecutionMode,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RuntimeTheme.shapes.small,
        color = if (selected) RuntimeTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else RuntimeTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, RuntimeTheme.colorScheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RuntimeTheme.shapes.small)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = mode.title,
                    style = RuntimeTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (selected) RuntimeTheme.colorScheme.primary else RuntimeTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Surface(
                        shape = RuntimeTheme.shapes.extraSmall,
                        color = RuntimeTheme.colorScheme.primary,
                    ) {
                        Text(
                            "Currently active",
                            style = RuntimeTheme.typography.labelSmall,
                            color = RuntimeTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = mode.summary,
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Requires: ${mode.requiredPrivilege}",
                style = RuntimeTheme.typography.labelSmall,
                color = RuntimeTheme.colorScheme.secondary,
            )
        }
    }
}
