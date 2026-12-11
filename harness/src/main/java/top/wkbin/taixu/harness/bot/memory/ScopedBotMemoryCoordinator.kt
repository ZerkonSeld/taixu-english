package top.wkbin.taixu.harness.bot.memory

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotMemoryFile
import top.wkbin.taixu.core.model.bot.MemoryCommit
import top.wkbin.taixu.core.model.bot.MemoryScopeKind
import top.wkbin.taixu.core.model.bot.MemoryUpdateEvent

/**
 * 个人（BOT）/ 群聊（GROUP）/ 团队（TEAM）三层记忆协调器与权限门卫。
 *
 * 复用 [BotMemoryManager] 的 JGit 存储（通过 `group-<groupId>` 与 `team-shared` 作用域键隔离目录），
 * 同时校验隐私 Bot 边界、群成员归属、密钥防写入与记忆更新事件广播。
 */
class ScopedBotMemoryCoordinator(
    private val memoryManager: BotMemoryManager,
    private val botRepository: PersonaBotRepository,
    private val groupRepository: GroupChatRepository,
) {
    private val _updates = MutableSharedFlow<MemoryUpdateEvent>(extraBufferCapacity = 32)
    val updates: SharedFlow<MemoryUpdateEvent> = _updates.asSharedFlow()

    fun groupRepoId(groupId: String): String = "group-$groupId"

    suspend fun readScoped(
        caller: Bot,
        sessionId: String,
        scopeRaw: String?,
        relativePath: String,
        requestedGroupId: String? = null,
        targetBotName: String? = null,
    ): String {
        return when (parseScope(scopeRaw)) {
            MemoryScopeKind.BOT -> {
                val target = resolveBotReadTarget(caller, targetBotName)
                val normalizedPath = relativePath.trim().trimStart('/')
                if (target.id != caller.id && !caller.isMainBot) {
                    require(normalizedPath == BotMemoryManager.PERSONA) {
                        "Cross-member access only allows reading the public persona (persona.md); no permission to read private memory files of \"${target.name}\""
                    }
                    return memoryManager.readMemory(target.id, BotMemoryManager.PERSONA)
                }
                memoryManager.readMemory(target.id, relativePath)
            }
            MemoryScopeKind.GROUP -> {
                require(!caller.isPrivate) { "Private Bots do not participate in group shared memory" }
                val groupId = resolveAuthorizedGroupId(caller, sessionId, requestedGroupId)
                memoryManager.readMemory(groupRepoId(groupId), relativePath.ifBlank { GROUP_MAIN_FILE })
            }
            MemoryScopeKind.TEAM -> {
                require(!caller.isPrivate) { "Private Bots are isolated from team-wide memory" }
                memoryManager.readMemory(TEAM_REPO_ID, relativePath.ifBlank { TEAM_MAIN_FILE })
            }
        }
    }

    internal data class ScopedMemoryWriteOutcome(
        val scopeKind: MemoryScopeKind,
        val targetId: String,
        val path: String,
        val commit: MemoryCommit?,
    )

    suspend fun writeScoped(
        caller: Bot,
        sessionId: String,
        scopeRaw: String?,
        relativePath: String,
        content: String,
        commitMessage: String,
        requestedGroupId: String? = null,
        targetBotName: String? = null,
    ): Pair<MemoryScopeKind, MemoryCommit?> =
        writeScopedDetailed(caller, sessionId, scopeRaw, relativePath, content, commitMessage, requestedGroupId, targetBotName)
            .let { it.scopeKind to it.commit }

    internal suspend fun writeScopedDetailed(
        caller: Bot,
        sessionId: String,
        scopeRaw: String?,
        relativePath: String,
        content: String,
        commitMessage: String,
        requestedGroupId: String? = null,
        targetBotName: String? = null,
    ): ScopedMemoryWriteOutcome {
        rejectLikelySecrets(content)
        val kind = parseScope(scopeRaw)
        return when (kind) {
            MemoryScopeKind.BOT -> {
                val target = resolveBotWriteTarget(caller, targetBotName)
                val path = relativePath.ifBlank { BotMemoryManager.DIALOGUE_NOTES }
                val commit = memoryManager.writeMemory(target.id, path, content, commitMessage)
                if (commit != null) notifyUpdated(MemoryScopeKind.BOT, target.id, "${target.name} updated $path")
                ScopedMemoryWriteOutcome(MemoryScopeKind.BOT, target.id, path, commit)
            }
            MemoryScopeKind.GROUP -> {
                require(!caller.isPrivate) { "Private Bots cannot write group memory" }
                val groupId = resolveAuthorizedGroupId(caller, sessionId, requestedGroupId)
                val path = relativePath.ifBlank { GROUP_MAIN_FILE }
                val repoId = groupRepoId(groupId)
                val commit = memoryManager.writeMemory(repoId, path, content.take(MAX_GROUP_MEMORY_CHARS), commitMessage)
                if (commit != null) notifyUpdated(MemoryScopeKind.GROUP, groupId, "${caller.name} updated group memory $path")
                ScopedMemoryWriteOutcome(MemoryScopeKind.GROUP, groupId, path, commit)
            }
            MemoryScopeKind.TEAM -> {
                require(!caller.isPrivate) { "Private Bots cannot write team memory" }
                val isGroupAdmin = groupRepository.countGroupsAsAdmin(caller.id) > 0
                val path = relativePath.ifBlank { if (caller.isMainBot || isGroupAdmin) TEAM_MAIN_FILE else TEAM_SHARED_TOPIC }
                if (path.equals(TEAM_MAIN_FILE, ignoreCase = true) && !caller.isMainBot && !isGroupAdmin) {
                    throw IllegalArgumentException("Only the lead Bot or group admin can write the team resident MEMORY.md; regular members should write shared.md")
                }
                val commit = memoryManager.writeMemory(TEAM_REPO_ID, path, content.take(MAX_TEAM_MEMORY_CHARS), commitMessage)
                if (commit != null) notifyUpdated(MemoryScopeKind.TEAM, TEAM_REPO_ID, "${caller.name} updated team memory $path")
                ScopedMemoryWriteOutcome(MemoryScopeKind.TEAM, TEAM_REPO_ID, path, commit)
            }
        }
    }

    suspend fun listScoped(
        caller: Bot,
        sessionId: String,
        scopeRaw: String?,
        requestedGroupId: String? = null,
    ): List<BotMemoryFile> = when (parseScope(scopeRaw)) {
        MemoryScopeKind.BOT -> memoryManager.listFiles(caller.id)
        MemoryScopeKind.GROUP -> {
            require(!caller.isPrivate) { "Private Bots do not participate in group chat memory" }
            val groupId = resolveAuthorizedGroupId(caller, sessionId, requestedGroupId)
            memoryManager.listFiles(groupRepoId(groupId))
        }
        MemoryScopeKind.TEAM -> {
            require(!caller.isPrivate) { "Private Bot is isolated" }
            memoryManager.listFiles(TEAM_REPO_ID)
        }
    }

    suspend fun readGroupAlwaysMemory(groupId: String): String =
        runCatching { memoryManager.readMemory(groupRepoId(groupId), GROUP_MAIN_FILE).trim() }.getOrDefault("")

    suspend fun readTeamAlwaysMemory(): String =
        runCatching { memoryManager.readMemory(TEAM_REPO_ID, TEAM_MAIN_FILE).trim() }.getOrDefault("")

    fun notifyUpdated(kind: MemoryScopeKind, targetId: String, summary: String) {
        _updates.tryEmit(
            MemoryUpdateEvent(
                scopeKind = kind,
                targetId = targetId,
                summary = summary,
                timestamp = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun resolveBotReadTarget(caller: Bot, targetName: String?): Bot {
        val clean = targetName?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals(caller.name, ignoreCase = true)) return caller
        require(!caller.isPrivate) { "Privacy isolation: private Bots cannot read other members' memory" }
        val target = requireNotNull(botRepository.findBotByName(clean)) { "No Bot named \"$clean\" found" }
        require(!target.isPrivate) { "Privacy isolation: reading memory of private Bot \"${target.name}\" is forbidden" }
        return target
    }

    private suspend fun resolveBotWriteTarget(caller: Bot, targetName: String?): Bot {
        val clean = targetName?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals(caller.name, ignoreCase = true)) return caller
        require(caller.isMainBot) { "Only the lead Bot can modify other public members' memory on their behalf" }
        val target = requireNotNull(botRepository.findBotByName(clean)) { "No Bot named \"$clean\" found" }
        require(!target.isPrivate) { "Privacy isolation: other Bots are forbidden to modify memory of private Bot \"${target.name}\"" }
        return target
    }

    private suspend fun resolveAuthorizedGroupId(caller: Bot, sessionId: String, explicitGroupId: String?): String {
        val fromSession = botRepository.observeGroupSessionRefs().first()[sessionId]?.groupId
        val resolved = explicitGroupId?.trim()?.takeIf { it.isNotEmpty() } ?: fromSession
            ?: groupRepository.observeGroupsForBot(caller.id).first().firstOrNull()?.id
            ?: throw IllegalArgumentException("Owning group chat not found, please pass group_id")
        val members = groupRepository.getMembers(resolved)
        require(members.any { it.id == caller.id }) { "You are not a member of group chat $resolved and cannot access its memory" }
        return resolved
    }

    companion object {
        const val TEAM_REPO_ID = "team-shared"
        const val GROUP_MAIN_FILE = "MEMORY.md"
        const val TEAM_MAIN_FILE = "MEMORY.md"
        const val TEAM_SHARED_TOPIC = "shared.md"
        const val MAX_GROUP_MEMORY_CHARS = 12_000
        const val MAX_TEAM_MEMORY_CHARS = 4_000

        private val SECRET_PATTERNS = listOf(
            Regex("\\bsk-[A-Za-z0-9_-]{16,}\\b"),
            Regex("\\bAIza[0-9A-Za-z_-]{28,}\\b"),
            Regex("\\bgh[pousr]_[A-Za-z0-9]{20,}\\b"),
            Regex("\\btx_rt_[A-Za-z0-9_-]{16,}\\b"),
            Regex("(?i)\\bBearer\\s+[A-Za-z0-9._-]{20,}\\b"),
        )

        fun rejectLikelySecrets(content: String) {
            require(SECRET_PATTERNS.none { it.containsMatchIn(content) }) {
                "Security block: writing suspected API Key / Token plaintext to memory is forbidden; use request-secret secure credentials instead"
            }
        }

        fun parseScope(raw: String?): MemoryScopeKind = when (raw?.trim()?.lowercase()) {
            null, "", "own", "bot", "self" -> MemoryScopeKind.BOT
            "group" -> MemoryScopeKind.GROUP
            "team" -> MemoryScopeKind.TEAM
            else -> throw IllegalArgumentException("Unknown memory scope \"$raw\"; options: own / group / team")
        }
    }
}
