package top.wkbin.taixu.harness.plugins

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotAssignment
import top.wkbin.taixu.core.model.bot.BotAssignmentRequest
import top.wkbin.taixu.core.model.bot.BotAssignmentStatus
import top.wkbin.taixu.core.model.bot.BotWorkBatch
import top.wkbin.taixu.core.model.bot.BotWorkBatchStatus
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.harness.bot.BotAssignmentRuntime
import top.wkbin.taixu.harness.bot.BotAssignmentTracker
import top.wkbin.taixu.harness.groupchat.GroupTurnOutcome

internal fun PluginToolRequest.stringArray(name: String): List<String> =
    (arguments[name] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
        ?.filter { it.isNotBlank() }
        .orEmpty()

internal fun newAssignment(
    target: Bot,
    group: GroupChat?,
    task: String,
    writePaths: List<String>,
    sessionId: String? = null,
    now: Long = System.currentTimeMillis(),
    dependsOn: List<String> = emptyList(),
): BotAssignment {
    val taskId = UUID.randomUUID().toString()
    return BotAssignment(
        id = taskId,
        groupId = group?.id,
        botId = target.id,
        botName = target.name,
        title = task.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            .take(60)
            .ifBlank { "Untitled task" },
        task = task,
        status = BotAssignmentStatus.RUNNING,
        writePaths = writePaths,
        createdAt = now,
        startedAt = now,
        sessionId = sessionId ?: target.sessionId,
        laneName = null,
        dependsOn = dependsOn,
    )
}

internal suspend fun unmetDependencies(
    assignments: BotAssignmentTracker,
    dependsOn: List<String>,
): List<String> = dependsOn.distinct().mapNotNull { id ->
    val dependency = assignments.get(id)
    when {
        dependency == null -> "$id (does not exist)"
        dependency.status != BotAssignmentStatus.COMPLETED -> "$id (${statusLabel(dependency.status)})"
        else -> null
    }
}

internal fun formatAssignmentReport(
    assignment: BotAssignment,
    result: GroupTurnOutcome,
): String {
    val mark = if (result.failed) "⚠️" else "✅"
    val status = if (result.failed) "Execution incomplete" else "Lead delegation completed in group chat"
    val truncated = if (result.text.length > BOT_BACKGROUND_SUMMARY_CHARS) "\n\n… (result truncated)" else ""
    return "$mark **${assignment.botName}** $status (task ${assignment.id})\n\n" +
        result.text.take(BOT_BACKGROUND_SUMMARY_CHARS) + truncated
}

internal fun botAssignmentTools(
    botRepository: PersonaBotRepository,
    groupRepository: GroupChatRepository,
    assignments: BotAssignmentTracker,
    runtime: (() -> BotAssignmentRuntime)? = null,
): List<PluginTool> {
    val listSchema = pluginObjectSchema(
        emptyList(),
        mapOf("group_id" to pluginStringProperty("Optional group chat ID; if omitted, lists the 20 most recent delegations")),
    )
    val idSchema = pluginObjectSchema(
        required = listOf("assignment_id"),
        properties = mapOf("assignment_id" to pluginStringProperty("Task ID returned by assign-task")),
    )
    return listOf(
        PluginTool(
            id = "list-assignments",
            description = "List delegated tasks in the group chat (grouped by work batch, including running and historical), for checking progress, acceptance results and dependency prerequisites. Viewing is limited to the current team; modification is limited to the original dispatching owner.",
            schema = listSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            val requestedGroupId = request.arguments["group_id"]?.jsonPrimitive?.content
            val rows = (if (requestedGroupId.isNullOrBlank()) {
                assignments.listRecent(20)
            } else {
                val group = resolveGroup(caller, requestedGroupId, groupRepository)
                    ?: return@PluginTool PluginToolOutput(false, "Group chat not found or you are not a member")
                assignments.listForGroup(group.id).take(30)
            }).filter { assignmentInSessionGroup(request.sessionId, it, botRepository) && canInspectAssignment(caller, it, groupRepository) }
            if (rows.isEmpty()) {
                PluginToolOutput(true, "(No delegated tasks yet)")
            } else {
                val batches = rows.mapNotNull { it.batchId }.distinct()
                    .mapNotNull { assignments.getBatch(it) }
                    .associateBy { it.id }
                PluginToolOutput(true, formatAssignmentRows(rows, batches).take(BOT_TOOL_MAX_CHARS))
            }
        },
        PluginTool(
            id = "inspect-assignment",
            description = "View the full record of a single delegated task: status, duration, write lease, result summary and errors. Viewing is limited to the current team; modification is limited to the original dispatching owner.",
            schema = idSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            val id = request.arguments["assignment_id"]?.jsonPrimitive?.content.orEmpty()
            val assignment = assignments.get(id)
                ?: return@PluginTool PluginToolOutput(false, "Task \"$id\" not found")
            if (!assignmentInSessionGroup(request.sessionId, assignment, botRepository) || !canInspectAssignment(caller, assignment, groupRepository)) return@PluginTool PluginToolOutput(false, "You can only view tasks you own and their subtasks")
            val history = runtime?.invoke()?.history(id).orEmpty().joinToString("\n\n") {
                val status = if (it.status == BotAssignmentRequest.RECEIVED) "Received (awaiting acceptance of the original task)" else it.status
                "Follow-up requirement ${it.id} · $status\n${it.instruction.take(800)}\n${it.blockedReason ?: it.summary ?: it.error ?: ""}\nReport artifacts: ${it.artifacts.joinToString()}"
            }
            val batchInfo = assignment.batchId?.let { batchId ->
                val batch = assignments.getBatch(batchId)
                val siblings = assignments.batchAssignments(batchId).filter {
                    assignmentInSessionGroup(request.sessionId, it, botRepository) && canInspectAssignment(caller, it, groupRepository)
                }
                buildString {
                    appendLine()
                    appendLine("[Work batch]")
                    appendLine("ID: $batchId")
                    appendLine(
                        "Status: ${batch?.let { batchStatusLabel(it.status) } ?: "Unknown"} · ${batch?.revision ?: "-"} dispatches total" +
                            (batch?.reportRevision?.let { " · Summarized revision $it" } ?: ""),
                    )
                    appendLine(
                        "Same batch: ${siblings.size} tasks; " +
                            "${siblings.count { it.status == BotAssignmentStatus.COMPLETED }} done / " +
                            "${siblings.count { it.status.isActive }} in progress / " +
                            "${siblings.count { it.status in ATTENTION_STATUSES }} need attention",
                    )
                    siblings.forEach { appendLine("  ${assignmentLine(it)}") }
                }
            }.orEmpty()
            val usage = runtime?.invoke()?.describeUsage(id).orEmpty()
            PluginToolOutput(true, (usage + "\n\n" + assignmentDetail(assignment) + batchInfo + "\n\n[Round records]\n" + history).take(BOT_TOOL_MAX_CHARS))
        },
        PluginTool(
            id = "cancel-assignment",
            description = "Cancel a delegated task that is still running. Viewing is limited to the current team; modification is limited to the original dispatching owner.",
            schema = idSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            val id = request.arguments["assignment_id"]?.jsonPrimitive?.content.orEmpty()
            val assignment = assignments.get(id)
                ?: return@PluginTool PluginToolOutput(false, "Task \"$id\" not found")
            if (!assignmentInSessionGroup(request.sessionId, assignment, botRepository) || !canManageAssignment(caller, assignment, groupRepository)) return@PluginTool PluginToolOutput(false, DIRECT_REPORT_ONLY)
            if (!assignment.status.isActive) {
                return@PluginTool PluginToolOutput(
                    false,
                    "Task already ended (${statusLabel(assignment.status)}), no need to cancel",
                )
            }
            assignments.cancel(id)
            PluginToolOutput(
                true,
                "🛑 Cancelled ${assignment.botName}'s task \"${assignment.title}\" (${assignment.id})",
            )
        },
    )
}

internal fun statusLabel(status: BotAssignmentStatus): String = when (status) {
    BotAssignmentStatus.QUEUED -> "Queued"
    BotAssignmentStatus.WAITING_CHILDREN -> "Waiting for collaborative delivery"
    BotAssignmentStatus.BLOCKED -> "Blocked"
    BotAssignmentStatus.INTERRUPTED -> "Result awaiting review"
    BotAssignmentStatus.RUNNING -> "Running"
    BotAssignmentStatus.COMPLETED -> "Completed"
    BotAssignmentStatus.FAILED -> "Failed"
    BotAssignmentStatus.CANCELLED -> "Cancelled"
}

private fun formatAssignmentRows(rows: List<BotAssignment>, batches: Map<String, BotWorkBatch>): String {
    val batched = rows.filter { it.batchId != null }.groupBy { it.batchId!! }
    val loose = rows.filter { it.batchId == null }
    val out = mutableListOf<String>()
    batched.forEach { (batchId, tasks) ->
        val batch = batches[batchId]
        val done = tasks.count { it.status == BotAssignmentStatus.COMPLETED }
        val running = tasks.count { it.status.isActive }
        val attention = tasks.count { it.status in ATTENTION_STATUSES }
        out += "Work batch ${batchId.take(8)} · ${batch?.let { batchStatusLabel(it.status) } ?: "Unknown"} · " +
            "${batch?.revision ?: 1} dispatches total ($done done / $running in progress / $attention need attention)"
        tasks.forEach { out += "  ${assignmentLine(it)}" }
    }
    if (loose.isNotEmpty()) {
        if (out.isNotEmpty()) out += ""
        out += "Unbatched tasks"
        loose.forEach { out += "  ${assignmentLine(it)}" }
    }
    return out.joinToString("\n")
}

private val ATTENTION_STATUSES = setOf(
    BotAssignmentStatus.BLOCKED,
    BotAssignmentStatus.INTERRUPTED,
    BotAssignmentStatus.FAILED,
)

private fun batchStatusLabel(status: BotWorkBatchStatus): String = when (status) {
    BotWorkBatchStatus.WAITING_CHILDREN -> "Waiting for members"
    BotWorkBatchStatus.WAITING_TURN -> "Waiting for the lead's current round to end"
    BotWorkBatchStatus.SETTLED -> "Summarized"
    BotWorkBatchStatus.CANCELLED -> "Cancelled"
}

private fun assignmentLine(assignment: BotAssignment): String {
    val timing = if (assignment.status == BotAssignmentStatus.RUNNING) {
        "Running for ${formatDuration(System.currentTimeMillis() - assignment.startedAt)}"
    } else {
        assignment.finishedAt
            ?.let { "Took ${formatDuration(it - assignment.startedAt)}" }
            .orEmpty()
    }
    return "- [${statusLabel(assignment.status)}] ${assignment.id} · ${assignment.botName}" +
        "\"${assignment.title}\"${timing.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}"
}

private fun assignmentDetail(assignment: BotAssignment): String = buildString {
    appendLine("Task: ${assignment.title}")
    appendLine("ID: ${assignment.id}")
    appendLine("Status: ${statusLabel(assignment.status)}")
    appendLine("Bot: ${assignment.botName} (${assignment.botId})")
    appendLine("Group chat: ${assignment.groupId ?: "(no group chat, synchronous delegation)"}")
    appendLine("Started: ${formatTime(assignment.startedAt)}")
    assignment.finishedAt?.let { appendLine("Ended: ${formatTime(it)}") }
    appendLine("Session: ${assignment.sessionId ?: "Unknown"}")
    assignment.laneName?.let { appendLine("Lane: $it") }
    if (assignment.writePaths.isNotEmpty()) {
        appendLine("${if (assignment.independent) "Suggested write scope" else "Write lease"}: ${assignment.writePaths.joinToString(", ")}")
    }
    appendLine()
    appendLine("[Task content]")
    appendLine(assignment.task)
    assignment.summary?.takeIf { it.isNotBlank() }?.let {
        appendLine()
        appendLine("[Result summary]")
        appendLine(it)
    }
    assignment.error?.takeIf { it.isNotBlank() }?.let {
        appendLine()
        appendLine("[Error]")
        appendLine(it)
    }
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestamp))

private fun formatDuration(ms: Long): String {
    val seconds = (ms / 1_000).coerceAtLeast(0)
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3_600 -> "${seconds / 60}m ${seconds % 60}s"
        else -> "${seconds / 3_600}h ${(seconds % 3_600) / 60}m"
    }
}
