package top.wkbin.taixu.harness.plugins

import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.core.model.WorkspaceCleanupPlan
import top.wkbin.taixu.core.model.WorkspaceCleanupTier
import top.wkbin.taixu.core.model.WorkspaceDeletionMode
import top.wkbin.taixu.plugin.api.PluginDescriptor
import top.wkbin.taixu.plugin.api.PluginExtension
import top.wkbin.taixu.plugin.api.PluginExtensionPoint
import top.wkbin.taixu.runtime.cleanup.WorkspaceCleanupEngine

private val CLEANUP_TOOLS = listOf("inventory", "plan", "apply", "trash-list", "trash-restore", "trash-purge")
private const val MAX_PLAN_ITEMS = 60
private const val MAX_OUTPUT_CHARS = 12_000

/**
 * 工作区清理插件：Agent 先读登记清单与历史清理日志，再由宿主生成分级计划；
 * 执行与回收站操作走插件审批门控，未登记/受保护文件由引擎硬性拒绝。
 */
fun workspaceCleanupPlugin(engine: WorkspaceCleanupEngine): HarnessPlugin = HarnessPlugin(
    descriptor = PluginDescriptor(
        id = "taixu.workspace-cleanup",
        version = "1.0.0",
        extensions = CLEANUP_TOOLS.map { PluginExtension(it, PluginExtensionPoint.TOOL) },
    ),
    tools = listOf(
        PluginTool(
            id = "inventory",
            description = "Read before cleanup: summarizes the Workspace file registry (category/size), unregistered files (kept by default), managed temp area .taixu-tmp/, trash usage and recent cleanup logs. Read-only.",
            schema = workspaceOnlySchema(),
        ) { request ->
            val inv = engine.inspectInventory(workspaceOf(request))
            val text = buildString {
                appendLine("Workspace: ${inv.workspace}")
                appendLine("Registered: ${inv.registeredCount} files / ${fmt(inv.registeredBytes)}")
                appendLine("Unregistered (kept by default, never auto-cleaned): ${inv.unregisteredCount} files / ${fmt(inv.unregisteredBytes)}")
                appendLine("Managed temp area: ${inv.managedTempCount} files / ${fmt(inv.managedTempBytes)}")
                appendLine("Trash: ${inv.trashBatchCount} batches / ${fmt(inv.trashBytes)}")
                if (inv.categoryBreakdown.isNotEmpty()) {
                    appendLine("Categories: " + inv.categoryBreakdown.entries.joinToString(", ") { (c, v) -> "${c.name} ${v.first} files/${fmt(v.second)}" })
                }
                if (inv.recentLogs.isEmpty()) appendLine("Recent cleanups: none")
                else {
                    appendLine("Recent cleanups:")
                    inv.recentLogs.take(5).forEach { appendLine("- ${it.executedAt} ${it.summary}${it.trashBatchId?.let { b -> " · trash batch $b" }.orEmpty()}") }
                }
            }
            PluginToolOutput(true, text.take(MAX_OUTPUT_CHARS))
        },
        PluginTool(
            id = "plan",
            description = "Generate a tiered cleanup plan (deletes nothing): LOW_RISK low risk / RECOMMENDED recommended / REVIEW_ONLY confirm item by item / PROTECTED forbidden. Returns a plan_id; show the plan to the user for confirmation before apply. Files registered by the current Session are automatically protected.",
            schema = workspaceOnlySchema(),
        ) { request ->
            val plan = engine.generatePlan(workspaceOf(request), activeSessionIds = setOf(request.sessionId).filter { it.isNotBlank() }.toSet())
            PluginToolOutput(true, renderPlan(plan).take(MAX_OUTPUT_CHARS))
        },
        PluginTool(
            id = "apply",
            description = "Execute cleanup by plan_id (requires the user to have confirmed the plan). By default only LOW_RISK is processed; use tiers to extend to RECOMMENDED/REVIEW_ONLY, or paths to specify exactly. PROTECTED files are always refused. By default files are moved to the trash and can be undone; mode=direct frees space immediately.",
            schema = pluginObjectSchema(
                required = listOf("plan_id"),
                properties = mapOf(
                    "plan_id" to pluginStringProperty("Plan ID returned by plan"),
                    "tiers" to pluginStringArrayProperty("Tiers to clean, default [\"LOW_RISK\"]", "LOW_RISK / RECOMMENDED / REVIEW_ONLY"),
                    "paths" to pluginStringArrayProperty("Exactly specified relative paths; tiers is ignored when provided", "Workspace-relative path"),
                    "mode" to pluginStringProperty("Optional: trash (default, as recommended) or direct (delete directly without the trash)"),
                ),
            ),
        ) { request ->
            val planId = request.arguments["plan_id"]?.jsonPrimitive?.content.orEmpty()
            val tiers = stringList(request.arguments, "tiers")
                .mapNotNull { runCatching { WorkspaceCleanupTier.valueOf(it.trim().uppercase()) }.getOrNull() }
                .filter { it != WorkspaceCleanupTier.PROTECTED }.toSet()
                .ifEmpty { setOf(WorkspaceCleanupTier.LOW_RISK) }
            val paths = stringList(request.arguments, "paths").takeIf { it.isNotEmpty() }?.toSet()
            val mode = when (request.arguments["mode"]?.jsonPrimitive?.content?.trim()?.lowercase()) {
                "direct" -> WorkspaceDeletionMode.DIRECT
                "trash" -> WorkspaceDeletionMode.TRASH
                else -> null
            }
            when (val result = engine.applyPlan(planId, paths, tiers, mode, request.sessionId.ifBlank { null })) {
                is AppResult.Success -> PluginToolOutput(true, buildString {
                    append("Cleanup complete: ").append(result.data.summary)
                    result.data.trashBatchId?.let { append("\nTrash batch: ").append(it).append(" (can be undone with trash-restore within 7 days)") }
                    if (result.data.trashedBytes > 0) append("\nNote: trashed files still take up space until trash-purge actually frees it.")
                })
                is AppResult.Failure -> PluginToolOutput(false, "Cleanup not executed: ${result.error.message}")
            }
        },
        PluginTool(
            id = "trash-list",
            description = "List Workspace trash batches (batch ID, file count, size, expiry time). Read-only.",
            schema = workspaceOnlySchema(),
        ) { request ->
            val batches = engine.listTrashBatches(workspaceOf(request))
            val text = if (batches.isEmpty()) "Trash is empty" else batches.joinToString("\n") {
                "${it.batchId} · ${it.entries.size} files · ${fmt(it.totalBytes)} · expires ${it.expiresAt}"
            }
            PluginToolOutput(true, text.take(MAX_OUTPUT_CHARS))
        },
        PluginTool(
            id = "trash-restore",
            description = "Undo a cleanup by batch, restoring trashed files to their original paths; if a file with the same name already exists at the original path, it is skipped and not overwritten.",
            schema = batchSchema(required = true),
        ) { request ->
            val batchId = request.arguments["batch_id"]?.jsonPrimitive?.content.orEmpty()
            when (val r = engine.restoreTrashBatch(workspaceOf(request), batchId)) {
                is AppResult.Success -> PluginToolOutput(true,
                    "Restored ${r.data.restoredCount} files (${fmt(r.data.restoredBytes)}), skipped ${r.data.skippedCount} name conflicts, ${r.data.failedCount} failed")
                is AppResult.Failure -> PluginToolOutput(false, "Restore failed: ${r.error.message}")
            }
        },
        PluginTool(
            id = "trash-purge",
            description = "Permanently empty the trash to actually free disk space (cannot be undone). Provide batch_id to purge only that batch; omit to empty everything.",
            schema = batchSchema(required = false),
        ) { request ->
            val batchId = request.arguments["batch_id"]?.jsonPrimitive?.content
            when (val r = engine.purgeTrash(workspaceOf(request), batchId)) {
                is AppResult.Success -> PluginToolOutput(true, "Permanently deleted ${r.data.purgedBatches} batches, freed ${fmt(r.data.releasedBytes)}")
                is AppResult.Failure -> PluginToolOutput(false, "Purge failed: ${r.error.message}")
            }
        },
    ),
)

private fun workspaceOnlySchema(): JsonObject = pluginObjectSchema(
    required = emptyList(),
    properties = mapOf("workspace" to pluginStringProperty("Workspace name; defaults to the current Session's Workspace if omitted")),
)

private fun batchSchema(required: Boolean): JsonObject = pluginObjectSchema(
    required = if (required) listOf("batch_id") else emptyList(),
    properties = mapOf(
        "workspace" to pluginStringProperty("Workspace name; defaults to the current Session's Workspace if omitted"),
        "batch_id" to pluginStringProperty("Trash batch ID (returned by trash-list or apply)"),
    ),
)

private fun workspaceOf(request: PluginToolRequest): String =
    request.arguments["workspace"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: request.workspace

private fun stringList(arguments: JsonObject, key: String): List<String> = when (val value = arguments[key]) {
    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) }
    is JsonPrimitive -> value.content.split(',').map(String::trim).filter(String::isNotBlank)
    else -> emptyList()
}

private fun renderPlan(plan: WorkspaceCleanupPlan): String = buildString {
    appendLine("plan_id: ${plan.planId} (Workspace ${plan.workspace})")
    appendLine("Low risk ${fmt(plan.lowRiskBytes)} · Recommended ${fmt(plan.recommendedBytes)} · Needs item-by-item confirmation ${fmt(plan.reviewOnlyBytes)} · Protected ${fmt(plan.protectedBytes)}")
    appendLine("${plan.unregisteredCount} unregistered files (${fmt(plan.unregisteredBytes)}) are kept by default and excluded from automatic cleanup")
    plan.warnings.forEach { appendLine("⚠ $it") }
    val actionable = plan.items.filter { it.tier != WorkspaceCleanupTier.PROTECTED }
    if (actionable.isEmpty()) {
        appendLine("No files to clean.")
        return@buildString
    }
    appendLine("Cleanable items (path | tier | size | category | source | suggested method | note):")
    actionable.take(MAX_PLAN_ITEMS).forEach { item ->
        append("- ").append(item.relativePath).append(" | ").append(item.tier.name).append(" | ").append(fmt(item.sizeBytes))
        append(" | ").append(item.category.name)
        append(" | ").append(listOfNotNull(item.originTool, item.sessionId?.take(12)).joinToString("@").ifBlank { "-" })
        append(" | ").append(item.recommendedMode.name)
        append(" | ").append(listOf(item.purpose, item.recoveryHint).filter(String::isNotBlank).joinToString("; ").ifBlank { "-" })
        appendLine()
    }
    if (actionable.size > MAX_PLAN_ITEMS) appendLine("…${actionable.size - MAX_PLAN_ITEMS} more items not listed")
}

private fun fmt(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
