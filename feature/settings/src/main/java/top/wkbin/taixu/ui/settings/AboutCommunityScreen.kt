package top.wkbin.taixu.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.model.AppUpdateInfo
import top.wkbin.taixu.core.model.UpdateCheckState
import top.wkbin.taixu.feature.settings.R
import top.wkbin.taixu.ui.components.MarkdownText
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeLinearProgressIndicator as LinearProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeSettingsScaffold
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import top.wkbin.taixu.ui.settings.LocalizedText as Text
/**
 * 二级子页 4：关于、版本更新与官方社区
 */
@Composable
fun AboutCommunityScreen(
    onBack: () -> Unit,
    onOpenSponsor: () -> Unit,
    onOpenLicenses: () -> Unit,
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val autoCheckUpdates by viewModel?.autoCheckUpdates?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val updateCheckState by viewModel?.updateCheckState?.collectAsStateWithLifecycle() ?: previewStateOf(UpdateCheckState.Idle)
    val downloadProgress by viewModel?.downloadProgress?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val isDownloading by viewModel?.isDownloading?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val context = androidx.compose.ui.platform.LocalContext.current
    var showAboutDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showReleaseNotesDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val currentReleaseNotes by viewModel?.currentReleaseNotes?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val isLoadingReleaseNotes by viewModel?.isLoadingReleaseNotes?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val currentVersion = rememberAppVersion()

    // 版本更新弹窗
    when (val state = updateCheckState) {
        is UpdateCheckState.Success -> {
            if (state.info.hasUpdate) {
                UpdateInfoDialog(
                    info = state.info,
                    downloadProgress = downloadProgress,
                    isDownloading = isDownloading,
                    onDownload = { state.info.apkDownloadUrl?.let { viewModel?.downloadAndInstall(it) } },
                    onOpenBrowser = { openBrowser(context, state.info.releaseUrl) },
                    onDismiss = { viewModel?.clearUpdateState() },
                )
            } else {
                RuntimeAlertDialog(
                    onDismissRequest = { viewModel?.clearUpdateState() },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RuntimeIcon(RuntimeIconName.Check, Modifier.size(22.dp), tint = successStatusColor())
                            Text("Already the latest version", fontWeight = FontWeight.Medium)
                        }
                    },
                    text = {
                        Text("Current TaiXu version v${state.info.currentVersion} is the latest stable release; no update needed.")
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel?.clearUpdateState() }) {
                            Text("OK")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            viewModel?.clearUpdateState()
                            viewModel?.loadCurrentReleaseNotes(currentVersion)
                            showReleaseNotesDialog = true
                        }) {
                            Text("Release notes")
                        }
                    },
                )
            }
        }
        is UpdateCheckState.Error -> {
            RuntimeAlertDialog(
                onDismissRequest = { viewModel?.clearUpdateState() },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RuntimeIcon(RuntimeIconName.Alert, Modifier.size(22.dp), tint = RuntimeTheme.colorScheme.error)
                        Text("Update check failed")
                    }
                },
                text = { Text(state.message) },
                confirmButton = {
                    TextButton(onClick = { viewModel?.clearUpdateState() }) {
                        Text("Got it")
                    }
                },
            )
        }
        else -> Unit
    }

    if (showAboutDialog) {
        AboutAppDialog(
            onDismiss = { showAboutDialog = false },
            onOpenReleaseNotes = {
                showAboutDialog = false
                viewModel?.loadCurrentReleaseNotes(currentVersion)
                showReleaseNotesDialog = true
            },
        )
    }

    if (showReleaseNotesDialog) {
        VersionReleaseNotesDialog(
            version = currentVersion,
            releaseNotes = currentReleaseNotes,
            isLoading = isLoadingReleaseNotes,
            onDismiss = { showReleaseNotesDialog = false },
            onOpenHistory = { openBrowser(context, "https://github.com/taixu-lab/taixu/releases") },
        )
    }

    RuntimeSettingsScaffold(
        title = "About & Community", onBack = onBack,
    ) {
        item {
            RuntimeSectionTitle("App version & updates")
            PreferenceSegments {
                row {
                    SettingsRow(RuntimeIconName.Update, "Check for updates", "Automatic detection and online upgrade via GitHub Releases",
                        onClick = { if (updateCheckState !is UpdateCheckState.Checking) viewModel?.checkForUpdates(currentVersion) })
                }
                row {
                    SettingsRow(RuntimeIconName.Document, "Changelog", "View release notes and highlights for the current version (v$currentVersion)",
                        onClick = { viewModel?.loadCurrentReleaseNotes(currentVersion); showReleaseNotesDialog = true })
                }
                row {
                    ToggleRow(RuntimeIconName.Update, "Check for updates on startup", "Silently check for new versions in the background when the app starts",
                        checked = autoCheckUpdates, change = { viewModel?.setAutoCheckUpdates(it) })
                }
                row {
                    SettingsRow(RuntimeIconName.Sparkles, "Replay feature tour", "Show the first-use guides again for Plugin Center, Workshop, multi-session Terminal, etc.",
                        onClick = {
                            viewModel?.replayFirstUseGuides()
                            Toast.makeText(context, "Feature tour reset; it will show again next time you open the corresponding page", Toast.LENGTH_SHORT).show()
                        })
                }
            }
        }

        item {
            RuntimeSectionTitle("Official community & open source")
            PreferenceSegments {
                row { SettingsRow(RuntimeIconName.Github, "GitHub open-source project", "https://github.com/taixu-lab/taixu · Stars appreciated", onClick = { openBrowser(context, "https://github.com/taixu-lab/taixu") }) }
                row { SettingsRow(RuntimeIconName.Qq, "Official QQ group", "Group: 964382207 · Tap to join / copy group number", onClick = { joinQqGroup(context, "964382207") }) }
                row { SettingsRow(RuntimeIconName.Sponsor, "Sponsor", "Sponsor TaiXu · Support ongoing open-source development", onClick = onOpenSponsor) }
                row { SettingsRow(RuntimeIconName.Document, stringResource(R.string.settings_oss_entry_title), stringResource(R.string.settings_oss_entry_subtitle), onClick = onOpenLicenses) }
                row { SettingsRow(RuntimeIconName.Info, "About TaiXu", "Native Android Linux PRoot Sandbox and AI pairing hub", onClick = { showAboutDialog = true }) }
            }
        }
    }
}

@Composable
private fun AboutAppDialog(
    onDismiss: () -> Unit,
    onOpenReleaseNotes: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appVersion = rememberAppVersion()
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuntimeIcon(name = RuntimeIconName.Package, modifier = Modifier.size(24.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text("TaiXu", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Native Android Linux PRoot Sandbox and AI pair-programming hub", style = RuntimeTheme.typography.bodyMedium)
                Text("Version: v$appVersion", style = RuntimeTheme.typography.labelMedium, color = RuntimeTheme.colorScheme.primary)
                Text("Architecture: aarch64 · chroot-less user-space virtualization", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                Text("License: GNU GPL-3.0 License", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onOpenReleaseNotes,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                ) {
                    RuntimeIcon(RuntimeIconName.Document, Modifier.size(16.dp), RuntimeTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text("Release notes for this version")
                }
                OutlinedButton(
                    onClick = { joinQqGroup(context, "964382207") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                ) {
                    RuntimeIcon(RuntimeIconName.Chat, Modifier.size(16.dp), RuntimeTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text("Join the QQ group (964382207)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        },
    )
}

@Composable
private fun UpdateInfoDialog(
    info: AppUpdateInfo,
    downloadProgress: Float?,
    isDownloading: Boolean,
    onDownload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    RuntimeAlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuntimeIcon(RuntimeIconName.Refresh, Modifier.size(24.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text("New version available v${info.latestVersion}", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = RuntimeTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    shape = RuntimeTheme.shapes.chip,
                ) {
                    Text(
                        text = "Current version: v${info.currentVersion}  ➔  Latest version: v${info.latestVersion}",
                        style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = RuntimeTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                if (info.releaseNotes.isNotBlank()) {
                    Text(
                        text = "Changelog:",
                        style = RuntimeTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    )
                    Surface(
                        color = RuntimeTheme.colorScheme.surfaceContainerHigh,
                        shape = RuntimeTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MarkdownText(
                            markdown = info.releaseNotes,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Downloading update package...", style = RuntimeTheme.typography.labelMedium, color = RuntimeTheme.colorScheme.primary)
                        if (downloadProgress != null) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RuntimeTheme.shapes.tiny),
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RuntimeTheme.shapes.tiny),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (info.apkDownloadUrl != null) {
                TextButton(
                    onClick = onDownload,
                    enabled = !isDownloading,
                ) {
                    Text(if (isDownloading) "Downloading…" else "Update")
                }
            } else {
                TextButton(onClick = onOpenBrowser) {
                    Text("Download from GitHub")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isDownloading) {
                Text("Later")
            }
        },
    )
}

@Composable
private fun VersionReleaseNotesDialog(
    version: String,
    releaseNotes: String?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuntimeIcon(RuntimeIconName.Document, Modifier.size(24.dp), tint = RuntimeTheme.colorScheme.onSurface)
                Text("TaiXu v$version release notes", fontWeight = FontWeight.Medium)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isLoading && releaseNotes.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(32.dp))
                    }
                } else if (!releaseNotes.isNullOrBlank()) {
                    Surface(
                        color = RuntimeTheme.colorScheme.surfaceContainerHigh,
                        shape = RuntimeTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MarkdownText(
                            markdown = releaseNotes,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else {
                    Text(stringResource(R.string.settings_release_notes_unavailable), color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onOpenHistory) { Text("All", maxLines = 1) }
        },
    )
}
