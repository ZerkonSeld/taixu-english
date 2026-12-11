package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.runtime.StorageRiskLevel
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.theme.semanticColors
import top.yukonga.miuix.kmp.basic.Text

/** 清理确认与条目详情弹窗；所有清理只作用于最近一次扫描生成的计划。 */
@Composable
internal fun StorageCleanupDialogs(target: CleanupDialogTarget, viewModel: StorageUsageViewModel?, dependencyBytes: Long) {
    val dismiss = { viewModel?.dismissDialog() ?: Unit }
    when (target) {
        CleanupDialogTarget.QuickSafe -> ConfirmDialog(
            "Clean expired archived logs?", "Clean now", dismiss, { viewModel?.quickSafeClean() },
            listOf("Cleans .log.gz and .log.<number> archived logs older than 7 days and unchanged since the scan", "Current logs, install resources and rollback backups are kept"),
            note = "Historical diagnostics will be deleted. Close terminals and stop running tasks first.",
        )
        CleanupDialogTarget.AllProjectBuilds -> ConfirmDialog(
            "Clean recognized project caches?", "Confirm cleanup", dismiss, { viewModel?.cleanProjectBuilds() },
            listOf(".gradle of Gradle projects and .dart_tool of Dart/Flutter projects", "build, dist, out, target and unrecognized directories are managed by the Workspace"),
            note = "The next build must regenerate caches and may need pub get; stop tasks first.", warning = true,
        )
        CleanupDialogTarget.DependencyCaches -> ConfirmDialog(
            "Clean dependency download caches?", "Clean ${formatStorageSize(dependencyBytes)}", dismiss, { viewModel?.cleanDependencyCaches() },
            listOf("Gradle downloaded dependencies, Pip / NPM / Go download caches, Cargo archives and APT packages", "Only deletes files older than 7 days and unmodified; lock files and in-progress downloads are kept"),
            note = "Requires re-downloading online; offline builds may be affected. Stop terminals, builds and services first.", warning = true,
        )
        is CleanupDialogTarget.CategoryTarget -> {
            val category = target.category
            ConfirmDialog(
                "Clean \"${category.name}\"?", "Confirm cleanup", dismiss, { viewModel?.clearCategory(category.id) },
                listOf("Estimated deletion: ${formatStorageSize(category.reclaimableBytes)} (file size)") +
                    category.entries.filter { it.cleanable }.map { "${it.name}: ${formatStorageSize(it.reclaimableBytes)}" },
                note = category.cleanupHint, warning = category.riskLevel != StorageRiskLevel.SAFE,
            )
        }
        is CleanupDialogTarget.EntryTarget -> {
            val entry = target.entry
            RuntimeAlertDialog(
                onDismissRequest = dismiss,
                title = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StorageRiskPill(entry.riskLevel)
                        DetailLine("Usage", formatStorageSize(entry.bytes))
                        DetailLine("Files", formatStorageCount(entry.fileCount))
                        if (entry.newestModified > 0) DetailLine("Last modified", formatStorageAge(entry.newestModified))
                        if (entry.group.isNotBlank()) DetailLine("Owner", entry.group)
                        DetailLine("Reclaimable", formatStorageSize(entry.reclaimableBytes))
                        Text(entry.cleanupHint ?: entry.detail, style = RuntimeTheme.typography.bodySmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant)
                        entry.path?.let {
                            Text(it, style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                        }
                        if (entry.cleanable && entry.riskLevel == StorageRiskLevel.DANGEROUS) {
                            Text("This cleanup permanently deletes the data and cannot be undone!", style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    if (entry.cleanable) RuntimeTextButton(onClick = { viewModel?.clearEntry(target.categoryId, entry.id, entry.name) }) {
                        Text("Clean ${formatStorageSize(entry.reclaimableBytes)}")
                    } else RuntimeTextButton(onClick = dismiss) { Text("Got it") }
                },
                dismissButton = if (entry.cleanable) ({ RuntimeTextButton(onClick = dismiss) { Text("Cancel") } }) else null,
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
        Text(value, style = RuntimeTheme.typography.bodyMedium, maxLines = 1)
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    bullets: List<String>,
    note: String? = null,
    warning: Boolean = false,
) = RuntimeAlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            bullets.forEach { Text("• $it", style = RuntimeTheme.typography.bodyMedium) }
            note?.let {
                Text(it, style = RuntimeTheme.typography.bodySmall,
                    color = if (warning) semanticColors().warning else RuntimeTheme.colorScheme.primary)
            }
        }
    },
    confirmButton = { RuntimeTextButton(onClick = onConfirm) { Text(confirm) } },
    dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel") } },
)
