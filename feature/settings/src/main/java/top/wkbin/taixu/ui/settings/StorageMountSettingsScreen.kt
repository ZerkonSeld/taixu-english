package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.model.StorageMountBinding
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeSwitch as Switch
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.RuntimeTopBar
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeListScrollEffects
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.ButtonDefaults
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Scaffold
import top.wkbin.taixu.ui.miuix.SwitchDefaults
import top.wkbin.taixu.ui.miuix.TopAppBarDefaults
import top.wkbin.taixu.ui.miuix.minimumInteractiveComponentSize
import top.wkbin.taixu.ui.settings.LocalizedText as Text
/**
 * 宿主与沙箱存储挂载管理 (Storage Mounts & Bindings)
 * 基于 PRoot -b 机制，实现 Android 宿主目录与 Linux 容器内的无缝双向访问
 */
@Composable
fun StorageMountSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val downloadEnabled by viewModel?.mountDownloadEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val documentsEnabled by viewModel?.mountDocumentsEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val sharedStorageEnabled by viewModel?.mountSharedStorageEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val customBindings by viewModel?.customMountBindings?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())

    // SSH 远程主系统下 PRoot 挂载不生效：挂载只在本地容器启动时通过 -b 注入，远程执行环境没有对应机制。
    val activeServerId by (previewOrNull { koinViewModel<RemoteServerViewModel>() }?.activeId?.collectAsStateWithLifecycle() ?: previewStateOf<String?>(null))
    val localMountsOnly = activeServerId != null

    var showAddDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // 待确认删除的挂载点 id（破坏性操作二次确认）
    var pendingDeleteBindingId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDeleteBinding = pendingDeleteBindingId?.let { id -> customBindings.firstOrNull { it.id == id } }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        containerColor = RuntimeTheme.colorScheme.surface,
        topBar = {
            RuntimeTopBar(
                title = "Storage mounts and sharing",
                onBack = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(runtimeScrollViewport(padding))
                .runtimeListScrollEffects(scrollBehavior.nestedScrollConnection),
            contentPadding = runtimeScrollContentPadding(padding, runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom)),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        ) {
            item {
                NoticeBanner(
                    text = "Mounts only apply to processes inside the Linux Sandbox (Terminal, Hub Agent, Build Tasks and background services), not the file browser—the file browser always accesses Host storage directly. Mounts are injected when a Session starts; after changes, only newly created Terminals / Build Tasks apply them. Full read/write also requires granting \"All files access\" in system Settings.",
                )
            }

            if (localMountsOnly) {
                item {
                    NoticeBanner(
                        text = "The current main system is an SSH remote server. Mounts only apply to the local PRoot Sandbox and are not synced to the remote server. To adjust mounts, switch back to the local system in \"Linux System Management\" first.",
                        isError = true,
                    )
                }
            }

            // 1. 系统预置快捷挂载
            item {
                PersonalizationSection("System preset quick mounts") {
                    PreferenceSurface(first = true, last = false) {
                        MountToggleRow(
                            icon = RuntimeIconName.FolderDownload,
                            title = "Downloads (Download)",
                            hostPath = "/storage/emulated/0/Download",
                            guestPath = "/sdcard/Download",
                            checked = downloadEnabled,
                            onCheckedChange = { arg0 -> viewModel?.setMountDownloadEnabled(arg0) },
                            enabled = !localMountsOnly,
                        )
                    }
                    PreferenceSurface(first = false, last = false) {
                        MountToggleRow(
                            icon = RuntimeIconName.Document,
                            title = "Documents (Documents)",
                            hostPath = "/storage/emulated/0/Documents",
                            guestPath = "/sdcard/Documents",
                            checked = documentsEnabled,
                            onCheckedChange = { arg0 -> viewModel?.setMountDocumentsEnabled(arg0) },
                            enabled = !localMountsOnly,
                        )
                    }
                    PreferenceSurface(first = false, last = true) {
                        MountToggleRow(
                            icon = RuntimeIconName.SdCard,
                            title = "Full shared storage (/sdcard)",
                            hostPath = "/storage/emulated/0",
                            guestPath = "/sdcard",
                            checked = sharedStorageEnabled,
                            onCheckedChange = { arg0 -> viewModel?.setMountSharedStorageEnabled(arg0) },
                            enabled = !localMountsOnly,
                        )
                    }
                }
            }

            // 2. 自定义映射绑定
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RuntimeSectionTitle("Custom mapping bindings", modifier = Modifier.weight(1f))
                    RuntimeIconButton(onClick = { showAddDialog = true }, enabled = !localMountsOnly,
                        contentDescription = "Add mount") {
                        RuntimeIcon(RuntimeIconName.Plus, Modifier.size(20.dp))
                    }
                }
            }

            if (customBindings.isEmpty()) {
                item {
                    RuntimeCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = RuntimeTheme.colorScheme.surfaceContainer,
                        shape = RuntimeTheme.shapes.extraLarge,
                        borderColor = Color.Transparent,
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "No custom mount points",
                                style = RuntimeTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = RuntimeTheme.colorScheme.onSurface,
                            )
                            Text(
                                "Tap \"Add mount\" above to map an Android directory into the Linux Sandbox (visible only to Terminal / Hub / Build)",
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(customBindings, key = { it.id }) { binding ->
                    RuntimeCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = RuntimeTheme.colorScheme.surfaceContainer,
                        shape = RuntimeTheme.shapes.extraLarge,
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = binding.name,
                                    style = RuntimeTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = RuntimeTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${binding.hostPath} ➔ ${binding.guestPath}",
                                    style = RuntimeTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                    ),
                                    color = RuntimeTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                // 历史版本可能存入越界路径：运行时会忽略该绑定，这里明确告知用户原因
                                val bindingError = remember(binding) { StorageMountBinding.validationError(binding) }
                                if (bindingError != null) {
                                    Text(
                                        text = "Invalid mount: $bindingError (delete and add again)",
                                        style = RuntimeTheme.typography.labelSmall,
                                        color = RuntimeTheme.colorScheme.error,
                                    )
                                }
                            }

                            Switch(
                                checked = binding.enabled,
                                onCheckedChange = { enabled ->
                                    viewModel?.toggleCustomMountBinding(binding.id, enabled)
                                },
                                enabled = !localMountsOnly,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = RuntimeTheme.colorScheme.onPrimary,
                                    checkedTrackColor = RuntimeTheme.colorScheme.primary,
                                ),
                            )

                            IconButton(
                                onClick = { pendingDeleteBindingId = binding.id },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp),
                                enabled = !localMountsOnly,
                                contentDescription = "Delete mount point ${binding.name}",
                            ) {
                                RuntimeIcon(
                                    name = RuntimeIconName.Trash,
                                    modifier = Modifier.size(16.dp),
                                    tint = RuntimeTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteBinding?.let { binding ->
        RuntimeAlertDialog(
            onDismissRequest = { pendingDeleteBindingId = null },
            title = { Text("Delete mount point", fontWeight = FontWeight.Medium) },
            text = {
                Text("Delete mount point \"${binding.name}\" (${binding.hostPath} ➔ ${binding.guestPath})? New Terminal / Build tasks will no longer map this directory.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel?.removeCustomMountBinding(binding.id)
                        pendingDeleteBindingId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuntimeTheme.colorScheme.error,
                    ),
                ) {
                    Text("Confirm delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBindingId = null }) { Text("Cancel") }
            },
        )
    }

    if (showAddDialog) {
        AddMountDialog(
            existingGuestPaths = customBindings.map { it.guestPath }.toSet(),
            onDismiss = { showAddDialog = false },
            onConfirm = { name, host, guest ->
                viewModel?.addCustomMountBinding(name, host, guest)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun MountToggleRow(
    icon: RuntimeIconName, title: String, hostPath: String, guestPath: String,
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true,
) = ToggleRow(icon, title, "$hostPath\n→ $guestPath", checked, onCheckedChange, enabled)
