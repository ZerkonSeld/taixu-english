package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSegmentedControl
import top.wkbin.taixu.ui.components.RuntimeSettingsScaffold
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.miuix.FilterChip
import top.wkbin.taixu.ui.miuix.FilterChipDefaults
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

/**
 * 存储管理：驾驶舱概览 + 树图 / 旭日图 / 多维分析四个视图。
 * 各视图组件拆在 Storage*.kt；本文件只负责状态分发与列表编排。
 */
@Composable
fun StorageUsageScreen(
    onBack: () -> Unit,
    viewModel: StorageUsageViewModel? = previewOrNull { koinViewModel() },
    previewState: StorageUsageUiState = StorageUsageUiState(),
) {
    val uiState by viewModel?.uiState?.collectAsStateWithLifecycle() ?: previewStateOf(previewState)
    val usage = uiState.usage
    val categories = uiState.filteredCategories
    uiState.dialogTarget?.let { StorageCleanupDialogs(it, viewModel, uiState.dependencyCleanableBytes) }
    val openEntry: (top.wkbin.taixu.runtime.StorageCategory, top.wkbin.taixu.runtime.StorageEntry) -> Unit = { category, entry ->
        viewModel?.openDialog(CleanupDialogTarget.EntryTarget(category.id, entry))
    }

    RuntimeSettingsScaffold(
        title = "Storage management", onBack = onBack,
        statusText = usage?.let { "${formatStorageSize(it.totalManagedBytes)} · ${formatStorageSize(it.totalReclaimableBytes)} reclaimable" } ?: "Calculating…",
        isRefreshing = uiState.refreshing, onRefresh = { viewModel?.refresh() },
        actions = {
            RuntimeIconButton(onClick = { viewModel?.refresh() }, enabled = !uiState.refreshing && uiState.cleaningAction == null,
                contentDescription = "Rescan") {
                if (uiState.refreshing) RuntimeCircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else RuntimeIcon(RuntimeIconName.Refresh, Modifier.size(20.dp))
            }
        },
    ) {
        if (usage == null) {
            item(key = "loading") { StorageLoadingCard() }
            uiState.message?.let { item(key = "notice") { NoticeBanner(it, isError = uiState.messageIsError, onDismiss = { viewModel?.dismissMessage() }) } }
            return@RuntimeSettingsScaffold
        }
        item(key = "view_mode") {
            RuntimeSegmentedControl(
                options = StorageViewMode.entries.map { it.label },
                selectedIndex = uiState.viewMode.ordinal,
                onSelect = { viewModel?.setViewMode(StorageViewMode.entries[it]) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        uiState.message?.let { message ->
            item(key = "notice") { NoticeBanner(message, isError = uiState.messageIsError, onDismiss = { viewModel?.dismissMessage() }) }
        }
        if (usage.scanWarnings.isNotEmpty() || usage.excludedMountPointCount > 0) item(key = "scan_notice") {
            StorageScanNotice(usage.scanWarnings, usage.excludedMountPointCount)
        }
        when (uiState.viewMode) {
            StorageViewMode.OVERVIEW -> {
                item(key = "dashboard") { StorageDashboardCard(usage) }
                item(key = "cleanup") {
                    StorageCleanupCard(
                        safeBytes = usage.safeCleanableBytes, dependencyBytes = uiState.dependencyCleanableBytes,
                        projectBytes = usage.projectCleanableBytes, cleaningAction = uiState.cleaningAction,
                        onQuickSafe = { viewModel?.openDialog(CleanupDialogTarget.QuickSafe) },
                        onDependencies = { viewModel?.openDialog(CleanupDialogTarget.DependencyCaches) },
                        onProjects = { viewModel?.openDialog(CleanupDialogTarget.AllProjectBuilds) },
                    )
                }
                if (uiState.workspaceCleanup.inventory != null || uiState.workspaceCleanup.plan != null || uiState.workspaceCleanup.trashBatches.isNotEmpty()) {
                    item(key = "workspace_cleanup") {
                        StorageWorkspaceCleanupCard(
                            state = uiState.workspaceCleanup,
                            onSelectWorkspace = { viewModel?.selectCleanupWorkspace(it) },
                            onGeneratePlan = { viewModel?.generateWorkspaceCleanupPlan() },
                            onTogglePath = { viewModel?.toggleWorkspacePlanPath(it) },
                            onApplyPlan = { mode -> viewModel?.applyWorkspaceCleanupPlan(mode) },
                            onRestoreBatch = { viewModel?.restoreWorkspaceTrash(it) },
                            onPurgeTrash = { viewModel?.purgeWorkspaceTrash(it) },
                        )
                    }
                }
                item(key = "auto_maintenance") {
                    StorageAutoMaintenanceCard(
                        state = uiState.autoMaintenance,
                        onToggleEnabled = { viewModel?.setAutoCleanupEnabled(it) },
                        onToggleOnlyCharging = { viewModel?.setAutoCleanupOnlyCharging(it) },
                    )
                }
                item(key = "filters") { StorageFilterBar(uiState, viewModel) }
                if (categories.isEmpty()) item(key = "empty") { StorageEmptyFilter() }
                storageCategoryItems(
                    categories = categories, totalBytes = usage.totalManagedBytes, expanded = uiState.expandedCategories,
                    cleaningAction = uiState.cleaningAction, onToggle = { viewModel?.toggleCategory(it) },
                    onCleanCategory = { viewModel?.openDialog(CleanupDialogTarget.CategoryTarget(it)) }, onEntry = openEntry,
                )
            }
            StorageViewMode.TREEMAP -> {
                item(key = "filters") { StorageFilterBar(uiState, viewModel, showSort = false) }
                item(key = "treemap") {
                    StorageTreemapCard(categories, uiState.focusCategoryId, { viewModel?.focusCategory(it) }, openEntry)
                }
            }
            StorageViewMode.SUNBURST -> {
                item(key = "filters") { StorageFilterBar(uiState, viewModel, showSort = false) }
                item(key = "sunburst") { StorageSunburstCard(categories, openEntry) }
            }
            StorageViewMode.INSIGHTS -> storageInsightItems(usage)
        }
    }
}

@Composable
private fun StorageFilterBar(state: StorageUsageUiState, viewModel: StorageUsageViewModel?, showSort: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            items(StorageFilter.entries, key = { "filter_${it.name}" }) { filter ->
                StorageChip(filter.label, state.activeFilter == filter) { viewModel?.setFilter(filter) }
            }
            if (showSort) items(StorageSort.entries, key = { "sort_${it.name}" }) { sort ->
                StorageChip(sort.label, state.sort == sort) { viewModel?.setSort(sort) }
            }
        }
    }
}

@Composable
private fun StorageChip(label: String, selected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label, style = RuntimeTheme.typography.labelMedium, maxLines = 1) },
    colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = RuntimeTheme.colorScheme.primaryContainer,
        selectedLabelColor = RuntimeTheme.colorScheme.onPrimaryContainer,
    ),
)

@Composable
private fun StorageLoadingCard() = SettingsDetailCard(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RuntimeCircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Column {
            Text("Deep scanning storage…", style = RuntimeTheme.typography.bodyMedium)
            Text("Analyzing Linux Sandbox, dev environments, plugins, caches and Workspace one by one", style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StorageEmptyFilter() = SettingsDetailCard(Modifier.fillMaxWidth()) {
    Text("No matching entries for the current filter", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
}

/** Keep diagnostic paths out of the main storage overview. */
@Composable
private fun StorageScanNotice(warnings: List<String>, excludedMounts: Int) {
    var showDetails by remember(warnings) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RuntimeIcon(RuntimeIconName.Info, Modifier.size(18.dp), tint = RuntimeTheme.colorScheme.onSurfaceVariant)
        val text = buildList {
            if (warnings.isNotEmpty()) add("Some directories were not counted")
            if (excludedMounts > 0) add("Skipped $excludedMounts restricted mount entries")
        }.joinToString("; ")
        Text(text, Modifier.weight(1f), style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (warnings.isNotEmpty()) RuntimeTextButton(onClick = { showDetails = true }) {
            Text("Details", style = RuntimeTheme.typography.labelMedium, maxLines = 1)
        }
    }
    if (showDetails) RuntimeAlertDialog(
        onDismissRequest = { showDetails = false },
        title = { Text("Scan details") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Some directories could not be fully read, so the usage shown may be lower than actual. Details recorded during the scan are below (up to 20 entries).")
                warnings.forEach {
                    Text(it, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { RuntimeTextButton(onClick = { showDetails = false }) { Text("Close") } },
    )
}
