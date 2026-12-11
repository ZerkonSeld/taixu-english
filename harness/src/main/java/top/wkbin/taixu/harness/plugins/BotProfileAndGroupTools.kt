package top.wkbin.taixu.harness.plugins

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.core.model.bot.GroupReplyMode
import top.wkbin.taixu.harness.bot.BotOrchestrator

/**
 * 借鉴 DS-Bot 一句话组队与自配置：
 * - `update-bot`：普通 Bot 可调整自身（名称/职责/人格/专属目录）；主控 Bot 可调整其他非隐私 Bot；
 * - `manage-group`：主控 Bot 可创建群聊，主控与群管理员可更新群资料、回复模式及增减非隐私成员。
 */
internal fun botProfileAndGroupTools(
    botRepository: PersonaBotRepository,
    groupRepository: GroupChatRepository,
    orchestrator: () -> BotOrchestrator,
): List<PluginTool> {
    val updateSchema = pluginObjectSchema(
        required = emptyList(),
        properties = mapOf(
            "target_bot_name" to pluginStringProperty("Target Bot name; omit to update the current Bot itself (modifying others is lead-only)"),
            "name" to pluginStringProperty("New name (optional)"),
            "role" to pluginStringProperty("New role (optional)"),
            "system_prompt" to pluginStringProperty("New persona and work constraints (optional; also updates persona.md)"),
            "model_id" to pluginStringProperty("Provider profile ID (only when the lead modifies others or self-service Model switching is enabled)"),
            "model" to pluginStringProperty("Concrete Model name (optional)"),
            "workspace_path" to pluginStringProperty("Dedicated work folder, e.g. /workspace/frontend; pass an empty string to restore the shared Workspace"),
        ),
    )
    val groupSchema = pluginObjectSchema(
        required = listOf("action"),
        properties = mapOf(
            "action" to pluginStringProperty("Operation type: list / create / update / add_member / remove_member"),
            "group_id" to pluginStringProperty("Target group chat ID (required for update / add_member / remove_member)"),
            "name" to pluginStringProperty("Group chat name (required for create, optional for update)"),
            "description" to pluginStringProperty("Group chat description or announcement (optional)"),
            "reply_mode" to pluginStringProperty("Reply mode: admin_first (admin answers first) or all_members (everyone takes turns)"),
            "member_names" to pluginStringArrayProperty("Initial member names when creating a group chat (the lead joins automatically as admin)", "Bot name"),
            "bot_name" to pluginStringProperty("Target member name for add_member / remove_member"),
        ),
    )
    return listOf(
        PluginTool(
            id = "update-bot",
            description = "Modify the current Bot's own configuration (name, role, persona, work directory); the lead Bot can also specify target_bot_name to modify other non-private members. Permission and privacy toggles can only be changed by the user in the UI.",
            schema = updateSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            val targetName = request.arguments["target_bot_name"]?.jsonPrimitive?.content?.trim().orEmpty()
            val target = if (targetName.isEmpty() || targetName.equals(caller.name, ignoreCase = true)) {
                caller
            } else {
                if (!caller.isMainBot) return@PluginTool PluginToolOutput(false, MAIN_BOT_ONLY)
                val found = botRepository.findBotByName(targetName)
                    ?: return@PluginTool PluginToolOutput(false, "No Bot named \"$targetName\" found")
                if (found.isPrivate) {
                    return@PluginTool PluginToolOutput(false, "Privacy isolation: other Bots may not modify private Bot \"${found.name}\"")
                }
                found
            }
            val nextModelId = request.arguments["model_id"]?.jsonPrimitive?.content?.trim()
            val nextVariant = request.arguments["model"]?.jsonPrimitive?.content?.trim()
            if ((nextModelId != null || nextVariant != null) && !caller.isMainBot && !target.allowModelSelection) {
                return@PluginTool PluginToolOutput(false, "The current member does not have self-service Model switching permission")
            }
            val workspaceRaw = request.arguments["workspace_path"]?.jsonPrimitive?.content
            runCatching {
                if (workspaceRaw != null) {
                    orchestrator().updateBot(
                        botId = target.id,
                        name = request.arguments["name"]?.jsonPrimitive?.content ?: target.name,
                        role = request.arguments["role"]?.jsonPrimitive?.content ?: target.role,
                        systemPrompt = request.arguments["system_prompt"]?.jsonPrimitive?.content ?: target.systemPrompt,
                        modelId = nextModelId ?: target.modelId,
                        modelVariant = nextVariant ?: target.modelVariant,
                        isMainBot = target.isMainBot,
                        workspacePath = workspaceRaw,
                    )
                } else {
                    orchestrator().updateBot(
                        botId = target.id,
                        name = request.arguments["name"]?.jsonPrimitive?.content ?: target.name,
                        role = request.arguments["role"]?.jsonPrimitive?.content ?: target.role,
                        systemPrompt = request.arguments["system_prompt"]?.jsonPrimitive?.content ?: target.systemPrompt,
                        modelId = nextModelId ?: target.modelId,
                        modelVariant = nextVariant ?: target.modelVariant,
                        isMainBot = target.isMainBot,
                    )
                }
            }.fold(
                onSuccess = { updated ->
                    PluginToolOutput(
                        true,
                        "✅ Updated ${updated.name} (${updated.role})" +
                            (updated.workspacePath?.let { " · work directory=$it" } ?: ""),
                    )
                },
                onFailure = {
                    if (it is CancellationException) throw it
                    PluginToolOutput(false, "Update failed: ${it.message}")
                },
            )
        },
        PluginTool(
            id = "manage-group",
            description = "Query, create or manage group chats (list / create / update / add_member / remove_member). Creating group chats is lead-Bot only; managing this group is limited to the lead or this group's admin. Deleting group chats is user-only.",
            schema = groupSchema,
        ) { request ->
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
            when (request.arguments["action"]?.jsonPrimitive?.content?.trim()?.lowercase()) {
                "list" -> {
                    val all = botRepository.listBots()
                    val nameById = all.associate { it.id to it.name }
                    val groups = groupRepository.listGroupsVisibleTo(caller)
                    if (groups.isEmpty()) PluginToolOutput(true, "(No group chats yet)")
                    else PluginToolOutput(
                        true,
                        groups.joinToString("\n") { g ->
                            "- group_id=\\\"${g.id}\\\" · \"${g.name}\" · admin=${nameById[g.adminBotId] ?: g.adminBotId} · mode=${g.replyMode}"
                        }.take(BOT_TOOL_MAX_CHARS),
                    )
                }
                "create" -> {
                    if (!caller.isMainBot) return@PluginTool PluginToolOutput(false, MAIN_BOT_ONLY)
                    val groupName = request.arguments["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (groupName.isBlank()) return@PluginTool PluginToolOutput(false, "Creating a group chat requires a name")
                    val mode = parseReplyMode(request.arguments["reply_mode"]?.jsonPrimitive?.content)
                    val desc = request.arguments["description"]?.jsonPrimitive?.content?.trim().orEmpty().take(200)
                    val memberNames = request.stringArray("member_names")
                    val resolvedMembers = mutableListOf(caller)
                    for (mName in memberNames) {
                        val bot = botRepository.findBotByName(mName.trim())
                            ?: return@PluginTool PluginToolOutput(false, "Member \"$mName\" not found")
                        if (bot.isPrivate) return@PluginTool PluginToolOutput(false, "Private Bot \"${bot.name}\" cannot join group chats")
                        if (resolvedMembers.none { it.id == bot.id }) resolvedMembers += bot
                    }
                    val group = GroupChat(
                        id = UUID.randomUUID().toString(),
                        name = groupName.take(40),
                        adminBotId = caller.id,
                        description = desc,
                        createdAt = System.currentTimeMillis(),
                        replyMode = mode ?: GroupReplyMode.ADMIN_FIRST,
                    )
                    runCatching {
                        groupRepository.saveGroup(group)
                        resolvedMembers.forEachIndexed { idx, bot ->
                            groupRepository.addMember(group.id, bot.id, idx)
                        }
                    }.fold(
                        onSuccess = {
                            PluginToolOutput(
                                true,
                                "✅ Created group chat \"${group.name}\" (group_id=${group.id}), members: ${resolvedMembers.joinToString(", ") { it.name }}",
                            )
                        },
                        onFailure = {
                            if (it is CancellationException) throw it
                            PluginToolOutput(false, "Failed to create group chat: ${it.message}")
                        },
                    )
                }
                "update" -> {
                    val groupId = request.arguments["group_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val group = groupRepository.getGroup(groupId)
                        ?: return@PluginTool PluginToolOutput(false, "Group chat $groupId not found")
                    if (!caller.isMainBot && group.adminBotId != caller.id) {
                        return@PluginTool PluginToolOutput(false, "Only the lead Bot or this group's admin can modify group info")
                    }
                    val next = group.copy(
                        name = request.arguments["name"]?.jsonPrimitive?.content?.trim()?.take(40)?.ifBlank { group.name } ?: group.name,
                        description = request.arguments["description"]?.jsonPrimitive?.content?.trim()?.take(200) ?: group.description,
                        replyMode = parseReplyMode(request.arguments["reply_mode"]?.jsonPrimitive?.content) ?: group.replyMode,
                    )
                    groupRepository.saveGroup(next)
                    PluginToolOutput(true, "✅ Updated group chat \"${next.name}\" (mode=${next.replyMode})")
                }
                "add_member", "remove_member" -> {
                    val action = request.arguments["action"]?.jsonPrimitive?.content?.trim()?.lowercase()
                    val groupId = request.arguments["group_id"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val group = groupRepository.getGroup(groupId)
                        ?: return@PluginTool PluginToolOutput(false, "Group chat $groupId not found")
                    if (!caller.isMainBot && group.adminBotId != caller.id) {
                        return@PluginTool PluginToolOutput(false, "Only the lead Bot or this group's admin can add or remove members")
                    }
                    val botName = request.arguments["bot_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val target = botRepository.findBotByName(botName)
                        ?: return@PluginTool PluginToolOutput(false, "No Bot named \"$botName\" found")
                    runCatching {
                        if (action == "add_member") {
                            require(!target.isPrivate) { "Private Bot \"${target.name}\" cannot join group chats" }
                            val current = groupRepository.getMembers(group.id)
                            if (current.none { it.id == target.id }) {
                                groupRepository.addMember(group.id, target.id, current.size)
                            }
                            "✅ Added ${target.name} to group chat \"${group.name}\""
                        } else {
                            require(target.id != group.adminBotId) {
                                "Cannot directly remove this group's current admin \"${target.name}\"; transfer admin or disband the group in group settings first"
                            }
                            groupRepository.removeMember(group.id, target.id)
                            "✅ Removed ${target.name} from group chat \"${group.name}\""
                        }
                    }.fold(
                        onSuccess = { PluginToolOutput(true, it) },
                        onFailure = {
                            if (it is CancellationException) throw it
                            PluginToolOutput(false, "Member change failed: ${it.message}")
                        },
                    )
                }
                else -> PluginToolOutput(false, "Unknown action; pass list / create / update / add_member / remove_member")
            }
        },
    )
}

private suspend fun GroupChatRepository.listGroupsVisibleTo(caller: top.wkbin.taixu.core.model.bot.Bot): List<GroupChat> =
    (if (caller.isMainBot) observeGroups() else observeGroupsForBot(caller.id)).first()

private fun parseReplyMode(raw: String?): GroupReplyMode? = when (raw?.trim()?.lowercase()) {
    "admin_first", "admin" -> GroupReplyMode.ADMIN_FIRST
    "all_members", "all" -> GroupReplyMode.ALL_MEMBERS
    else -> null
}
