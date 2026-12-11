package top.wkbin.taixu.harness.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.SessionRunState
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotAssignmentStatus
import top.wkbin.taixu.harness.bot.BotAssignmentRuntime
import top.wkbin.taixu.harness.bot.BotAssignmentTracker
import top.wkbin.taixu.harness.bot.BotModelManager
import top.wkbin.taixu.harness.bot.BotOrchestrator
import top.wkbin.taixu.harness.groupchat.GroupChatDispatcher
/**
 * 主控 Bot 的团队管理工具：孵化新 Bot、向指定 Bot 派发后台子任务、查看名册。
 *
 * 团队生命周期仅主控可用；派单限群内直属下级；模型目录与自身模型选择向所有成员开放。身份由会话反查。
 */
fun botManagementPlugin(
    botRepository: PersonaBotRepository,
    groupRepository: GroupChatRepository,
    orchestrator: () -> BotOrchestrator,
    dispatcher: () -> GroupChatDispatcher,
    assignments: BotAssignmentTracker,
    logger: AppLogger,
    runtime: (() -> BotAssignmentRuntime)? = null,
    modelManager: BotModelManager? = null,
    /** 各会话运行态快照（list-bots 状态行用）；缺省空表时状态行退化为任务维度。 */
    sessionStates: () -> Map<String, SessionRunState> = { emptyMap() },
    todoRepository: top.wkbin.taixu.core.database.repository.GroupTodoRepository? = null,
    memoryManager: top.wkbin.taixu.harness.bot.memory.BotMemoryManager? = null,
    capabilityScope: top.wkbin.taixu.harness.bot.BotCapabilityScope? = null,
    mcpManager: top.wkbin.taixu.harness.mcp.McpManager? = null,
    secretRepository: top.wkbin.taixu.core.database.repository.BotSecretRepository? = null,
    inbox: top.wkbin.taixu.harness.bot.inbox.BotInboxProjection? = null,
): HarnessPlugin {
    val descriptor = botManagementDescriptor()
    val createSchema = pluginObjectSchema(
        required = listOf("name", "role", "system_prompt"),
        properties = mapOf(
            "name" to pluginStringProperty("Name of the new Bot (recommended to be unique within the team)"),
            "role" to pluginStringProperty("One-line role, e.g. \"Backend engineer\""),
            "system_prompt" to pluginStringProperty("Full persona and working constraints, written to persona.md"),
            "model_id" to pluginStringProperty("Optional model ID; uses the default model if omitted"),
            "model" to pluginStringProperty("Specific model name already added under this provider profile; uses the profile default if omitted"),
            "color_hex" to pluginStringProperty("Optional theme color, e.g. #3D5AFE"),
            "group_id" to pluginStringProperty("Optional group chat ID; if omitted, joins the first group chat you are in"),
        ),
    )
    val assignSchema = pluginObjectSchema(
        required = listOf("bot_name", "task"),
        properties = mapOf(
            "bot_name" to pluginStringProperty("Target Bot name"),
            "proposal_id" to pluginStringProperty("Review proposal ID; review and execution must be bound to a proposal. Subordinate execution inherits the original proposal"),
            "work_item_id" to pluginStringProperty("Stable ID for work items in the same stage; retries must reuse it, and if omitted it is deduplicated by executing member. When splitting non-conflicting deliverables, provide a separate ID, write scope and acceptance criteria for each"),
            "task" to pluginStringProperty("The specific task to hand over for it to complete independently"),
            "write_paths" to pluginStringArrayProperty(
                "Optional suggested write directory; a hint for independent group chat tasks, a write lease for subtasks without a group chat",
                "Suggested sandbox path to write to",
            ),
            "group_id" to pluginStringProperty("Optional group chat ID; if omitted, uses the first group the lead Bot is in"),
            "wait" to pluginBooleanProperty(
                "Whether to wait for the independent task's current round to finish and return; if omitted and there is a group chat, returns immediately and joins this round's work batch, reporting once all tasks finish; wait=true does not join a batch",
            ),
            "depends_on" to pluginStringArrayProperty(
                "Optional list of prerequisite task IDs; dispatch is allowed only after all are COMPLETED, for serial dependencies",
                "Task ID returned by assign-task",
            ),
        ),
    )
    val listSchema = pluginObjectSchema(emptyList(), mapOf("group_id" to pluginStringProperty("Source group chat ID; lists direct subordinates only")))
    val assignmentListSchema = pluginObjectSchema(
        emptyList(),
        mapOf("group_id" to pluginStringProperty("Optional group chat ID; if omitted, lists the 20 most recent")),
    )
    val assignmentIdSchema = pluginObjectSchema(
        required = listOf("assignment_id"),
        properties = mapOf("assignment_id" to pluginStringProperty("Task ID returned by assign-task")),
    )
    return HarnessPlugin(
        descriptor = descriptor,
        contexts = listOf(
            PluginContext("capability-catalog") { request ->
                val scope = capabilityScope ?: return@PluginContext ""
                val catalog = scope.catalogMcpServers(request.sessionId)
                if (catalog.isEmpty()) return@PluginContext ""
                val mounted = scope.mountedCatalogPacks(request.sessionId)
                val unmounted = catalog.filter { it !in mounted }.sorted()
                if (unmounted.isEmpty()) return@PluginContext ""
                buildString {
                    appendLine("[On-demand capability pack catalog (mount via use-pack of plugin.taixu.bot-management when needed, unmount with drop-pack when done)]")
                    unmounted.forEach { pack -> appendLine("- $pack") }
                }.trimEnd()
            },
            PluginContext("bot-collaboration-guide") { request ->
                buildBotCollaborationContext(
                    sessionId = request.sessionId,
                    botRepository = botRepository,
                    todoRepository = todoRepository,
                    orchestrator = orchestrator,
                )
            },
        ),
        tools = listOf(
            PluginTool(
                id = "create-bot",
                description = "Create a Bot with its own persona, exclusive Session and Git memory. Available to the lead Bot only.",
                schema = createSchema,
                visibleToSession = { sid ->
                    val b = botRepository.getBotBySessionId(sid)
                    b == null || b.isMainBot
                },
            ) { request ->
                val caller = requireMainBot(request.sessionId, botRepository)
                    ?: return@PluginTool PluginToolOutput(false, MAIN_BOT_ONLY)
                val name = request.arguments["name"]?.jsonPrimitive?.content.orEmpty()
                val role = request.arguments["role"]?.jsonPrimitive?.content.orEmpty()
                val prompt = request.arguments["system_prompt"]?.jsonPrimitive?.content.orEmpty()
                val modelId = request.arguments["model_id"]?.jsonPrimitive?.content
                val color = request.arguments["color_hex"]?.jsonPrimitive?.content
                val group = resolveGroup(
                    caller,
                    request.arguments["group_id"]?.jsonPrimitive?.content,
                    groupRepository,
                )
                if (!request.arguments["group_id"]?.jsonPrimitive?.content.isNullOrBlank() && group == null) {
                    return@PluginTool PluginToolOutput(false, "Group chat not found or you are not a member")
                }
                runCatching {
                    orchestrator().createBot(
                        name = name,
                        role = role,
                        systemPrompt = prompt,
                        modelId = modelId,
                        modelVariant = request.arguments["model"]?.jsonPrimitive?.content,
                        colorHex = normalizeColor(color),
                        groupId = group?.id,
                    )
                }.fold(
                    onSuccess = { bot ->
                        PluginToolOutput(
                            true,
                            "✅ Spawned ${bot.name} (${bot.role})${group?.let { ", joined group chat \"${it.name}\"" } ?: ""}",
                        )
                    },
                    onFailure = {
                        if (it is CancellationException) throw it
                        PluginToolOutput(false, "Failed to create Bot: ${it.message}")
                    },
                )
            },
            PluginTool(
                id = "assign-task",
                description = "Hand a Task to the specified Bot to run in an independent Session: the member still streams output and shows Tool steps in the group chat in real time, and the Task can continue. Tasks with wait=false in the same round are grouped into one work batch and reported together when all finish. Can be assigned to direct subordinates or collaborators authorized by review rules; pass proposal_id for review and execution.",
                schema = assignSchema,
            ) { request ->
                val caller = botRepository.getBotBySessionId(request.sessionId)
                    ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
                val targetName = request.arguments["bot_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                val task = request.arguments["task"]?.jsonPrimitive?.content.orEmpty()
                if (task.isBlank()) return@PluginTool PluginToolOutput(false, "Task content cannot be empty")
                val dependsOn = request.stringArray("depends_on")
                val unmet = unmetDependencies(assignments, dependsOn)
                if (unmet.isNotEmpty()) {
                    return@PluginTool PluginToolOutput(
                        false,
                        "Prerequisite Tasks not finished yet: ${unmet.joinToString("; ")}. Use list-assignments / inspect-assignment to confirm their status is COMPLETED before assigning.",
                    )
                }
                val writePaths = request.stringArray("write_paths")
                val requestedGroup = request.arguments["group_id"]?.jsonPrimitive?.content
                val group = resolveTeamGroup(caller, request.sessionId, requestedGroup, groupRepository, botRepository)
                if (group == null && (!requestedGroup.isNullOrBlank() || !caller.isMainBot)) {
                    return@PluginTool PluginToolOutput(false, "Source group chat not found, or the current Session cannot manage that group")
                }
                val target = (if (group == null) {
                    botRepository.findBotByName(targetName)
                        ?: botRepository.listBots().firstOrNull { it.name.trim().equals(targetName, ignoreCase = true) }
                } else {
                    groupRepository.getMembers(group.id).singleOrNull { it.name.trim().equals(targetName, ignoreCase = true) }
                }) ?: return@PluginTool PluginToolOutput(false, "No Bot named \"$targetName\" found")
                if (target.isPrivate && target.id != caller.id) {
                    return@PluginTool PluginToolOutput(false, "Privacy isolation: assigning Tasks to private Bot \"${target.name}\" is forbidden")
                }
                if (target.id == caller.id) {
                    return@PluginTool PluginToolOutput(false, "You can't assign a Task to yourself; just do it directly")
                }
                if (group != null && !groupRepository.getTeam(group.id).canAssign(caller.id, target.id) && !groupRepository.getGovernance(group.id).canRoute(caller.id, target.id)) {
                    return@PluginTool PluginToolOutput(false, DIRECT_REPORT_ONLY)
                }
                if (group != null && groupRepository.getMembers(group.id).none { it.id == target.id }) {
                    return@PluginTool PluginToolOutput(
                        false,
                        "${target.name} is not in group chat \"${group.name}\"; add the member to the group chat before assigning.",
                    )
                }
                if (group != null) {
                    val engine = runtime?.invoke() ?: return@PluginTool PluginToolOutput(false, "Independent Task executor not initialized yet")
                    val wait = request.arguments["wait"]?.jsonPrimitive?.booleanOrNull ?: false
                    val created = runCatching {
                        engine.create(
                            target.id, group.id, caller.id, request.sessionId, task, writePaths,
                            dependsOn = dependsOn, proposalId = request.arguments["proposal_id"]?.jsonPrimitive?.content,
                            workItemId = request.arguments["work_item_id"]?.jsonPrimitive?.content, operationId = request.operationId,
                            workId = if (wait) null else request.operationId ?: if (engine.taskForSession(request.sessionId) != null) java.util.UUID.randomUUID().toString() else null,
                        )
                    }.getOrElse {
                        if (it is CancellationException) throw it
                        return@PluginTool PluginToolOutput(false, "Assignment failed: ${it.message}")
                    }
                    if (wait) {
                        val result = engine.awaitSynchronousTask(created.id, request.sessionId)
                        return@PluginTool PluginToolOutput(result.status == BotAssignmentStatus.COMPLETED,
                            "Task ${created.id}: ${result.summary ?: result.error ?: result.status}")
                    }
                    val batchNote = created.batchId?.let { batchId ->
                        val size = runCatching { engine.batchSize(batchId) }
                            .getOrElse { if (it is CancellationException) throw it; 1 }
                        ", added to this round's work batch ($size Tasks in batch, reported together when all finish)"
                    }.orEmpty()
                    return@PluginTool PluginToolOutput(true, "Task ${created.id} · ${created.status} · executor ${target.name} · original owner ${created.reportToBotId}$batchNote; the same work item reuses the original Task — no duplicate execution, original instructions not overwritten. To add or change requirements, continue the original Task with continue-assignment.")
                }
                if (request.arguments["wait"]?.jsonPrimitive?.booleanOrNull == false) {
                    return@PluginTool PluginToolOutput(false, "Independent background delegation requires a group chat source; join a group chat or use wait=true for synchronous execution")
                }
                val assignment = newAssignment(target, null, task, writePaths, dependsOn = dependsOn)
                assignments.start(assignment, currentCoroutineContext()[Job])
                var status = BotAssignmentStatus.FAILED
                var summary: String? = null
                var error: String? = null
                try {
                    val result = orchestrator().dispatchSubtask(target.id, task, writePaths)
                    summary = result.summary
                    status = if (result.success) BotAssignmentStatus.COMPLETED else BotAssignmentStatus.FAILED
                    PluginToolOutput(result.success, "Task ${assignment.id}: ${result.summary}")
                } catch (cancelled: CancellationException) {
                    status = BotAssignmentStatus.CANCELLED
                    error = "Cancelled by user"
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message
                    PluginToolOutput(false, "Execution failed: $error")
                } finally {
                    withContext(NonCancellable) { assignments.finish(assignment.id, status, summary, error) }
                }
            },
            PluginTool(
                id = "list-bots",
                description = "View the roster of direct subordinates in the current team.",
                schema = listSchema,
            ) { request ->
                val caller = botRepository.getBotBySessionId(request.sessionId)
                    ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
                val group = resolveTeamGroup(caller, request.sessionId,
                    request.arguments["group_id"]?.jsonPrimitive?.content, groupRepository, botRepository)
                if (group == null && !request.arguments["group_id"]?.jsonPrimitive?.content.isNullOrBlank()) return@PluginTool PluginToolOutput(false, "Source group chat not found")
                val reports = group?.let { groupRepository.getTeam(it.id).directReports(caller.id) + groupRepository.getMembers(it.id).filter { bot -> groupRepository.getGovernance(it.id).canRoute(caller.id, bot.id) }.map { bot -> bot.id } }.orEmpty()
                if (group == null && !caller.isMainBot || group != null && caller.id != group.adminBotId && reports.isEmpty()) return@PluginTool PluginToolOutput(false, DIRECT_REPORT_ONLY)
                val bots = (if (group != null) groupRepository.getMembers(group.id).filter { it.id in reports }
                    else botRepository.listBots()).let { top.wkbin.taixu.harness.bot.BotPrivacyPolicy.filterVisiblePeers(caller, it) }
                if (bots.isEmpty()) {
                    PluginToolOutput(true, "(No Bots yet)")
                } else {
                    val states = sessionStates()
                    val activeBots = assignments.active.value.map { it.botName }.toSet()
                    // groupSessionId 是挂起调用，先取齐再进非挂起的 joinToString；
                    // 状态行是可选增强，映射查询失败不阻断名册输出。
                    val groupSessionIds = group?.let { source ->
                        bots.associate { bot ->
                            bot.id to runCatching { orchestrator().groupSessionId(bot.id, source.id) }
                                .getOrElse { if (it is CancellationException) throw it; null }
                        }
                    }.orEmpty()
                    val text = bots.joinToString("\n") { bot ->
                        val mark = if (bot.isMainBot) "👑 Lead" else "Member"
                        val sessionIds = buildList {
                            add(bot.sessionId)
                            groupSessionIds[bot.id]?.let(::add)
                        }
                        "- bot_name=\"${bot.name}\" · ${botStatusLine(states, sessionIds, activeBots, bot.name)}" +
                            " · role=${bot.role} · $mark · Model ${bot.modelId ?: "default"} / ${bot.modelVariant ?: "profile default"}"
                    }
                    PluginToolOutput(true, text.take(BOT_TOOL_MAX_CHARS))
                }
            },
        ) + botAssignmentTools(
            botRepository = botRepository,
            groupRepository = groupRepository,
            assignments = assignments, runtime = runtime,
        ) + independentAssignmentTools(botRepository, groupRepository, runtime) +
            botModelTools(botRepository, modelManager) +
            groupReviewTools(botRepository, groupRepository, runtime) +
            botProfileAndGroupTools(botRepository, groupRepository, orchestrator) +
            botPeerAndTodoTools(botRepository, groupRepository, orchestrator, todoRepository, memoryManager) +
            botCapabilityAndSecretTools(botRepository, capabilityScope, mcpManager, secretRepository, inbox) +
            botRichViewTools(),
    )
}

internal suspend fun requireMainBot(
    sessionId: String,
    botRepository: PersonaBotRepository,
): Bot? = botRepository.getBotBySessionId(sessionId)?.takeIf { it.isMainBot }

internal const val MAIN_BOT_ONLY = "Only the lead Bot can manage the team"
internal const val BOT_TOOL_MAX_CHARS = 12_000
internal const val BOT_BACKGROUND_SUMMARY_CHARS = 4_000
