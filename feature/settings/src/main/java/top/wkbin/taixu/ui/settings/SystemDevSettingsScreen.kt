package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.*
import androidx.compose.ui.res.stringResource
import top.wkbin.taixu.feature.settings.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.wkbin.taixu.runtime.privilege.PhantomProcessLimitState
import top.wkbin.taixu.runtime.privilege.PhantomProcessLimitStatus
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
/**
 * 二级子页 3：系统保活与开发者诊断
 */
@Composable
fun SystemDevSettingsScreen(
    onBack: () -> Unit,
    onOpenDeveloper: () -> Unit,
    onOpenAdbLogcat: () -> Unit = {},
    onOpenCustomIteration: () -> Unit = {},
    onOpenA2uiPoc: () -> Unit = {},
    onOpenPermissionGuide: () -> Unit = {},
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val developer by viewModel?.developerMode?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val qemuCompatibilityEnabled by viewModel?.qemuCompatibilityEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val qemuCompatibilityReady by viewModel?.qemuCompatibilityReady?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val qemuCompatibilityMessage by viewModel?.qemuCompatibilityMessage?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val phantomStatus by viewModel?.phantomProcessStatus?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val phantomBusy by viewModel?.phantomProcessBusy?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val phantomMessage by viewModel?.phantomProcessMessage?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val context = androidx.compose.ui.platform.LocalContext.current
    var showBatteryDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showPhantomProcessDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var batteryExempted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    val isRestrictiveRom = remember { RomAutostartHelper.isKnownRestrictiveRom() }
    val romLabel = remember { RomAutostartHelper.romLabel() }

    LaunchedEffect(Unit) { viewModel?.refreshPhantomProcessLimit() }

    if (showBatteryDialog) {
        BatteryOptimizationDialog(
            exempted = batteryExempted,
            onRefresh = { batteryExempted = isIgnoringBatteryOptimizations(context) },
            onDismiss = { showBatteryDialog = false },
        )
    }
    if (showPhantomProcessDialog) {
        PhantomProcessLimitDialog(
            status = phantomStatus,
            busy = phantomBusy,
            message = phantomMessage,
            adbCommand = viewModel?.phantomProcessAdbCommand.orEmpty(),
            onRefresh = { viewModel?.refreshPhantomProcessLimit() },
            onRemove = { viewModel?.removePhantomProcessLimit() },
            onDismiss = {
                viewModel?.clearPhantomProcessMessage()
                showPhantomProcessDialog = false
            },
        )
    }

    PersonalizationScaffold(stringResource(R.string.personal_diagnostics_title), onBack) {
        item {
            RuntimeSectionTitle("Process keep-alive and wake-up")
            PreferenceSegments {
                row { SettingsRow(RuntimeIconName.Shield, "OEM Background Kill Protection & Permission Guide", "OEM-specific setup guides for auto-start, unrestricted battery, recent-apps locking, etc.", onClick = onOpenPermissionGuide) }
                row { SettingsRow(RuntimeIconName.Battery, "Battery optimization and background keep-alive", "Exempt from system battery restrictions to prevent the Agent from being frozen when the screen is off", onClick = { showBatteryDialog = true }) }
                if (isRestrictiveRom) row {
                    SettingsRow(RuntimeIconName.Cpu, "$romLabel Auto-start Shortcut", "Jump directly to the OEM system's auto-start management setting",
                        onClick = {
                            runCatching { RomAutostartHelper.openAutostartSettings(context) }.onFailure {
                                Toast.makeText(context, "Unable to open the OEM settings; configure manually under App management in system Settings", Toast.LENGTH_LONG).show()
                            }
                        })
                }
                row {
                    SettingsRow(RuntimeIconName.Cpu, "Android 12 child process limit", "Lift the background limit of at most 32 Phantom Processes",
                        onClick = { showPhantomProcessDialog = true; viewModel?.refreshPhantomProcessLimit() })
                }
            }
        }
        item {
            RuntimeSectionTitle("Android System Debugging & Logs")
            PreferenceSurface {
                SettingsRow(RuntimeIconName.Terminal, "Wireless ADB & Log Capture", "mDNS auto-pairing discovery, pairing-free auto-reconnect and live Logcat workbench", onClick = onOpenAdbLogcat)
            }
        }

        if (developer) {
            item {
                RuntimeSectionTitle("TaiXu Custom Iteration & Experiments")
                PreferenceSegments {
                    row { SettingsRow(RuntimeIconName.Code, "Custom Iteration (TaiXuDev)", "Use AI in the phone Sandbox to develop TaiXu itself and build the APK in the cloud", onClick = onOpenCustomIteration) }
                    row { SettingsRow(RuntimeIconName.Palette, stringResource(R.string.settings_feature_a2ui_title), stringResource(R.string.settings_feature_a2ui_subtitle), onClick = onOpenA2uiPoc) }
                }
            }
        }

        item {
            RuntimeSectionTitle("Developer debugging and console")
            PreferenceSegments {
                row { DeveloperAccessSettings(developer, { viewModel?.setDeveloperMode(it) }, onOpenDeveloper, hostControls = viewModel != null) }
                row {
                    ToggleRow(
                        icon = RuntimeIconName.Cpu,
                        title = "QEMU x86_64 Compatibility Mode",
                        subtitle = if (qemuCompatibilityReady) "Allow Sessions that explicitly request it to use QEMU x86_64 user-mode; ARM64 Sessions are unaffected"
                        else "No QEMU x86_64 compatibility environment detected; install the qemu-x86-64-compat Plugin from the Plugin Center first",
                        checked = qemuCompatibilityEnabled && qemuCompatibilityReady,
                        enabled = qemuCompatibilityReady,
                        change = { arg0 -> viewModel?.setQemuCompatibilityEnabled(arg0) },
                    )
                    Text(
                        text = qemuCompatibilityMessage ?: if (qemuCompatibilityEnabled) {
                            "Enabled. The compatibility Plugin only provides ARM64 QEMU user-mode and a minimal x86_64 RootFS."
                        } else {
                            "Off by default; no x86_64 tools are downloaded or used. When enabled, it only applies to third-party projects that explicitly choose the compatibility environment and does not change the APK's default arm64-v8a ABI."
                        },
                        style = RuntimeTheme.typography.bodySmall,
                        color = if (qemuCompatibilityReady) RuntimeTheme.colorScheme.onSurfaceVariant else RuntimeTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }
        }
        }
}

@Composable
private fun BatteryOptimizationDialog(
    exempted: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 从系统授权页返回时刷新豁免状态
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefresh() }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuntimeIcon(RuntimeIconName.Shield, Modifier.size(24.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text("Battery optimization and background running", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RuntimeTheme.shapes.extraSmall,
                        color = if (exempted) {
                            RuntimeTheme.colorScheme.primaryContainer
                        } else {
                            RuntimeTheme.colorScheme.errorContainer
                        },
                    ) {
                        Text(
                            if (exempted) "Battery optimization exempted" else "Not exempted · may be frozen in background",
                            style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (exempted) {
                                RuntimeTheme.colorScheme.onPrimaryContainer
                            } else {
                                RuntimeTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(
                    "TaiXu starts a foreground service and holds a CPU wake lock while the Agent runs, but system battery optimization may still, after the screen turns off," +
                        "freeze the process, causing Agent reasoning or command execution to stall midway. We recommend enabling both of the following:",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        }.onFailure {
                            Toast.makeText(context, "Unable to open system Settings; go to Settings manually to grant the battery optimization exemption", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                ) {
                    Text("Request battery optimization exemption")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        }.onFailure {
                            Toast.makeText(context, "Unable to open app details; go to system Settings manually", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                ) {
                    Text("Open app details (autostart/background running)")
                }
                Text(
                    "Tip: Xiaomi/Huawei/OPPO and other vendor systems also require manually allowing \"Autostart\" and \"Background running\" in app details," +
                        "otherwise the vendor's power-saving policy will still kill the process.",
                    style = RuntimeTheme.typography.labelSmall,
                    color = RuntimeTheme.colorScheme.secondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun PhantomProcessLimitDialog(
    status: PhantomProcessLimitStatus?,
    busy: Boolean,
    message: String?,
    adbCommand: String,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefresh() }

    val state = status?.state
    val statusText = when (state) {
        PhantomProcessLimitState.REMOVED -> "Limit lifted"
        PhantomProcessLimitState.ACTIVE -> "Limit still in effect"
        PhantomProcessLimitState.UNSUPPORTED -> "No action needed on this system"
        PhantomProcessLimitState.UNAVAILABLE -> "Cannot check right now"
        null -> if (busy) "Checking" else "Not checked yet"
    }
    val healthy = state == PhantomProcessLimitState.REMOVED || state == PhantomProcessLimitState.UNSUPPORTED
    val statusContainer = if (healthy) RuntimeTheme.colorScheme.primaryContainer else RuntimeTheme.colorScheme.errorContainer
    val statusContent = if (healthy) RuntimeTheme.colorScheme.onPrimaryContainer else RuntimeTheme.colorScheme.onErrorContainer

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuntimeIcon(RuntimeIconName.Cpu, Modifier.size(24.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text("Android 12 child process limit", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(shape = RuntimeTheme.shapes.extraSmall, color = statusContainer) {
                        Text(
                            statusText,
                            style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = statusContent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !busy) {
                        RuntimeIcon(RuntimeIconName.Refresh, Modifier.size(19.dp), tint = RuntimeTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Text(
                    status?.details ?: "Read the actual system configuration to confirm whether the phantom process limit is still in effect.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )

                if (state == PhantomProcessLimitState.REMOVED || state == PhantomProcessLimitState.ACTIVE) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RuntimeTheme.shapes.small,
                        color = RuntimeTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Max phantom processes: ${status.maxPhantomProcesses ?: "System default (usually 32)"}",
                                style = RuntimeTheme.typography.labelSmall,
                            )
                            Text(
                                "Phantom process monitoring: ${when (status.monitoringEnabled) { true -> "On"; false -> "Off"; null -> "System default (on)" }}",
                                style = RuntimeTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                Text(
                    "Android 12+ monitors child processes spawned by apps, and may kill PRoot, compilers or Agent Tasks once the system limit is exceeded. This lifts the child process limit, not the Java/Kotlin thread count.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = onRemove,
                    enabled = !busy && state != PhantomProcessLimitState.REMOVED && state != PhantomProcessLimitState.UNSUPPORTED,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Processing")
                    } else {
                        Text("Lift with Shizuku / Root in one tap")
                    }
                }

                Text(
                    "You can also run this in a terminal on a computer connected to the phone:",
                    style = RuntimeTheme.typography.labelSmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.small,
                    color = RuntimeTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            adbCommand,
                            style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = RuntimeTheme.colorScheme.onSurface,
                        )
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Android 12 child process limit command", adbCommand))
                                Toast.makeText(context, "Command copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RuntimeTheme.shapes.medium,
                        ) {
                            RuntimeIcon(RuntimeIconName.Copy, Modifier.size(15.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("Copy command")
                        }
                    }
                }

                if (!message.isNullOrBlank()) {
                    Text(
                        message,
                        style = RuntimeTheme.typography.labelSmall,
                        color = if (state == PhantomProcessLimitState.REMOVED) {
                            RuntimeTheme.colorScheme.primary
                        } else {
                            RuntimeTheme.colorScheme.error
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) == true
