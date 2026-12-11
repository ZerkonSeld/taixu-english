package top.wkbin.taixu.harness.bot.diagnostics

import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.HarnessEntryEntity
import top.wkbin.taixu.core.database.HarnessLaneEntity
import top.wkbin.taixu.core.database.HarnessOperationEntity
import top.wkbin.taixu.core.database.HarnessRuntimeRepository
import top.wkbin.taixu.core.database.repository.BotAssignmentRepository
import top.wkbin.taixu.core.database.repository.BotGroupSessionRepository
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.task.AgentTaskRepository
import top.wkbin.taixu.core.model.bot.BotAssignment
import top.wkbin.taixu.core.model.bot.GroupMessage
import top.wkbin.taixu.harness.AssistantText
import top.wkbin.taixu.harness.HarnessMessage
import top.wkbin.taixu.harness.ToolCall
import top.wkbin.taixu.harness.ToolResult
import top.wkbin.taixu.harness.UserMessage
import top.wkbin.taixu.harness.session.SessionControl
/**
 * 一键导出群聊诊断：群消息 + 每个 Bot 的完整会话（含工具调用/结果）+ 相关运行日志。
 * 输出为 Markdown，便于直接分享排查“哪一步出错”。
 */
class BotDiagnosticsExporter(
    private val groupRepository: GroupChatRepository,
    private val assignmentRepository: BotAssignmentRepository,
    private val groupSessionRepository: BotGroupSessionRepository,
    private val sessionControl: SessionControl,
    private val runtimeRepository: HarnessRuntimeRepository,
    private val json: Json,
    private val logger: AppLogger,
    private val nativeTasks: AgentTaskRepository? = null,
) {
    suspend fun exportGroup(groupId: String, destination: File): File {
        val group = requireNotNull(groupRepository.getGroup(groupId)) { "Group chat does not exist" }
        val members = groupRepository.getMembers(groupId)
        val messages = groupRepository.observeMessages(groupId).first()
        val assignments = runCatching { assignmentRepository.observeForGroup(groupId).first() }
            .getOrDefault(emptyList())
        val deliveries = groupRepository.listDeliveries(groupId)
        val runStates = sessionControl.sessionRunStates.value
        val statuses = sessionControl.sessionStatuses.value
        val transcripts = mutableMapOf<String, List<HarnessMessage>>()
        val transcriptErrors = mutableMapOf<String, String>()
        val lanesByBot = mutableMapOf<String, List<HarnessLaneEntity>>()
        val operationsByBot = mutableMapOf<String, List<HarnessOperationEntity>>()
        val extraEntriesByBot = mutableMapOf<String, List<HarnessEntryEntity>>()
        val sessionIds = mutableMapOf<String, String>()
        members.forEach { bot ->
            val sessionId = runCatching { groupSessionRepository.sessionIdFor(bot.id, groupId) }
                .getOrNull()
                ?: return@forEach
            sessionIds[bot.id] = sessionId
            runCatching { sessionControl.persistedMessages(sessionId) }
                .onSuccess { transcripts[bot.id] = it }
                .onFailure { transcriptErrors[bot.id] = it.message.orEmpty() }
            lanesByBot[bot.id] = runCatching { runtimeRepository.observeLanes(sessionId).first() }
                .getOrDefault(emptyList())
            operationsByBot[bot.id] = runtimeRepository.listActiveOperations(sessionId)
            val knownIds = transcripts[bot.id].orEmpty().mapTo(mutableSetOf()) { it.id }
            extraEntriesByBot[bot.id] = runCatching { runtimeRepository.listEntries(sessionId) }
                .getOrDefault(emptyList())
                .filterNot { it.id in knownIds }
                .takeLast(RUNTIME_ENTRY_LIMIT)
        }

        val report = buildString {
            appendLine("# TaiXu group chat diagnostics export")
            appendLine()
            appendLine("- Export time: ${stamp(System.currentTimeMillis())}")
            appendLine("- Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("- Group chat: ${group.name} (`${group.id}`)")
            appendLine("- Group description: ${group.description.ifBlank { "(empty)" }}")
            appendLine("- Admin Bot: ${members.firstOrNull { it.id == group.adminBotId }?.name ?: group.adminBotId}")
            appendLine("- Members: ${members.size}")
            appendLine()
            appendLine("> Note: the export contains raw group chat and Bot session content (including tool output). Share it privately with trusted parties only.")
            appendLine()
            appendLine("## Members & run state")
            members.forEach { bot ->
                appendLine()
                appendLine("### ${bot.name} (${bot.role})${if (bot.isMainBot) " · Main" else ""}")
                appendLine("- botId: `${bot.id}`")
                val sessionId = sessionIds[bot.id]
                appendLine("- sessionId: ${sessionId?.let { "`$it` (group-scoped session)" } ?: "No group session yet"}")
                appendLine("- modelId: ${bot.modelId ?: "Default"} · modelVariant: ${bot.modelVariant ?: "Profile default"}")
                appendLine("- runState: ${runStates[sessionId] ?: "Not loaded (does not mean task is idle)"}")
                appendLine("- status: ${statuses[sessionId] ?: "—"}")
                assignments.filter { it.botId == bot.id && it.independent }.forEach { task ->
                    appendLine("- Independent task session: `${task.sessionId ?: "Missing"}` · task=${task.id} · status=${task.status} · runState=${runStates[task.sessionId] ?: "Not loaded"}")
                }
                operationsByBot[bot.id].orEmpty().forEach { operation ->
                    appendLine("- Active execution: ${operation.laneName} · ${operation.status}/${operation.phase} · " +
                        "updated=${stamp(operation.updatedAt)} · effect=${operation.pendingEffectKind ?: "—"}")
                }
                appendLine("- persona: ${bot.systemPrompt.replace('\n', ' ').take(PERSONA_CHARS)}")
            }
            appendLine()
            appendLine("## Group chat messages (${messages.size})")
            appendLine("> Group message time is when the message was created / started streaming; see delegation records for task end times. Do not treat bubble time as completion time.")
            messages.forEach { message -> appendLine(renderGroupMessage(message)) }
            appendLine()
            appendLine("## Group message delivery receipts (latest ${deliveries.size})")
            deliveries.forEach { receipt ->
                appendLine("- ${receipt.id} · ${receipt.status} · Bot=${receipt.botId} · source=${receipt.sourceMessageId}")
                appendLine("  session=${receipt.sessionId ?: "—"} · execution=${receipt.taskId ?: "—"} · ${receipt.error ?: ""}")
            }
            appendLine()
            appendLine("## Delegated tasks (${assignments.size})")
            if (assignments.isEmpty()) appendLine("(No delegation records)")
            assignments.forEach { assignment -> appendAssignment(assignment) }
            appendLine()
            appendLine("## Independent task rounds & sessions")
            assignments.filter { it.independent }.take(30).forEach { task ->
                appendLine("### ${task.title} · ${task.id} · ${task.status} · round ${task.revision}")
                appendLine("Original session: ${task.sessionId ?: "Missing"}")
                assignmentRepository.requestsFor(task.id).forEach { request ->
                    appendLine("- Requirement ${request.id} · ${request.status} · nativeTask=${request.nativeTaskId ?: "—"}")
                    appendLine(request.instruction.take(2_000))
                    appendLine(request.blockedReason ?: request.summary ?: request.error ?: "")
                    appendLine("Report artifacts: ${request.artifacts.joinToString()}")
                    request.nativeTaskId?.let { id -> nativeTasks?.find(id) }?.let { native ->
                        appendLine("Business task=${native.groupWorkId ?: "—"} · run stage=${native.groupProgressJson ?: "Not recorded"}")
                    }
                }
                val sessionId = task.sessionId
                if (sessionId != null && assignmentRepository.assignmentForSession(sessionId)?.id == task.id) {
                    val knownIds = mutableSetOf<String>()
                    runCatching { sessionControl.persistedMessages(sessionId) }
                        .onSuccess { rows ->
                            knownIds.addAll(rows.map { it.id })
                            rows.takeLast(SESSION_MESSAGE_LIMIT).forEach { appendLine(renderSessionMessage(it)) }
                        }
                        .onFailure { appendLine("Failed to read original session: ${it.message}") }
                    appendLaneSection(runtimeRepository.observeLanes(sessionId).first(), runtimeRepository.listEntries(sessionId)
                        .filterNot { it.id in knownIds }.takeLast(RUNTIME_ENTRY_LIMIT))
                    runtimeRepository.listActiveOperations(sessionId).forEach { operation ->
                        appendLine("- Task active execution: ${operation.laneName} · ${operation.status}/${operation.phase} · updated=${stamp(operation.updatedAt)}")
                    }
                    sessionControl.providerActivities.value[sessionId]?.let { appendLine("- Model activity: ${json.encodeToString(it)}") }
                }
            }
            appendLine()
            appendLine("## Bot session records")
            members.forEach { bot ->
                val all = transcripts[bot.id].orEmpty()
                val shown = all.takeLast(SESSION_MESSAGE_LIMIT)
                appendLine()
                appendLine("### ${bot.name} · ${sessionIds[bot.id] ?: "No group session yet"}")
                sessionIds[bot.id]?.let { sessionControl.providerActivities.value[it] }?.let { appendLine("Model activity: ${json.encodeToString(it)}") }
                transcriptErrors[bot.id]?.let { appendLine("Read failed: $it") }
                appendLine("${all.size} total, exported latest ${shown.size}")
                if (shown.isEmpty()) appendLine("(No session records)")
                shown.forEach { message -> appendLine(renderSessionMessage(message)) }
                appendLine()
                appendLaneSection(lanesByBot[bot.id].orEmpty(), extraEntriesByBot[bot.id].orEmpty())
            }
            appendLine()
            appendLine("## Runtime logs")
            appendLine()
            appendLogSection(
                "Bot / group chat runtime logs",
                scopedLogs(logger.readGeneralLogs(MAX_LOG_CHARS), sessionIds.values.toSet() + assignments.map { it.id } + assignments.mapNotNull { it.sessionId }),
            )
            appendLine()
            appendLogSection("Bot Agent logs", scopedLogs(logger.readAgentLogs(MAX_LOG_CHARS), sessionIds.values.toSet() + assignments.mapNotNull { it.sessionId }))
        }

        destination.parentFile?.mkdirs()
        destination.writeText(report, Charsets.UTF_8)
        logger.i("[BotDiagnosticsExporter] Exported group chat diagnostics: ${destination.name} (${destination.length()} bytes)")
        return destination
    }

    internal fun scopedLogs(raw: String, identifiers: Set<String>): String {
        return raw.lineSequence()
            .filter { line -> identifiers.any { it.isNotBlank() && line.contains(it) } }
            .joinToString("\n")
            .takeLast(FILTERED_LOG_CHARS)
            .ifBlank { "(No matching logs)" }
    }

    private fun StringBuilder.appendLogSection(title: String, text: String) {
        appendLine("### $title")
        appendLine("```text")
        appendLine(text)
        appendLine("```")
    }

    private fun StringBuilder.appendLaneSection(
        lanes: List<HarnessLaneEntity>,
        entries: List<HarnessEntryEntity>,
    ) {
        appendLine("#### Background Lanes & run events (${entries.size} extra)")
        if (lanes.isEmpty() && entries.isEmpty()) {
            appendLine("(No extra Lane records)")
            return
        }
        if (lanes.isNotEmpty()) {
            appendLine("Lanes: ")
            lanes.forEach { lane ->
                appendLine(
                    "- ${lane.name} · model=${lane.modelId ?: "Default"} · faulted=${lane.faulted} · " +
                        "updated=${stamp(lane.updatedAt)}",
                )
            }
        }
        entries.forEach { entry ->
            val decoded = runCatching {
                json.decodeFromString(HarnessMessage.serializer(), entry.payloadJson)
            }.getOrNull()
            if (decoded != null) {
                append(renderSessionMessage(decoded))
            } else {
                appendLine(
                    "[${stamp(entry.createdAt)}] ${entry.entryType}/${entry.customType ?: "-"} " +
                        truncate(entry.payloadJson, RUNTIME_PAYLOAD_CHARS),
                )
            }
        }
    }

    private fun StringBuilder.appendAssignment(assignment: BotAssignment) {
        appendLine()
        appendLine("### ${assignment.title} · ${assignment.status} · ${assignment.botName}")
        appendLine("- id: `${assignment.id}`")
        appendLine("- botId: `${assignment.botId}` · sessionId: `${assignment.sessionId ?: "-"}`")
        appendLine("- lane: ${assignment.laneName ?: "-"}")
        appendLine("- work: ${assignment.rootWorkId ?: "—"} · stage: ${assignment.stageId ?: "—"} · item: ${assignment.workItemId ?: "—"} · owner: ${assignment.reportToBotId ?: "—"}")
        appendLine(
            "- Start: ${stamp(assignment.startedAt)}" +
                (assignment.finishedAt?.let { " · End: ${stamp(it)}" } ?: ""),
        )
        if (assignment.writePaths.isNotEmpty()) {
            appendLine("- writePaths: ${assignment.writePaths.joinToString(", ")}")
        }
        appendLine("- task: ${truncate(assignment.task.replace('\n', ' '), SESSION_TEXT_CHARS)}")
        assignment.summary?.takeIf { it.isNotBlank() }?.let {
            appendLine("- summary: ${truncate(it.replace('\n', ' '), TOOL_OUTPUT_CHARS)}")
        }
        assignment.error?.takeIf { it.isNotBlank() }?.let {
            appendLine("- error: ${truncate(it.replace('\n', ' '), TOOL_OUTPUT_CHARS)}")
        }
    }

    private fun renderGroupMessage(message: GroupMessage): String {
        val flags = buildList {
            if (message.isStreaming) add("streaming")
            message.delegatedTaskId?.let { add("delegatedTask=$it") }
            if (message.attachments.isNotEmpty()) {
                add("attachments=${message.attachments.joinToString("|") { it.name }}")
            }
            if (message.reactions.isNotEmpty()) {
                add("reactions=${message.reactions.groupingBy { it.emoji }.eachCount()}")
            }
            if (message.steps.isNotEmpty()) {
                add("steps=${message.steps.size}")
            }
        }.joinToString(", ")
        val head = "[${stamp(message.timestamp)}] ${message.senderType} ${message.senderName} (${message.senderId})" +
            if (flags.isNotBlank()) " · $flags" else ""
        val reasoning = message.reasoning.takeIf { it.isNotBlank() }
            ?.let { "\nReasoning: ${truncate(it, SESSION_REASONING_CHARS)}" }.orEmpty()
        return "$head\n${truncate(message.content, GROUP_MESSAGE_CHARS).ifBlank { "(empty)" }}$reasoning\n"
    }

    private fun renderSessionMessage(message: HarnessMessage): String {
        val head = "[${stamp(message.createdAt)}]"
        return when (message) {
            is UserMessage -> "$head User: ${truncate(message.text, SESSION_TEXT_CHARS)}\n"
            is AssistantText -> buildString {
                appendLine("$head Assistant: ${truncate(message.text, SESSION_TEXT_CHARS)}")
                message.reasoning?.takeIf { it.isNotBlank() }?.let {
                    appendLine("  Reasoning: ${truncate(it.replace('\n', ' '), SESSION_REASONING_CHARS)}")
                }
                val meta = listOfNotNull(
                    message.modelId?.let { "model=$it" },
                    message.totalMs?.let { "totalMs=$it" },
                    message.promptTokens?.let { "prompt=$it" },
                    message.completionTokens?.let { "completion=$it" },
                ).joinToString(", ")
                if (meta.isNotBlank()) appendLine("  ($meta)")
            }
            is ToolCall -> "$head Tool call: ${message.rawToolName ?: message.tool.name} " +
                "${truncate(message.args.toString(), TOOL_ARGS_CHARS)}\n"
            is ToolResult -> buildString {
                appendLine("$head Tool result: ${if (message.success) "Success" else "Failed"}" +
                    (message.errorCode?.let { " · $it" } ?: "") +
                    (message.durationMs?.let { " · ${it}ms" } ?: ""))
                appendLine("  ${truncate(message.output.replace("\n", "\n  "), TOOL_OUTPUT_CHARS)}")
            }
            else -> "$head ${message::class.simpleName} (id=${message.id})\n"
        }
    }

    private fun truncate(text: String, max: Int): String =
        if (text.length <= max) text else text.take(max) + "\n… (truncated)"

    private fun stamp(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(millis))

    private companion object {
        const val PERSONA_CHARS = 800
        const val GROUP_MESSAGE_CHARS = 4_000
        const val SESSION_MESSAGE_LIMIT = 200
        const val RUNTIME_ENTRY_LIMIT = 400
        const val RUNTIME_PAYLOAD_CHARS = 2_000
        const val SESSION_TEXT_CHARS = 4_000
        const val SESSION_REASONING_CHARS = 1_000
        const val TOOL_ARGS_CHARS = 1_000
        const val TOOL_OUTPUT_CHARS = 3_000
        const val MAX_LOG_CHARS = 300_000
        const val FILTERED_LOG_CHARS = 120_000
    }
}
