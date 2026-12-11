package top.wkbin.taixu.harness.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.MemoryScopeKind
import top.wkbin.taixu.harness.bot.memory.BotMemoryManager
import top.wkbin.taixu.harness.bot.memory.BotResidentMemory
import top.wkbin.taixu.harness.bot.memory.ScopedBotMemoryCoordinator

/**
 * Bot 的 Git 记忆能力：上下文注入 + 个人/群聊/团队三层读写工具。
 *
 * 上下文以插件背景资料形式进入提示（会话内冻结）；写入只允许 Markdown，
 * 每次落盘自动形成一条 Git 提交，可在 Bot 详情页回滚。
 */
fun botMemoryPlugin(
    botRepository: PersonaBotRepository,
    memoryManager: BotMemoryManager,
    residentMemory: BotResidentMemory,
    scopedCoordinator: ScopedBotMemoryCoordinator? = null,
): HarnessPlugin {
    val descriptor = botMemoryDescriptor()
    val readSchema = pluginObjectSchema(
        required = listOf("path"),
        properties = mapOf(
            "path" to pluginStringProperty("Relative memory path, e.g. persona.md, preferences.md, MEMORY.md or knowledge/api.md"),
            "scope" to pluginStringProperty("Memory scope: own (personal, default) / group (shared in this group) / team (team-wide)"),
            "group_id" to pluginStringProperty("Group chat ID when scope=group; defaults to the group of the current group Session"),
            "target_bot_name" to pluginStringProperty("When scope=own, optionally the name of another public peer to read (private Bots cannot be read)"),
        ),
    )
    val writeSchema = pluginObjectSchema(
        required = listOf("path", "content"),
        properties = mapOf(
            "path" to pluginStringProperty("Relative memory path, .md only; the main file for group/team is usually MEMORY.md"),
            "content" to pluginStringProperty("Full Markdown content to write (never write plaintext API keys/passwords)"),
            "commit_message" to pluginStringProperty("Git commit message; auto-generated if omitted"),
            "scope" to pluginStringProperty("Memory scope: own (default) / group (group-shared) / team (team-shared)"),
            "group_id" to pluginStringProperty("Group chat ID when scope=group; auto-resolved if omitted"),
            "target_bot_name" to pluginStringProperty("Only the lead Bot may modify other public peers' memory on their behalf"),
        ),
    )
    val listSchema = pluginObjectSchema(
        required = emptyList(),
        properties = mapOf(
            "scope" to pluginStringProperty("Memory scope: own (default) / group / team"),
            "group_id" to pluginStringProperty("Group chat ID when scope=group (optional)"),
        ),
    )
    val historySchema = pluginObjectSchema(
        required = emptyList(),
        properties = mapOf("limit" to pluginIntegerProperty("Number of commits to return, 1-30", minimum = 1, maximum = 30)),
    )
    return HarnessPlugin(
        descriptor = descriptor,
        contexts = listOf(
            PluginContext("memory-context") { request ->
                val bot = botRepository.getBotBySessionId(request.sessionId) ?: return@PluginContext ""
                residentMemory.render(bot.id, request.sessionId)
            },
        ),
        tools = listOf(
            PluginTool(
                id = "memory-read",
                description = "Read Git memory files for personal (own), group-shared (group) or team-wide (team) scope; you can also pass target_bot_name to read a public peer's memory read-only.",
                schema = readSchema,
            ) { request ->
                val bot = requireBot(request.sessionId, botRepository)
                    ?: return@PluginTool PluginToolOutput(false, "Memory Tools are only available in Bot Sessions")
                val path = request.arguments["path"]?.jsonPrimitive?.content.orEmpty()
                val scope = request.arguments["scope"]?.jsonPrimitive?.content
                val groupId = request.arguments["group_id"]?.jsonPrimitive?.content
                val targetBot = request.arguments["target_bot_name"]?.jsonPrimitive?.content
                runCatching {
                    if (scopedCoordinator != null && (!scope.isNullOrBlank() || !targetBot.isNullOrBlank())) {
                        scopedCoordinator.readScoped(bot, request.sessionId, scope, path, groupId, targetBot)
                    } else {
                        memoryManager.readMemory(bot.id, path)
                    }
                }.fold(
                    onSuccess = { content ->
                        PluginToolOutput(true, content.ifBlank { "(File empty or does not exist)" }.take(MAX_TOOL_CHARS))
                    },
                    onFailure = {
                        if (it is CancellationException) throw it
                        PluginToolOutput(false, "Memory read failed: ${it.message}")
                    },
                )
            },
            PluginTool(
                id = "memory-write",
                description = "Write and commit a long-term memory (supports own personal memory, group shared memory, team memory); Markdown only, never store secrets.",
                schema = writeSchema,
            ) { request ->
                val bot = requireBot(request.sessionId, botRepository)
                    ?: return@PluginTool PluginToolOutput(false, "Memory Tools are only available in Bot Sessions")
                val path = request.arguments["path"]?.jsonPrimitive?.content.orEmpty()
                val content = request.arguments["content"]?.jsonPrimitive?.content.orEmpty()
                val scope = request.arguments["scope"]?.jsonPrimitive?.content
                val groupId = request.arguments["group_id"]?.jsonPrimitive?.content
                val targetBot = request.arguments["target_bot_name"]?.jsonPrimitive?.content
                val message = request.arguments["commit_message"]?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() } ?: "memory: update $path"
                runCatching {
                    if (scopedCoordinator != null) {
                        val outcome = scopedCoordinator.writeScopedDetailed(
                            bot, request.sessionId, scope, path, content, message.take(120), groupId, targetBot,
                        )
                        if (outcome.commit != null) {
                            val cleanPath = outcome.path.trim().trimStart('/')
                            when {
                                outcome.scopeKind == MemoryScopeKind.GROUP &&
                                    cleanPath.equals(ScopedBotMemoryCoordinator.GROUP_MAIN_FILE, ignoreCase = true) ->
                                    residentMemory.invalidateGroup(outcome.targetId)
                                outcome.scopeKind == MemoryScopeKind.TEAM &&
                                    cleanPath.equals(ScopedBotMemoryCoordinator.TEAM_MAIN_FILE, ignoreCase = true) ->
                                    residentMemory.invalidateTeam()
                                outcome.scopeKind == MemoryScopeKind.BOT &&
                                    cleanPath.equals(BotMemoryManager.PERSONA, ignoreCase = true) ->
                                    residentMemory.invalidateBot(outcome.targetId)
                            }
                        }
                        outcome.commit
                    } else {
                        ScopedBotMemoryCoordinator.rejectLikelySecrets(content)
                        val commit = memoryManager.writeMemory(bot.id, path, content, message.take(120))
                        if (commit != null && path.trim().trimStart('/').equals(BotMemoryManager.PERSONA, ignoreCase = true)) {
                            residentMemory.invalidateBot(bot.id)
                        }
                        commit
                    }
                }.fold(
                    onSuccess = { commit ->
                        PluginToolOutput(true, "✅ Committed $path${commit?.let { " (${it.shortHash})" } ?: " (content unchanged)"}")
                    },
                    onFailure = {
                        if (it is CancellationException) throw it
                        PluginToolOutput(false, "Memory write failed: ${it.message}")
                    },
                )
            },
            PluginTool(
                id = "memory-list",
                description = "List files and sizes in the personal (own), group (group) or team (team) memory repository.",
                schema = listSchema,
            ) { request ->
                val bot = requireBot(request.sessionId, botRepository)
                    ?: return@PluginTool PluginToolOutput(false, "Memory Tools are only available in Bot Sessions")
                val scope = request.arguments["scope"]?.jsonPrimitive?.content
                val groupId = request.arguments["group_id"]?.jsonPrimitive?.content
                runCatching {
                    if (scopedCoordinator != null && !scope.isNullOrBlank()) {
                        scopedCoordinator.listScoped(bot, request.sessionId, scope, groupId)
                    } else {
                        memoryManager.listFiles(bot.id)
                    }
                }.fold(
                    onSuccess = { files ->
                        val text = if (files.isEmpty()) "(Memory repository is empty)" else files.joinToString("\n") { "${it.path} · ${it.sizeBytes}B" }
                        PluginToolOutput(true, text.take(MAX_TOOL_CHARS))
                    },
                    onFailure = {
                        if (it is CancellationException) throw it
                        PluginToolOutput(false, "Failed to get list: ${it.message}")
                    },
                )
            },
            PluginTool(
                id = "memory-history",
                description = "View the commit timeline of the current Bot's memory repository.",
                schema = historySchema,
            ) { request ->
                val bot = requireBot(request.sessionId, botRepository)
                    ?: return@PluginTool PluginToolOutput(false, "Memory Tools are only available in Bot Sessions")
                val limit = request.arguments["limit"]?.jsonPrimitive?.content?.toIntOrNull()?.coerceIn(1, 30) ?: 10
                val commits = memoryManager.getCommitHistory(bot.id, limit)
                val text = if (commits.isEmpty()) "(No commits yet)" else commits.joinToString("\n") {
                    "${it.shortHash} · ${it.message} · ${it.author}"
                }
                PluginToolOutput(true, text.take(MAX_TOOL_CHARS))
            },
        ),
    )
}

private suspend fun requireBot(
    sessionId: String,
    botRepository: PersonaBotRepository,
) = botRepository.getBotBySessionId(sessionId)

private const val MAX_TOOL_CHARS = 24_000
