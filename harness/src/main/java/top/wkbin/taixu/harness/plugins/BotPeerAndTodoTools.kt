package top.wkbin.taixu.harness.plugins

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.GroupTodoRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.harness.bot.BotOrchestrator
import top.wkbin.taixu.harness.bot.BotPeerLoopGuard
import top.wkbin.taixu.harness.bot.memory.BotMemoryManager
import top.wkbin.taixu.harness.session.PromptSubmission

/**
 * 借鉴 DS-Bot 的轻量同伴协作与群共享待办：
 * - `message-bot`：向同伴私聊发送协作消息并唤醒对方（带隐私检查与循环速率限制）；
 * - `note-bot`：向同伴写入不唤醒对方的私下交接备注（追加到对方 `dialogue_notes.md`）；
 * - `group-todo`：读写本群共享待办清单（上限 100 条）。
 */
internal fun botPeerAndTodoTools(
    botRepository: PersonaBotRepository,
    groupRepository: GroupChatRepository,
    orchestrator: () -> BotOrchestrator,
    todoRepository: GroupTodoRepository?,
    memoryManager: BotMemoryManager?,
    loopGuard: BotPeerLoopGuard = BotPeerLoopGuard(),
): List<PluginTool> {
    val messageSchema = pluginObjectSchema(
        required = listOf("bot_name", "message"),
        properties = mapOf(
            "bot_name" to pluginStringProperty("Name of the target Bot to receive the message"),
            "message" to pluginStringProperty("Full collaboration message to send"),
        ),
    )
    val noteSchema = pluginObjectSchema(
        required = listOf("bot_name", "note"),
        properties = mapOf(
            "bot_name" to pluginStringProperty("Name of the target Bot to receive the note"),
            "note" to pluginStringProperty("Handoff note body that doesn't wake the recipient (max 600 characters)"),
        ),
    )
    val todoSchema = pluginObjectSchema(
        required = listOf("action"),
        properties = mapOf(
            "action" to pluginStringProperty("Operation: list / add / done / undone / remove / clear_done"),
            "group_id" to pluginStringProperty("Group chat ID; if omitted, auto-resolves the current group Session or the first group chat you belong to"),
            "title" to pluginStringProperty("New to-do title (required for add)"),
            "todo_id" to pluginStringProperty("To-do ID (required for done / undone / remove)"),
            "assignee_bot_name" to pluginStringProperty("Optional assignee Bot name (optional for add)"),
        ),
    )
    return listOf(
        PluginTool(
            id = "message-bot",
            description = "Send a peer-to-peer collaboration message to another non-private Bot (enters their private chat and triggers a response). Suitable for short questions or syncing; prefer assign-task for heavy independent Tasks.",
            schema = messageSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            if (caller.isPrivate) {
                return@PluginTool PluginToolOutput(false, "Privacy isolation: private Bots cannot proactively send messages to other Bots")
            }
            val targetName = request.arguments["bot_name"]?.jsonPrimitive?.content?.trim().orEmpty()
            val message = request.arguments["message"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (message.isEmpty()) return@PluginTool PluginToolOutput(false, "Message content cannot be empty")
            val target = botRepository.findBotByName(targetName)
                ?: return@PluginTool PluginToolOutput(false, "No Bot named \"$targetName\" found")
            if (target.id == caller.id) return@PluginTool PluginToolOutput(false, "You can't send a peer message to yourself")
            if (target.isPrivate) {
                return@PluginTool PluginToolOutput(false, "Privacy isolation: sending messages to private Bot \"${target.name}\" is forbidden")
            }
            loopGuard.tryAcquire(caller.id, target.id)?.let { blocked ->
                return@PluginTool PluginToolOutput(false, blocked)
            }
            val envelope = "[Peer collaboration message · from ${caller.name} (${caller.role})]\n${message.take(4_000)}"
            runCatching { orchestrator().sendMessageToBot(target.id, envelope) }.fold(
                onSuccess = { submission ->
                    when (submission) {
                        is PromptSubmission.Accepted -> PluginToolOutput(
                            true,
                            "✅ Delivered to ${target.name} (task=${submission.taskId ?: "queued"})",
                        )
                        is PromptSubmission.Rejected -> PluginToolOutput(
                            false,
                            "Delivery rejected: ${submission.reason}",
                        )
                    }
                },
                onFailure = { PluginToolOutput(false, "Send failed: ${it.message}") },
            )
        },
        PluginTool(
            id = "note-bot",
            description = "Leave a private handoff note for another non-private Bot (written to their history memo notes; doesn't wake them or trigger a Model turn).",
            schema = noteSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            if (caller.isPrivate) {
                return@PluginTool PluginToolOutput(false, "Privacy isolation: private Bots cannot write external notes to other Bots")
            }
            val mem = memoryManager ?: return@PluginTool PluginToolOutput(false, "Memory repository not initialized")
            val targetName = request.arguments["bot_name"]?.jsonPrimitive?.content?.trim().orEmpty()
            val note = request.arguments["note"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (note.isEmpty()) return@PluginTool PluginToolOutput(false, "Note content cannot be empty")
            val target = botRepository.findBotByName(targetName)
                ?: return@PluginTool PluginToolOutput(false, "No Bot named \"$targetName\" found")
            if (target.id == caller.id) return@PluginTool PluginToolOutput(false, "Use memory-write directly to record your own notes")
            if (target.isPrivate) {
                return@PluginTool PluginToolOutput(false, "Privacy isolation: writing notes to private Bot \"${target.name}\" is forbidden")
            }
            val stamp = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC).format(Instant.now())
            val cleanNote = note.replace('\n', ' ').take(600)
            runCatching {
                mem.appendDialogueNote(target.id, cleanNote, caller.name, stamp)
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it
            }.fold(
                onSuccess = { PluginToolOutput(true, "✅ Private note left for ${target.name} (without waking them)") },
                onFailure = { PluginToolOutput(false, "Note write failed: ${it.message}") },
            )
        },
        PluginTool(
            id = "group-todo",
            description = "Manage the group chat's shared to-do list (list / add / done / undone / remove / clear_done) so the team can sync phase tasks and progress.",
            schema = todoSchema,
        ) { request ->
            val todos = todoRepository ?: return@PluginTool PluginToolOutput(false, "Group to-do service not enabled")
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            val requestedGroupId = request.arguments["group_id"]?.jsonPrimitive?.content
            val group = resolveTeamGroup(
                caller,
                request.sessionId,
                requestedGroupId,
                groupRepository,
                botRepository,
            ) ?: resolveGroup(caller, requestedGroupId, groupRepository)
                ?: return@PluginTool PluginToolOutput(false, "Group chat not found, or you are not a group member")

            when (request.arguments["action"]?.jsonPrimitive?.content?.trim()?.lowercase()) {
                "list" -> {
                    val items = todos.listForGroup(group.id)
                    if (items.isEmpty()) {
                        PluginToolOutput(true, "Group chat \"${group.name}\" has no shared to-dos yet.")
                    } else {
                        val botsById = botRepository.listBots().associate { it.id to it.name }
                        val lines = items.joinToString("\n") { item ->
                            val box = if (item.done) "[x]" else "[ ]"
                            val owner = item.assigneeBotId?.let { " · assignee=${botsById[it] ?: it}" }.orEmpty()
                            "- $box (${item.id}) ${item.title}$owner"
                        }
                        PluginToolOutput(true, "Shared to-dos for group chat \"${group.name}\" (${items.size} total):\n$lines")
                    }
                }
                "add" -> {
                    val title = request.arguments["title"]?.jsonPrimitive?.content.orEmpty()
                    val assigneeName = request.arguments["assignee_bot_name"]?.jsonPrimitive?.content?.trim()
                    val assignee = if (!assigneeName.isNullOrEmpty()) {
                        groupRepository.getMembers(group.id).firstOrNull { it.name.equals(assigneeName, ignoreCase = true) }
                            ?: return@PluginTool PluginToolOutput(false, "No member named \"$assigneeName\" in this group")
                    } else null
                    runCatching {
                        todos.addTodo(group.id, title, assigneeBotId = assignee?.id, createdByBotId = caller.id)
                    }.fold(
                        onSuccess = { item ->
                            PluginToolOutput(true, "✅ Group to-do added (${item.id}): ${item.title}")
                        },
                        onFailure = { PluginToolOutput(false, "Failed to add to-do: ${it.message}") },
                    )
                }
                "done", "undone" -> {
                    val done = request.arguments["action"]?.jsonPrimitive?.content?.lowercase() == "done"
                    val id = request.arguments["todo_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val updated = todos.setDone(group.id, id, done)
                        ?: return@PluginTool PluginToolOutput(false, "To-do $id not found")
                    PluginToolOutput(true, "✅ To-do (${updated.id}) marked as ${if (done) "done" else "not done"}: ${updated.title}")
                }
                "remove" -> {
                    val id = request.arguments["todo_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val removed = todos.removeTodo(group.id, id)
                    PluginToolOutput(removed, if (removed) "✅ To-do removed ($id)" else "To-do $id not found")
                }
                "clear_done" -> {
                    val count = todos.clearCompleted(group.id)
                    PluginToolOutput(true, "✅ Cleared $count completed to-dos")
                }
                else -> PluginToolOutput(false, "Unknown action; pass list / add / done / undone / remove / clear_done")
            }
        },
    )
}

internal suspend fun buildBotCollaborationContext(
    sessionId: String,
    botRepository: PersonaBotRepository,
    todoRepository: GroupTodoRepository?,
    orchestrator: () -> BotOrchestrator,
): String {
    val caller = botRepository.getBotBySessionId(sessionId) ?: return ""
    val isPrivateDm = caller.sessionId == sessionId
    val groupId = if (!isPrivateDm) runCatching { orchestrator().groupIdForSession(sessionId) }.getOrNull() else null
    val openTodos = if (groupId != null && todoRepository != null) {
        runCatching { todoRepository.listForGroup(groupId).filter { !it.done } }.getOrDefault(emptyList())
    } else {
        emptyList()
    }
    return buildString {
        if (isPrivateDm && caller.isMainBot) {
            appendLine("[Commander (lead Bot) team-building & dispatch rules]")
            appendLine("- When the user asks to build a team or start a multi-role project: first list-bots to see existing members → spawn missing roles with create-bot → manage-group(action=\\\"create\\\") to create a group and add members → group-todo(action=\\\"add\\\") to write the first-phase checklist.")
            appendLine("- After creating the group, tell the user the group name; the UI will automatically show a one-tap join card. Cross-team general conventions can be persisted via bot-memory's memory-write(scope=\\\"team\\\", path=\\\"MEMORY.md\\\").")
        }
        appendLine("[Credentials & handoff rules] When an external API key/password is missing, never ask for it in plaintext; you must call request-secret of plugin.taixu.bot-management and read \$TAIXU_SECRET_<NAME> in the command. Use update-bot to adjust your own role/directory. When you need to show a metrics dashboard, a comparison table or decision options for the user to pick, prefer calling show-view to generate an inline interactive card.")
        if (!caller.isPrivate) {
            appendLine("Use note-bot to leave a non-disruptive handoff note for a peer; use message-bot when you need to wake them for a short reply.")
        }
        if (openTodos.isNotEmpty()) {
            val names = runCatching { botRepository.listBots().associate { it.id to it.name } }.getOrDefault(emptyMap())
            appendLine()
            appendLine("[Open shared to-dos in this group (${openTodos.size} total; tick them done with group-todo when finished)]")
            openTodos.take(12).forEach { item ->
                val owner = item.assigneeBotId?.let { " · assignee=${names[it] ?: it}" }.orEmpty()
                appendLine("- [ ] (${item.id}) ${item.title}$owner")
            }
        }
    }.trimEnd()
}
