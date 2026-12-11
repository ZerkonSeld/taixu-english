package top.wkbin.taixu.harness.recovery

import java.util.UUID
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.database.AgentApprovalRepository
import top.wkbin.taixu.core.database.HarnessRuntimeRepository
import top.wkbin.taixu.harness.effects.ToolRecoveryNotice
import top.wkbin.taixu.harness.events.HarnessEvent
import top.wkbin.taixu.harness.events.HarnessEventBus
import top.wkbin.taixu.harness.operation.OperationCoordinator
import top.wkbin.taixu.harness.operation.OperationPhase
import top.wkbin.taixu.harness.operation.OperationSnapshot
import top.wkbin.taixu.harness.operation.OperationStatus
import top.wkbin.taixu.harness.operation.ReplayPolicy
import top.wkbin.taixu.harness.session.SessionTreeStore

sealed interface RecoveryOutcome {
    data object Clean : RecoveryOutcome
    data class Suspended(val operationId: String, val reason: String) : RecoveryOutcome
    data class ToolInterrupted(val operationId: String, val toolCallId: String) : RecoveryOutcome
    data object WaitingApproval : RecoveryOutcome
}

/** Applies explicit crash policy from the last durable operation snapshot. */
class RecoveryManager(
    private val repository: HarnessRuntimeRepository,
    private val coordinator: OperationCoordinator,
    private val approvalRepository: AgentApprovalRepository? = null,
    private val json: Json,
    private val eventBus: HarnessEventBus,
) {
    suspend fun recoverSession(sessionId: String): RecoveryOutcome {
        val laneNames = listOf(SessionTreeStore.MAIN_LANE) +
            repository.listActiveOperations(sessionId).map { it.laneName }
                .filter { it != SessionTreeStore.MAIN_LANE }.distinct()
        var mainOutcome: RecoveryOutcome = RecoveryOutcome.Clean
        for (laneName in laneNames) {
            // An old operation row can survive a lane move; only its current pointer is recoverable.
            if (laneName != SessionTreeStore.MAIN_LANE && repository.findLane(sessionId, laneName)?.currentOperationId == null) continue
            val outcome = recoverSessionInternal(sessionId, laneName)
            if (laneName == SessionTreeStore.MAIN_LANE) mainOutcome = outcome
            if (outcome !is RecoveryOutcome.Clean) {
                val detail = when (outcome) {
                    is RecoveryOutcome.Suspended -> outcome.reason
                    is RecoveryOutcome.ToolInterrupted -> "Tool result unknown; verification guidance written"
                    RecoveryOutcome.WaitingApproval -> "There is a pending approval"
                    RecoveryOutcome.Clean -> null
                }
                val operationId = when (outcome) {
                    is RecoveryOutcome.Suspended -> outcome.operationId
                    is RecoveryOutcome.ToolInterrupted -> outcome.operationId
                    else -> null
                }
                eventBus.emit(
                    HarnessEvent.RecoveryApplied(
                        sessionId = sessionId,
                        timestamp = System.currentTimeMillis(),
                        operationId = operationId,
                        outcome = outcome::class.simpleName ?: "unknown",
                        detail = detail,
                    ),
                )
            }
        }
        return mainOutcome
    }

    private suspend fun recoverSessionInternal(sessionId: String, laneName: String): RecoveryOutcome {
        val operation = coordinator.active(sessionId, laneName) ?: return RecoveryOutcome.Clean
        val snapshot = runCatching {
            json.decodeFromString(OperationSnapshot.serializer(), operation.stateJson)
        }.getOrNull()
        if (operation.status == OperationStatus.WAITING_APPROVAL.id) {
            // 审批等待期间进程死亡：审批可能已在停机期间过期/丢失。
            // pendingNow 会先清扫过期请求；无可恢复审批时先补写终态 ToolResult 再终止操作，
            // 否则悬空 ToolCall 会被 DanglingToolCallPlanner 当成「已回答」而永久跳过。
            if (approvalRepository != null && approvalRepository.pendingNow(sessionId).isEmpty()) {
                val callId = operation.pendingEffectId ?: snapshot?.effectId
                if (callId != null) {
                    val notice = ToolRecoveryNotice(
                        "approval_expired",
                        "The approval expired or became invalid after a process restart; the Tool was not executed. Please verify the actual state and initiate it again.",
                    )
                    coordinator.toolSettled(
                        operationId = operation.id,
                        message = notice.result(UUID.randomUUID().toString(), System.currentTimeMillis(), callId),
                        round = snapshot?.round ?: 0,
                    )
                }
                coordinator.finish(sessionId, "aborted", details = "Pending approval expired or invalid", laneName = operation.laneName)
                return RecoveryOutcome.Suspended(operation.id, "Pending approval expired or invalid")
            }
            return RecoveryOutcome.WaitingApproval
        }
        if (snapshot == null) {
            coordinator.suspendOperation(operation.id, "Unable to decode persisted run state")
            return RecoveryOutcome.Suspended(operation.id, "Run state corrupted")
        }

        if (snapshot.phase == OperationPhase.TOOL_INTENT.id && operation.replayPolicy != ReplayPolicy.SAFE.id) {
            val toolCallId = snapshot.effectId ?: operation.pendingEffectId ?: "unknown"
            coordinator.toolSettled(
                operationId = operation.id,
                message = ToolRecoveryNotice.unknown().result(
                    id = UUID.randomUUID().toString(),
                    createdAt = System.currentTimeMillis(),
                    toolCallId = toolCallId,
                ),
                round = snapshot.round,
            )
            coordinator.suspendOperation(operation.id, "Tool result unknown; verify the actual state before continuing")
            return RecoveryOutcome.ToolInterrupted(operation.id, toolCallId)
        }

        val reason = when {
            snapshot.phase == OperationPhase.TOOL_INTENT.id -> "A safely replayable Tool was interrupted during execution"
            snapshot.phase == OperationPhase.PROVIDER_INTENT.id -> "Model request result was not persisted; whether it incurred charges is unknown"
            else -> "Run was interrupted outside a checkpoint"
        }
        coordinator.suspendOperation(operation.id, reason)
        return RecoveryOutcome.Suspended(operation.id, reason)
    }
}
