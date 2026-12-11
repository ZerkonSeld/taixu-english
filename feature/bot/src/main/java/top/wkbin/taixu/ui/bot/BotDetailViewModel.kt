package top.wkbin.taixu.ui.bot

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.database.AiModelRepository
import top.wkbin.taixu.core.database.McpServerRepository
import top.wkbin.taixu.core.database.repository.BotScheduleRepository
import top.wkbin.taixu.core.database.repository.BotSecretRepository
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotCapabilityPolicy
import top.wkbin.taixu.core.model.bot.BotMemoryDocument
import top.wkbin.taixu.core.model.bot.BotMemoryFile
import top.wkbin.taixu.core.model.bot.BotSchedule
import top.wkbin.taixu.core.model.bot.BotScheduleDelivery
import top.wkbin.taixu.core.model.bot.BotSecretMeta
import top.wkbin.taixu.core.model.bot.ExternalAgentRuntimeToken
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.core.model.bot.MemoryCommit
import top.wkbin.taixu.core.model.bot.MemoryScopeKind
import top.wkbin.taixu.core.model.bot.MemoryUpdateEvent
import top.wkbin.taixu.harness.bot.BotOrchestrator
import top.wkbin.taixu.harness.bot.ExternalAgentRuntimeService
import top.wkbin.taixu.harness.bot.archive.BotPackageService
import top.wkbin.taixu.harness.bot.memory.BotMemoryManager
import top.wkbin.taixu.harness.bot.memory.ScopedBotMemoryCoordinator
import top.wkbin.taixu.harness.bot.schedule.BotScheduleWakeup
import top.wkbin.taixu.harness.bot.schedule.CronSchedule
import top.wkbin.taixu.runtime.webchat.ExternalAgentRuntimeServer
import top.wkbin.taixu.runtime.webchat.ExternalAgentRuntimeServerStatus

data class BotDetailUiState(
    val bot: Bot? = null,
    val memoryFiles: List<BotMemoryFile> = emptyList(),
    val commits: List<MemoryCommit> = emptyList(),
    val memoryScope: MemoryScopeKind = MemoryScopeKind.BOT,
    val selectedMemoryGroupId: String? = null,
    val memberGroups: List<GroupChat> = emptyList(),
    val schedules: List<BotSchedule> = emptyList(),
    val deliveries: List<BotScheduleDelivery> = emptyList(),
    val groups: List<GroupChat> = emptyList(),
    val runtimeTokens: List<ExternalAgentRuntimeToken> = emptyList(),
    val issuedRuntimeToken: String? = null,
    val secrets: List<BotSecretMeta> = emptyList(),
    val latestMemoryUpdate: MemoryUpdateEvent? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
)

class BotDetailViewModel(
    private val context: Context,
    private val botRepository: PersonaBotRepository,
    private val groupRepository: GroupChatRepository,
    private val scheduleRepository: BotScheduleRepository,
    private val orchestrator: BotOrchestrator,
    private val memoryManager: BotMemoryManager,
    private val packageService: BotPackageService,
    private val wakeup: BotScheduleWakeup? = null,
    private val models: AiModelRepository,
    private val mcpServerRepository: McpServerRepository? = null,
    private val externalRuntime: ExternalAgentRuntimeService? = null,
    private val externalRuntimeServer: ExternalAgentRuntimeServer? = null,
    private val secretRepository: BotSecretRepository? = null,
    private val scopedMemory: ScopedBotMemoryCoordinator? = null,
) : ViewModel() {
    val modelProfiles = models.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val mcpServers = (mcpServerRepository?.servers ?: kotlinx.coroutines.flow.flowOf())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val externalRuntimeServerStatus: StateFlow<ExternalAgentRuntimeServerStatus> =
        externalRuntimeServer?.status ?: MutableStateFlow(ExternalAgentRuntimeServerStatus()).asStateFlow()

    private val _uiState = MutableStateFlow(BotDetailUiState())
    val uiState: StateFlow<BotDetailUiState> = _uiState.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val notices = _notices.asSharedFlow()

    private val _deleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val deleted = _deleted.asSharedFlow()

    private var boundBotId: String? = null
    private var bindJobs: List<Job> = emptyList()
    private val memoryDrafts = mutableMapOf<Pair<String, String>, BotMemoryEditorState>()

    internal fun activeMemoryRepoId(botId: String = boundBotId.orEmpty()): String =
        resolveMemoryRepoId(botId, _uiState.value.memoryScope, _uiState.value.selectedMemoryGroupId) ?: botId

    internal fun memoryDraft(repoId: String, path: String) = memoryDrafts.getOrPut(repoId to path) { BotMemoryEditorState() }
    internal fun closeMemoryDraft(repoId: String, path: String) { memoryDrafts.remove(repoId to path) }

    fun bind(botId: String) {
        if (boundBotId == botId) return
        boundBotId = botId
        _uiState.update { it.copy(memoryScope = MemoryScopeKind.BOT, selectedMemoryGroupId = null) }
        bindJobs.forEach { it.cancel() }
        bindJobs = listOf(
            viewModelScope.launch { botRepository.observeBot(botId).collect { bot -> _uiState.update { it.copy(bot = bot) } } },
            viewModelScope.launch { scheduleRepository.observeForBot(botId).collect { list -> _uiState.update { it.copy(schedules = list) } } },
            viewModelScope.launch { scheduleRepository.observeDeliveries(botId).collect { list -> _uiState.update { it.copy(deliveries = list) } } },
            viewModelScope.launch { groupRepository.observeGroups().collect { list -> _uiState.update { it.copy(groups = list) } } },
            viewModelScope.launch { groupRepository.observeGroupsForBot(botId).collect { list -> _uiState.update { it.copy(memberGroups = list) } } },
            viewModelScope.launch {
                secretRepository?.observeAll()?.collect { all ->
                    val current = _uiState.value.bot
                    val filtered = if (current == null) emptyList() else all.filter {
                        it.requestedByBotId == botId || it.scopeBotId == botId || (it.scopeBotId == null && !current.isPrivate)
                    }
                    _uiState.update { it.copy(secrets = filtered) }
                }
            },
            viewModelScope.launch {
                scopedMemory?.updates?.collect { event ->
                    val memberIds = _uiState.value.memberGroups.map { it.id }
                    val matches = (event.scopeKind == MemoryScopeKind.BOT && event.targetId == botId) ||
                        event.scopeKind == MemoryScopeKind.TEAM ||
                        (event.scopeKind == MemoryScopeKind.GROUP && event.targetId in memberIds)
                    if (matches) {
                        _uiState.update { it.copy(latestMemoryUpdate = event) }
                        refreshMemory(botId)
                    }
                }
            },
            viewModelScope.launch {
                val (files, commits) = loadScopedMemorySnapshot(memoryManager, botId, MemoryScopeKind.BOT, null, emptyList())
                val tokens = runCatching { externalRuntime?.listTokens(botId).orEmpty() }.getOrDefault(emptyList())
                _uiState.update { it.copy(memoryFiles = files, commits = commits, runtimeTokens = tokens, loading = false) }
            },
        )
    }

    fun selectMemoryScope(scope: MemoryScopeKind, groupId: String? = null) {
        val botId = boundBotId ?: return
        val resolvedGroup = if (scope == MemoryScopeKind.GROUP) groupId ?: _uiState.value.memberGroups.firstOrNull()?.id else null
        _uiState.update { it.copy(memoryScope = scope, selectedMemoryGroupId = resolvedGroup) }
        viewModelScope.launch(Dispatchers.IO) { refreshMemory(botId) }
    }

    fun issueRuntimeToken(label: String, expiresAt: Long? = null) {
        val bot = _uiState.value.bot ?: return
        val service = externalRuntime ?: run { emit("External Runtime service unavailable"); return }
        launchBusy {
            val outcome = executeIssueRuntimeToken(bot.id, label, expiresAt, service, externalRuntimeServer)
            refreshRuntimeTokens(bot.id)
            _uiState.update { it.copy(issuedRuntimeToken = outcome.rawToken) }
            outcome.notice
        }
    }

    fun revokeRuntimeToken(tokenId: String) {
        val bot = _uiState.value.bot ?: return
        val service = externalRuntime ?: return
        launchBusy { service.revokeToken(tokenId); refreshRuntimeTokens(bot.id); "Token revoked" }
    }

    fun revokeExpiredRuntimeTokens() {
        val bot = _uiState.value.bot ?: return
        val service = externalRuntime ?: return
        launchBusy {
            val cleaned = service.revokeExpiredTokens(bot.id)
            refreshRuntimeTokens(bot.id)
            if (cleaned == 0) "No expired tokens to clean up" else "Cleaned up $cleaned expired tokens"
        }
    }

    fun restoreLocalRuntime() {
        val bot = _uiState.value.bot ?: return
        val service = externalRuntime ?: return
        launchBusy {
            service.restoreLocalRuntime(bot.id)
            refreshRuntimeTokens(bot.id)
            _uiState.update { it.copy(issuedRuntimeToken = null) }
            "Switched back to on-phone execution; unfinished external leases have been re-queued"
        }
    }

    fun toggleExternalRuntimeServer(enabled: Boolean) {
        val server = externalRuntimeServer ?: run { emit("LAN Runtime service unavailable"); return }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = if (enabled) server.start() else true.also { server.stop() }
            if (enabled && !ok) emit("Runtime service failed to start")
        }
    }

    fun clearIssuedRuntimeToken() { _uiState.update { it.copy(issuedRuntimeToken = null) } }

    private suspend fun refreshRuntimeTokens(botId: String) {
        val tokens = runCatching { externalRuntime?.listTokens(botId).orEmpty() }.getOrDefault(emptyList())
        _uiState.update { it.copy(runtimeTokens = tokens) }
    }

    fun dismissMemoryUpdate() { _uiState.update { it.copy(latestMemoryUpdate = null) } }

    fun saveSecret(name: String, purpose: String, rawValue: String, onlyThisBot: Boolean) {
        val bot = _uiState.value.bot ?: return
        val repo = secretRepository ?: return
        launchBusy {
            repo.saveSecretValue(name, rawValue, purpose, if (onlyThisBot || bot.isPrivate) bot.id else null)
            "Saved credential $name"
        }
    }

    fun deleteSecret(name: String) {
        val repo = secretRepository ?: return
        launchBusy { repo.deleteSecret(name); "Deleted credential $name" }
    }

    fun saveIdentity(
        name: String,
        role: String,
        persona: String,
        modelId: String,
        modelVariant: String?,
        isMainBot: Boolean,
        avatarSeed: String,
        allowModelSelection: Boolean,
    ) {
        val bot = _uiState.value.bot ?: return
        save(
            name, role, persona, modelId, modelVariant, isMainBot, avatarSeed, allowModelSelection,
            bot.capabilityServerNames, bot.capabilityToolNames, bot.capabilityExpiresAt,
            bot.capabilityCatalogNames, bot.isPrivate, bot.workspacePath.orEmpty(), bot.approvalMode,
        )
    }

    fun saveSecurity(
        capabilityServerNames: List<String>?,
        capabilityToolNames: Map<String, List<String>>,
        capabilityExpiresAt: Long?,
        capabilityCatalogNames: List<String>,
        isPrivate: Boolean,
        workspacePath: String,
        approvalMode: String?,
    ) {
        val bot = _uiState.value.bot ?: return
        save(
            bot.name, bot.role, bot.systemPrompt, bot.modelId.orEmpty(), bot.modelVariant,
            if (isPrivate) false else bot.isMainBot, bot.avatarSeed, bot.allowModelSelection,
            capabilityServerNames, capabilityToolNames, capabilityExpiresAt, capabilityCatalogNames,
            isPrivate, workspacePath, approvalMode,
        )
    }

    fun save(
        name: String,
        role: String,
        persona: String,
        modelId: String,
        modelVariant: String?,
        isMainBot: Boolean,
        avatarSeed: String,
        allowModelSelection: Boolean,
        capabilityServerNames: List<String>? = null,
        capabilityToolNames: Map<String, List<String>> = emptyMap(),
        capabilityExpiresAt: Long? = null,
        capabilityCatalogNames: List<String> = emptyList(),
        isPrivate: Boolean = false,
        workspacePath: String = "",
        approvalMode: String? = null,
    ) {
        val bot = _uiState.value.bot ?: return
        if (name.isBlank() || role.isBlank() || persona.isBlank()) {
            emit("Please fill in name, role and persona")
            return
        }
        launchBusy {
            orchestrator.updateBot(
                botId = bot.id,
                name = name,
                role = role,
                systemPrompt = persona,
                modelId = modelId.trim().takeIf { it.isNotBlank() },
                modelVariant = modelVariant,
                allowModelSelection = allowModelSelection,
                isMainBot = isMainBot,
                avatarSeed = avatarSeed,
                capabilityPolicy = BotCapabilityPolicy(
                    servers = capabilityServerNames,
                    tools = capabilityToolNames,
                    expiresAt = capabilityExpiresAt,
                    catalogServers = capabilityCatalogNames,
                ),
                isPrivate = isPrivate,
                workspacePath = workspacePath,
                approvalMode = approvalMode,
            )
            if (isPrivate && _uiState.value.memoryScope != MemoryScopeKind.BOT) {
                _uiState.update { it.copy(memoryScope = MemoryScopeKind.BOT, selectedMemoryGroupId = null) }
            }
            refreshMemory(bot.id)
            "Saved"
        }
    }

    fun deleteBot() {
        val bot = _uiState.value.bot ?: return
        launchBusy {
            orchestrator.deleteBot(bot.id)
            scheduleRepository.deleteForBot(bot.id)
            wakeup?.request()
            _deleted.tryEmit(Unit)
            "Deleted ${bot.name}"
        }
    }

    fun rollback(hash: String) {
        val bot = _uiState.value.bot ?: return
        val repoId = activeMemoryRepoId(bot.id)
        launchBusy {
            val result = orchestrator.rollbackMemory(repoId, hash)
            refreshMemory(bot.id)
            "Restored to ${hash.take(8)}; pre-restore snapshot ${result.backupHash.take(8)} kept"
        }
    }

    fun exportBot(includeHistory: Boolean = true) {
        val bot = _uiState.value.bot ?: return
        launchBusy { exportBotPackage(context, packageService, bot, includeHistory) }
    }

    suspend fun readMemoryDocument(repoId: String, path: String) = memoryManager.readDocument(repoId, path)
    suspend fun memoryDiff(repoId: String, hash: String) = memoryManager.getCommitDiff(repoId, hash)

    suspend fun saveMemoryDocument(repoId: String, document: BotMemoryDocument, content: String) {
        val botId = boundBotId ?: error("Bot switched, not saved")
        orchestrator.saveMemoryDocument(repoId, document.path, content, document.revision)
        refreshMemory(botId)
    }

    fun addSchedule(cron: String, instruction: String, groupId: String?) {
        val bot = _uiState.value.bot ?: return
        if (instruction.isBlank()) { emit("Please enter the instruction to run at the scheduled time"); return }
        val next = runCatching { CronSchedule.parse(cron).nextAfter(System.currentTimeMillis()) }
            .getOrElse { emit("Invalid Cron expression: ${it.message}"); return }
            ?: run { emit("Cron expression has no trigger time in the next two years"); return }
        launchBusy {
            scheduleRepository.saveSchedule(
                BotSchedule(UUID.randomUUID().toString(), bot.id, groupId, cron.trim(), instruction.trim(), true, next, null, System.currentTimeMillis()),
            )
            wakeup?.request()
            "Scheduled task added"
        }
    }

    fun setScheduleEnabled(schedule: BotSchedule, enabled: Boolean) {
        launchBusy {
            val next = if (enabled) CronSchedule.parse(schedule.cron).nextAfter(System.currentTimeMillis()) ?: Long.MAX_VALUE else schedule.nextRunAt
            scheduleRepository.saveSchedule(schedule.copy(enabled = enabled, nextRunAt = next))
            wakeup?.request()
            if (enabled) "Scheduled task enabled" else "Scheduled task disabled"
        }
    }

    fun deleteSchedule(id: String) {
        launchBusy { scheduleRepository.deleteSchedule(id); wakeup?.request(); "Scheduled task deleted" }
    }

    private suspend fun refreshMemory(botId: String) {
        val snapshot = _uiState.value
        val (files, commits) = loadScopedMemorySnapshot(
            memoryManager, botId, snapshot.memoryScope, snapshot.selectedMemoryGroupId, snapshot.memberGroups,
        )
        _uiState.update { it.copy(memoryFiles = files, commits = commits) }
    }

    private fun launchBusy(block: suspend () -> String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            runCatching { block() }.onSuccess { emit(it) }.onFailure { emit("Operation failed: ${it.message}") }
            _uiState.update { it.copy(busy = false) }
        }
    }

    private fun emit(message: String) { _notices.tryEmit(message) }
}
