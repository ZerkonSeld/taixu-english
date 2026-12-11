package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleBackground
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.wkbin.taixu.core.model.WorkspaceCleanupItem
import top.wkbin.taixu.core.model.WorkspaceCleanupPlan
import top.wkbin.taixu.core.model.WorkspaceCleanupTier
import top.wkbin.taixu.core.model.WorkspaceDeletionMode
import top.wkbin.taixu.core.model.WorkspaceTrashBatch
import top.wkbin.taixu.runtime.cleanup.WorkspaceCleanupInventory
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeFilledTonalButton
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.miuix.FilterChip
import top.wkbin.taixu.ui.miuix.FilterChipDefaults
import top.wkbin.taixu.ui.miuix.HorizontalDivider
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.theme.semanticColors
import top.yukonga.miuix.kmp.basic.Text

@Immutable
data class WorkspaceCleanupUiState(
    val workspaces: List<String> = emptyList(),
    val selectedWorkspace: String = "default",
    val inventory: WorkspaceCleanupInventory? = null,
    val plan: WorkspaceCleanupPlan? = null,
    val selectedPaths: Set<String> = emptySet(),
    val trashBatches: List<WorkspaceTrashBatch> = emptyList(),
    val busy: Boolean = false,
)

/** 工作区登记清理与回收站卡片：先生成分级计划并勾选确认，默认进同分区回收站可撤销。 */
@Composable
internal fun StorageWorkspaceCleanupCard(
    state: WorkspaceCleanupUiState,
    onSelectWorkspace: (String) -> Unit,
    onGeneratePlan: () -> Unit,
    onTogglePath: (String) -> Unit,
    onApplyPlan: (WorkspaceDeletionMode?) -> Unit,
    onRestoreBatch: (String) -> Unit,
    onPurgeTrash: (String?) -> Unit,
) {
    var confirmApplyMode by remember { mutableStateOf<Pair<Boolean, WorkspaceDeletionMode?>>(false to null) }
    var confirmPurgeBatch by remember { mutableStateOf<Pair<Boolean, String?>>(false to null) }

    val plan = state.plan
    val actionableItems = remember(plan) {
        plan?.items.orEmpty().filter { it.tier != WorkspaceCleanupTier.PROTECTED }
    }
    val selectedItems = remember(actionableItems, state.selectedPaths) {
        actionableItems.filter { it.relativePath in state.selectedPaths }
    }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.sizeBytes } }

    if (confirmApplyMode.first && plan != null) {
        val mode = confirmApplyMode.second
        val modeLabel = when (mode) {
            WorkspaceDeletionMode.DIRECT -> "Delete permanently (frees space immediately, cannot be undone)"
            WorkspaceDeletionMode.TRASH -> "Move all to same-partition trash (undoable within 7 days)"
            null -> "Use recommended mode (regular files to trash, rebuildable artifacts ≥100MB freed directly)"
        }
        RuntimeAlertDialog(
            onDismissRequest = { confirmApplyMode = false to null },
            title = { Text("Confirm cleaning ${selectedItems.size} files?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Estimated: ${formatStorageSize(selectedBytes)}", style = RuntimeTheme.typography.bodyMedium)
                    Text("Mode: $modeLabel", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                    Text("Unregistered files, sources/keys and Git-protected files are automatically excluded.", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                RuntimeTextButton(onClick = {
                    confirmApplyMode = false to null
                    onApplyPlan(mode)
                }) { Text("Confirm") }
            },
            dismissButton = {
                RuntimeTextButton(onClick = { confirmApplyMode = false to null }) { Text("Cancel") }
            },
        )
    }

    if (confirmPurgeBatch.first) {
        val batchId = confirmPurgeBatch.second
        RuntimeAlertDialog(
            onDismissRequest = { confirmPurgeBatch = false to null },
            title = { Text(if (batchId == null) "Empty all trash?" else "Permanently delete this trash batch?") },
            text = {
                Text(
                    "Permanent deletion cannot be undone and frees the disk space immediately.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                RuntimeTextButton(onClick = {
                    confirmPurgeBatch = false to null
                    onPurgeTrash(batchId)
                }) { Text("Empty permanently", color = RuntimeTheme.colorScheme.error) }
            },
            dismissButton = {
                RuntimeTextButton(onClick = { confirmPurgeBatch = false to null }) { Text("Cancel") }
            },
        )
    }

    SettingsDetailCard(Modifier.fillMaxWidth()) {
        Text("Workspace registry cleanup & trash", style = RuntimeTheme.typography.titleMedium)
        Text(
            "Tiered cleanup based on the file registry and the .taixu-tmp/ managed temp area; unregistered files are kept by default, and deletions go to the same-partition trash by default.",
            style = RuntimeTheme.typography.bodySmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )

        if (state.workspaces.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.workspaces, key = { it }) { ws ->
                    FilterChip(
                        selected = ws == state.selectedWorkspace,
                        onClick = { onSelectWorkspace(ws) },
                        label = { Text(if (ws == "default") "Default Workspace" else ws, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(),
                    )
                }
            }
        }

        state.inventory?.let { inv ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CleanupStatTile("Registered", "${inv.registeredCount} · ${formatStorageSize(inv.registeredBytes)}", null, Modifier.weight(1f))
                CleanupStatTile("Unregistered (kept)", "${inv.unregisteredCount} · ${formatStorageSize(inv.unregisteredBytes)}", null, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CleanupStatTile("Managed temp area", "${inv.managedTempCount} · ${formatStorageSize(inv.managedTempBytes)}", semanticColors().success, Modifier.weight(1f))
                CleanupStatTile("Trash usage", "${inv.trashBatchCount} batches · ${formatStorageSize(inv.trashBytes)}", null, Modifier.weight(1f))
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RuntimeFilledTonalButton(
                onClick = onGeneratePlan,
                enabled = !state.busy,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(if (state.busy) "Processing…" else if (plan == null) "Generate Cleanup Plan" else "Regenerate Plan")
            }
            if (selectedItems.isNotEmpty()) {
                RuntimeOutlinedButton(
                    onClick = { confirmApplyMode = true to null },
                    enabled = !state.busy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("Clean ${selectedItems.size} selected items (${formatStorageSize(selectedBytes)})")
                }
            }
        }

        if (plan != null) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(
                "Cleanup plan: low risk ${formatStorageSize(plan.lowRiskBytes)} · recommended ${formatStorageSize(plan.recommendedBytes)} · needs review ${formatStorageSize(plan.reviewOnlyBytes)} · protected ${formatStorageSize(plan.protectedBytes)}",
                style = RuntimeTheme.typography.labelMedium,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            if (actionableItems.isEmpty()) {
                Text("The current Workspace has no registered or managed temporary files to clean.", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            } else {
                actionableItems.take(24).forEach { item ->
                    WorkspacePlanItemRow(
                        item = item,
                        selected = item.relativePath in state.selectedPaths,
                        onToggle = { onTogglePath(item.relativePath) },
                    )
                }
                if (actionableItems.size > 24) {
                    Text("…${actionableItems.size - 24} more items not shown", style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (state.trashBatches.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Recycle Bin Batches (undoable)", style = RuntimeTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                RuntimeTextButton(onClick = { confirmPurgeBatch = true to null }, enabled = !state.busy) {
                    Text("Empty All", color = RuntimeTheme.colorScheme.error)
                }
            }
            state.trashBatches.take(6).forEach { batch ->
                WorkspaceTrashBatchRow(
                    batch = batch,
                    enabled = !state.busy,
                    onRestore = { onRestoreBatch(batch.batchId) },
                    onPurge = { confirmPurgeBatch = true to batch.batchId },
                )
            }
        }

        val recentLogs = state.inventory?.recentLogs.orEmpty()
        if (recentLogs.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Recent Cleanup History", style = RuntimeTheme.typography.titleSmall)
            recentLogs.take(3).forEach { log ->
                Text(
                    "${formatTime(log.executedAt)} · ${log.summary}",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WorkspacePlanItemRow(item: WorkspaceCleanupItem, selected: Boolean, onToggle: () -> Unit) {
    val tierLabel = when (item.tier) {
        WorkspaceCleanupTier.LOW_RISK -> "Low risk"
        WorkspaceCleanupTier.RECOMMENDED -> "Recommended"
        WorkspaceCleanupTier.REVIEW_ONLY -> "Awaiting confirmation"
        WorkspaceCleanupTier.PROTECTED -> "Protected"
    }
    val modeLabel = if (item.recommendedMode == WorkspaceDeletionMode.DIRECT) "Direct delete" else "Recycle Bin"
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (selected) "☑" else "☐", style = RuntimeTheme.typography.titleSmall, color = RuntimeTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(item.relativePath, style = RuntimeTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$tierLabel · $modeLabel · ${formatStorageSize(item.sizeBytes)}" +
                    item.purpose.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WorkspaceTrashBatchRow(
    batch: WorkspaceTrashBatch,
    enabled: Boolean,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "${batch.entries.size} files · ${formatStorageSize(batch.totalBytes)}",
                style = RuntimeTheme.typography.bodyMedium,
                maxLines = 1,
            )
            Text(
                "Created ${formatTime(batch.createdAt)} · Expires ${formatTime(batch.expiresAt)}",
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        RuntimeTextButton(onClick = onRestore, enabled = enabled) { Text("Revoke") }
        RuntimeTextButton(onClick = onPurge, enabled = enabled) { Text("Clear", color = RuntimeTheme.colorScheme.error) }
    }
}

@Composable
private fun CleanupStatTile(label: String, value: String, accent: Color?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .squircleBackground(RuntimeTheme.colorScheme.surfaceContainerLow, cornerRadius = 12.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = RuntimeTheme.typography.titleSmall, color = accent ?: RuntimeTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatTime(epochMs: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
