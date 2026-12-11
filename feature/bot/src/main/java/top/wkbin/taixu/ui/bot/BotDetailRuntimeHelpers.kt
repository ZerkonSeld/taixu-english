package top.wkbin.taixu.ui.bot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.model.bot.BotMemoryFile
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.core.model.bot.MemoryCommit
import top.wkbin.taixu.core.model.bot.MemoryScopeKind
import top.wkbin.taixu.harness.bot.ExternalAgentRuntimeService
import top.wkbin.taixu.harness.bot.memory.BotMemoryManager
import top.wkbin.taixu.harness.bot.memory.ScopedBotMemoryCoordinator
import top.wkbin.taixu.runtime.webchat.ExternalAgentRuntimeServer

internal data class IssuedRuntimeTokenOutcome(
    val rawToken: String,
    val notice: String,
)

internal suspend fun executeIssueRuntimeToken(
    botId: String,
    label: String,
    expiresAt: Long?,
    service: ExternalAgentRuntimeService,
    server: ExternalAgentRuntimeServer?,
): IssuedRuntimeTokenOutcome {
    val issued = service.issueToken(botId, label, expiresAt)
    val expiryNote = expiresAt?.let { " (expires ${formatCapabilityDeadline(it)})" }.orEmpty()
    val serverNote = when {
        server == null -> " (LAN service unavailable)"
        server.status.value.isRunning -> "; LAN service is already running"
        withContext(Dispatchers.IO) { server.start() } -> "; LAN service started automatically"
        else -> "; LAN service failed to start, please enable it manually"
    }
    return IssuedRuntimeTokenOutcome(
        rawToken = issued.rawToken,
        notice = "Runtime token issued$expiryNote, copy it now$serverNote",
    )
}

internal fun resolveMemoryRepoId(
    botId: String,
    scope: MemoryScopeKind,
    selectedGroupId: String?,
): String? = when (scope) {
    MemoryScopeKind.BOT -> botId
    MemoryScopeKind.GROUP -> selectedGroupId?.takeIf { it.isNotBlank() }?.let { "group-$it" }
    MemoryScopeKind.TEAM -> ScopedBotMemoryCoordinator.TEAM_REPO_ID
}

internal suspend fun loadScopedMemorySnapshot(
    memoryManager: BotMemoryManager,
    botId: String,
    scope: MemoryScopeKind,
    selectedGroupId: String?,
    memberGroups: List<GroupChat>,
): Pair<List<BotMemoryFile>, List<MemoryCommit>> {
    val repoId = resolveMemoryRepoId(botId, scope, selectedGroupId) ?: return emptyList<BotMemoryFile>() to emptyList()
    if (scope != MemoryScopeKind.BOT) {
        val label = if (scope == MemoryScopeKind.TEAM) {
            "TeamShared"
        } else {
            memberGroups.firstOrNull { it.id == selectedGroupId }?.name ?: "GroupShared"
        }
        runCatching {
            if (memoryManager.listFiles(repoId).isEmpty()) {
                memoryManager.initRepo(repoId, label)
                val existing = runCatching { memoryManager.readMemory(repoId, ScopedBotMemoryCoordinator.GROUP_MAIN_FILE) }.getOrDefault("")
                if (existing.isBlank()) {
                    memoryManager.writeMemory(
                        repoId,
                        ScopedBotMemoryCoordinator.GROUP_MAIN_FILE,
                        "# $label shared memory\n",
                        "init: initialize shared memory repo",
                    )
                }
            }
        }
    }
    val files = runCatching { memoryManager.listFiles(repoId) }.getOrDefault(emptyList())
    val commits = runCatching { memoryManager.getCommitHistory(repoId) }.getOrDefault(emptyList())
    return files to commits
}
