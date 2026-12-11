package top.wkbin.taixu.harness.bot

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.HarnessRuntimeRepository
import top.wkbin.taixu.core.database.HarnessSessionEntity
import top.wkbin.taixu.core.database.HarnessSessionRepository
import top.wkbin.taixu.core.database.repository.BotAssignmentRepository
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.harness.effects.safeTake
import top.wkbin.taixu.core.database.task.AgentTaskRepository
import top.wkbin.taixu.core.database.task.AgentTaskStatus
import top.wkbin.taixu.core.model.ApprovalMode
import top.wkbin.taixu.core.model.SessionRunState
import top.wkbin.taixu.core.model.bot.BotAssignment
import top.wkbin.taixu.core.model.bot.BotAssignmentRequest
import top.wkbin.taixu.core.model.bot.BotAssignmentStatus
import top.wkbin.taixu.core.model.bot.BotInboxSource
import top.wkbin.taixu.core.model.bot.BotWorkBatch
import top.wkbin.taixu.core.model.bot.BotWorkBatchStatus
import top.wkbin.taixu.harness.HarnessPathResolver
import top.wkbin.taixu.harness.bot.inbox.BotInboxProjection
import top.wkbin.taixu.harness.groupchat.GroupTurnOutcome
import top.wkbin.taixu.harness.session.SessionControl

fun interface BotAssignmentExecutor {
    suspend fun execute(task: BotAssignment, request: BotAssignmentRequest, admitted: suspend (String?) -> Unit): GroupTurnOutcome
}

/** Each task owns one native root session. Later instructions become durable turns in that session. */
class BotAssignmentRuntime(
    private val repository: BotAssignmentRepository,
    private val groups: GroupChatRepository,
    private val bots: PersonaBotRepository,
    private val sessions: HarnessSessionRepository,
    private val control: SessionControl,
    private val tracker: BotAssignmentTracker,
    private val executor: BotAssignmentExecutor,
    private val logger: AppLogger,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val modelManager: BotModelManager? = null,
    private val taskUsage: GroupTaskUsage? = null,
    private val nativeTasks: AgentTaskRepository? = null,
    private val runtimeRepository: HarnessRuntimeRepository? = null,
    private val capabilityScope: BotCapabilityScope? = null,
    private val inbox: BotInboxProjection? = null,
) {
    private val pump = AssignmentRequestPump(repository, scope, logger, ::execute)
    private val maintenanceLock = Mutex()
    private var maintenanceJob: Job? = null

    suspend fun start() {
        pump.start()
        runCatching { repository.reconcileWaitingBatches() }
            .onFailure { logger.w("[BotAssignment] Batch convergence failed: ${it.message}") }
        maintenanceLock.withLock {
            if (maintenanceJob?.isActive == true) return@withLock
            maintenanceJob = scope.launch {
                while (true) {
                    delay(BATCH_SWEEP_MS)
                    runCatching { repository.reconcileWaitingBatches() }
                        .onFailure { logger.w("[BotAssignment] Batch convergence failed: ${it.message}") }
                }
            }
        }
    }

    suspend fun create(botId: String, groupId: String, requesterId: String, sourceSessionId: String, instruction: String,
        writePaths: List<String> = emptyList(), dependsOn: List<String> = emptyList(), workId: String? = null,
        proposalId: String? = null, workItemId: String? = null, operationId: String? = workId): BotAssignment {
        val create = suspend { createTask(botId, groupId, requesterId, sourceSessionId, instruction, writePaths, dependsOn, workId, proposalId, workItemId, operationId) }
        return modelManager?.withBotLock(botId, create) ?: create()
    }

    suspend fun batchSize(batchId: String): Int = repository.batchTaskCount(batchId)

    private suspend fun createTask(botId: String, groupId: String, requesterId: String, sourceSessionId: String, instruction: String,
        writePaths: List<String>, dependsOn: List<String>, workId: String?, proposalId: String?, workItemId: String?, operationId: String?): BotAssignment {
        start()
        require(instruction.isNotBlank()) { "Task content cannot be empty" }
        val bot = requireNotNull(bots.getBot(botId)) { "Executing member does not exist" }
        val source = requireNotNull(sessions.findById(sourceSessionId)) { "Source Session does not exist" }
        require(groups.getMembers(groupId).any { it.id == requesterId }) { "Requester is not in the group" }
        require(groups.getMembers(groupId).any { it.id == botId }) { "Executing member is not in the group" }
        val workspace = source.workspace.ifBlank { "/workspace" }
        require(writePaths.all { HarnessPathResolver().isWithinWorkspace(it, workspace) }) {
            "Write paths must be inside the source Workspace $workspace; use Workspace-relative paths or absolute paths in that Workspace, not /root"
        }
        require(groups.getTeam(groupId).canAssign(requesterId, botId) || groups.getGovernance(groupId).canRoute(requesterId, botId)) { "New tasks can only be assigned to direct subordinates in this group" }
        val parent = repository.assignmentForSession(sourceSessionId)
        if (parent != null) {
            require(parent.groupId == groupId && parent.botId == requesterId) { "Cannot delegate the original Task across groups" }
            require(parent.status == BotAssignmentStatus.RUNNING) { "The original Task has stopped and cannot be dispatched further" }
            var ancestor: BotAssignment? = parent
            var depth = 1
            while (ancestor?.parentAssignmentId != null) {
                depth++
                require(depth < 8) { "Task collaboration is limited to eight levels; no infinite recursion" }
                ancestor = repository.get(requireNotNull(ancestor.parentAssignmentId))
            }
        }
        val policy = groups.getGovernance(groupId)
        val inherited = parent?.proposalId?.takeIf { policy.executionRules(groups.getTeam(groupId), botId).isNotEmpty() }
        val proposal = (proposalId ?: inherited)?.let { requireNotNull(groups.getProposal(it)) { "Proposal does not exist" } }
        require(inherited == null || proposalId != null || parent?.proposalVersion == proposal?.version) { "The parent Task's bound proposal is stale, please re-verify" }
        require(proposal == null || proposal.groupId == groupId) { "Proposal does not belong to this group" }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val batch = workId?.let {
            BotWorkBatch(
                id = it,
                groupId = groupId,
                requesterBotId = requesterId,
                requesterSessionId = sourceSessionId,
                originOperationId = it,
                revision = 1,
                status = BotWorkBatchStatus.WAITING_CHILDREN,
                createdAt = now,
                updatedAt = now,
            )
        }
        val root = proposal?.rootWorkId ?: parent?.rootWorkId ?: rootWorkId(sourceSessionId, operationId, groupId)
        val stage = when {
            (proposal != null && parent != null && parent.botId == proposal.rule.executorId) ||
                parent?.stageId?.startsWith("delivery:") == true -> "delivery:${parent?.id}"
            proposal != null && botId == proposal.rule.reviewerId -> "review:${proposal.id}:${proposal.version}"
            proposal != null -> "execute:${proposal.id}:${proposal.version}"
            else -> "delegate:${parent?.id ?: "root"}:$botId"
        }
        val item = workItemId?.trim()?.takeIf { it.isNotEmpty() } ?: botId
        require(item.length <= 120) { "Work item ID is at most 120 characters" }
        val task = BotAssignment(id, groupId, botId, bot.name, instruction.lineSequence().first().safeTake(60), instruction,
            BotAssignmentStatus.QUEUED, writePaths, now, now, sessionId = UUID.randomUUID().toString(),
            reportToBotId = requesterId, independent = true, dependsOn = dependsOn, batchId = workId, parentAssignmentId = parent?.id,
            proposalId = proposal?.id, proposalVersion = proposal?.version,
            rootWorkId = root, stageId = root?.let { stage }, workItemId = root?.let { item })
        val session = HarnessSessionEntity(
            id = requireNotNull(task.sessionId), title = "${bot.name} · ${task.title}", createdAt = now, updatedAt = now,
            modelId = bot.modelId,
            modelVariant = bot.modelVariant,
            // Empty is a persisted workspace identity too; the environment maps it to /workspace.
            workspace = source.workspace, projectType = source.projectType,
            approvalMode = ApprovalMode.FULL_ACCESS.id, executionTargetJson = source.executionTargetJson,
        )
        val nativeSource = nativeTasks?.listForSession(sourceSessionId, AgentTaskStatus.ACTIVE)
            ?.singleOrNull { it.operationId == operationId && it.groupId == groupId }
        val granted = task.copy(capabilityGrant = capabilityScope?.issueTaskGrant(task, sourceSessionId))
        val admitted = repository.createIndependentOnce(granted, session, BotAssignmentRequest("initial:$id", id, instruction, now), batch, operationId, nativeSource?.id)
        return requireNotNull(repository.get(admitted)) { "Dispatch receipt does not exist" }
    }

    suspend fun rootWorkId(sessionId: String, operationId: String?, groupId: String): String? {
        repository.assignmentForSession(sessionId)?.let { return it.rootWorkId.takeIf { _ -> it.groupId == groupId } }
        if (operationId == null) return null
        return nativeTasks?.listForSession(sessionId, AgentTaskStatus.ACTIVE)
            ?.singleOrNull { it.operationId == operationId && it.groupId == groupId }?.groupWorkId
    }

    suspend fun continueTask(id: String, groupId: String, instruction: String, requestId: String = UUID.randomUUID().toString()): String {
        start()
        require(instruction.isNotBlank()) { "Please enter a follow-up request" }
        val task = requireNotNull(repository.get(id)) { "Task does not exist" }
        require(task.independent && task.groupId == groupId) { "This Task doesn't belong to the current group chat or has no independent Session" }
        val sessionId = requireNotNull(task.sessionId)
        requireNotNull(sessions.findById(sessionId)) { "The original Task Session was deleted; cannot guess another Session to continue" }
        // A blocked/interrupted session may have been resumed independently by native recovery.
        if (!task.status.isActive) {
            control.prepareRemoteSession(sessionId)
            require(control.sessionRunStates.value[sessionId] !in BUSY_STATES) { "The original Session is still running, check its run state first" }
        }
        repository.enqueueRequest(BotAssignmentRequest(requestId, id, instruction.trim(), System.currentTimeMillis()))
        return requestId
    }

    suspend fun awaitRequest(id: String): BotAssignmentRequest = repository.observeRequest(id).first {
        it == null || it.status !in setOf(BotAssignmentRequest.PENDING, BotAssignmentRequest.SUBMITTING, BotAssignmentRequest.ADMITTED)
    } ?: error("Follow-up request cleared")

    suspend fun awaitTask(id: String): BotAssignment {
        val group = requireNotNull(repository.get(id)?.groupId)
        return repository.observeForGroup(group).first { rows -> rows.none { it.id == id && it.status.isActive } }
            .firstOrNull { it.id == id } ?: error("Task cleared")
    }
    suspend fun awaitSynchronousTask(id: String, sourceSessionId: String): BotAssignment = awaitTask(id).also { task ->
        if (task.parentAssignmentId != null) repository.acknowledgeSynchronousResult(task.id, task.revision, task.status.name, sourceSessionId)
    }
    suspend fun taskForId(id: String) = repository.get(id)
    suspend fun describeUsage(id: String): String = taskUsage?.describe(id) ?: "Task usage ledger not connected yet"
    suspend fun cancelGroup(groupId: String) {
        repository.observeForGroup(groupId).first().filter { it.independent }.forEach { task ->
            if (task.status.isActive || control.sessionRunStates.value[task.sessionId] in BUSY_STATES) {
                tracker.cancel(task.id)
                task.sessionId?.let(control::cancel)
            }
        }
    }
    suspend fun history(id: String) = repository.requestsFor(id)
    suspend fun taskForSession(sessionId: String) = repository.assignmentForSession(sessionId)
    suspend fun report(sessionId: String, reason: String?, artifacts: List<String>) = repository.reportBlock(sessionId, reason, artifacts)

    private suspend fun execute(request: BotAssignmentRequest) {
        if (!repository.claimRequest(request.id, System.currentTimeMillis())) return
        val task = repository.get(request.assignmentId) ?: return
        val botId = task.botId
        // 单条 request 才是可见性单元；assignment 会把多次追加要求折叠成一次观察。
        inbox?.admit(botId, BotInboxSource.ASSIGNMENT, request.id, "Assigned Task", sessionId = task.sessionId)
        tracker.track(task, currentCoroutineContext()[Job])
        var observed = false
        try {
            val sessionId = requireNotNull(task.sessionId)
            requireNotNull(sessions.findById(sessionId)) { "Independent Task Session deleted" }
            control.prepareRemoteSession(sessionId)
            check(control.sessionRunStates.value[sessionId] !in BUSY_STATES) { "The original Task Session is still running; not resubmitted" }
            // Repair legacy source-model inheritance and interrupted selection synchronizations before resuming.
            val syncModel: suspend () -> Unit = {
                val bot = requireNotNull(bots.getBot(task.botId)) { "Executing member does not exist" }
                sessions.setModelSelection(sessionId, bot.modelId, bot.modelVariant, System.currentTimeMillis())
            }
            if (modelManager != null) modelManager.withBotLock(task.botId, syncModel) else syncModel()
            val result = executor.execute(task, request) { nativeId ->
                check(repository.admitRequest(request.id, nativeId)) { "Task stopped or acceptance receipt not saved" }
                observed = true
                inbox?.observe(botId, BotInboxSource.ASSIGNMENT, request.id)
            }
            if (!result.uncertain) withTimeout(10_000) {
                control.sessionRunStates.first { it[sessionId] !in BUSY_STATES }
            }
            val state = control.sessionRunStates.value[sessionId]
            result.blockedReason?.let { reason ->
                repository.reportBlock(sessionId, reason, repository.getRequest(request.id)?.artifacts.orEmpty())
            }
            val unknownEffects = if (result.blockedReason == null) false else {
                val native = repository.getRequest(request.id)?.nativeTaskId?.let { nativeTasks?.find(it) }
                val operation = native?.operationId?.let { runtimeRepository?.findOperation(it) }
                operation == null || operation.sessionId != sessionId ||
                    (operation.pendingEffectKind == "tool" && operation.replayPolicy != "safe") ||
                    assignmentEffectsUncertain(control.persistedMessages(sessionId), operation.startLeafId)
            }
            val uncertain = result.uncertain || unknownEffects || state == SessionRunState.IDLE && result.blockedReason == null
            val failed = result.failed || state == SessionRunState.FAILED
            val detail = if (unknownEffects) "Original Tool side effects or history need review; first verify the original Session and artifacts read-only.\n${result.text}" else result.text
            repository.finishRequest(request.id, !failed, uncertain, result.text, if (failed || uncertain) detail else null)
            when {
                uncertain -> inbox?.defer(
                    botId,
                    BotInboxSource.ASSIGNMENT,
                    request.id,
                    observedAt = if (observed) System.currentTimeMillis() else null,
                )
                observed -> Unit
                failed -> inbox?.ignore(botId, BotInboxSource.ASSIGNMENT, request.id)
                else -> inbox?.defer(botId, BotInboxSource.ASSIGNMENT, request.id)
            }
        } catch (cancelled: CancellationException) {
            task.sessionId?.let(control::cancel)
            withContext(NonCancellable) {
                repository.finishRequest(request.id, false, true, null, "Execution interrupted, result needs review")
                inbox?.defer(
                    botId,
                    BotInboxSource.ASSIGNMENT,
                    request.id,
                    observedAt = if (observed) System.currentTimeMillis() else null,
                )
            }
            throw cancelled
        } catch (failure: Exception) {
            logger.e("[BotAssignment] Independent Task result needs review", failure)
            repository.finishRequest(request.id, false, true, null, "Result needs review: ${failure.message}")
            inbox?.defer(
                botId,
                BotInboxSource.ASSIGNMENT,
                request.id,
                observedAt = if (observed) System.currentTimeMillis() else null,
            )
        } finally {
            tracker.untrack(task.id)
        }
    }

    companion object {
        private val BUSY_STATES = setOf(SessionRunState.RUNNING, SessionRunState.WAITING_APPROVAL)
        private const val BATCH_SWEEP_MS = 2_000L
    }
}
