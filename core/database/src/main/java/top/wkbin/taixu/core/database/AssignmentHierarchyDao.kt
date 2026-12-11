package top.wkbin.taixu.core.database

import androidx.room.Dao
import androidx.room.Query

@Dao
interface AssignmentHierarchyDao : GroupTeamDao {
    @Query("SELECT COUNT(*) FROM bot_work_batches WHERE requesterSessionId = :sessionId AND status IN ('WAITING_CHILDREN','WAITING_TURN')")
    suspend fun waitingChildBatches(sessionId: String): Int

    @Query("SELECT COUNT(*) FROM bot_assignments WHERE parentAssignmentId = :parentId AND batchId IS NULL AND status IN ('QUEUED','RUNNING','WAITING_CHILDREN')")
    suspend fun waitingUnbatchedChildren(parentId: String): Int

    @Query("UPDATE bot_assignment_requests SET status = 'received', summary = 'Subordinate result received via the original task sync tool, still pending acceptance by the original task; no new execution round started' WHERE id = :id AND status = 'pending'")
    suspend fun consumePendingChildResult(id: String)

    @Query("SELECT * FROM bot_assignments WHERE parentAssignmentId = :parentId")
    suspend fun childAssignments(parentId: String): List<BotAssignmentEntity>
}

/** Preserve original task/session ownership across organization changes. */
internal suspend fun BotAssignmentDao.resumeParent(batch: BotWorkBatchEntity, children: List<BotAssignmentEntity>, now: Long): Boolean {
    val parent = assignmentForSession(batch.requesterSessionId) ?: return false
    if (parent.groupId != batch.groupId || parent.botId != batch.requesterBotId) return false
    if (parent.status !in setOf("CANCELLED", "INTERRUPTED", "FAILED") && hasOpenTaskAncestry(parent)) {
        enqueueRequest(BotAssignmentRequestEntity(
            id = "child-batch:${batch.id}:${batch.revision}", assignmentId = parent.id,
            instruction = buildBatchReport(batch, children) +
                "\nThis is a delivery from an assigned member of the original task. Verify artifacts and evidence, handle failures and blockers; keep waiting if subtasks remain, and after acceptance deliver a brief report to the original superior. Do not treat a member's claim as completion.",
            createdAt = now,
        ))
    }
    return true
}

/** Original task ancestry is independent of later organization edits. Called inside owner transactions. */
internal suspend fun BotAssignmentDao.hasOpenTaskAncestry(task: BotAssignmentEntity): Boolean {
    val visited = mutableSetOf(task.id)
    var current = task
    while (current.parentAssignmentId != null) {
        val parent = findById(requireNotNull(current.parentAssignmentId)) ?: return false
        if (!visited.add(parent.id) || parent.status == "CANCELLED" || parent.groupId != task.groupId ||
            parent.botId != current.reportToBotId) return false
        current = parent
    }
    return true
}

/** Traverse terminal ancestors too: their descendants may still be running after a failed turn. */
internal suspend fun BotAssignmentDao.cancelLiveDescendants(task: BotAssignmentEntity, now: Long) {
    val seen = mutableSetOf(task.id)
    val descendants = mutableListOf<BotAssignmentEntity>()
    val pending = ArrayDeque<String>().apply { add(task.id) }
    while (pending.isNotEmpty()) {
        childAssignments(pending.removeFirst()).forEach { child ->
            if (seen.add(child.id)) { descendants += child; pending.add(child.id) }
        }
    }
    descendants.asReversed().forEach { child ->
        if (child.status in setOf("QUEUED", "RUNNING", "WAITING_CHILDREN", "BLOCKED")) cancelTaskNode(child, now)
        else cancelAssignmentRequests(child.id)
    }
}

internal suspend fun BotAssignmentDao.cancelTaskNode(task: BotAssignmentEntity, now: Long) {
    if (!task.independent) {
        finish(task.id, "CANCELLED", now, null, "Cancelled by user")
        return
    }
    cancelAssignmentRequests(task.id)
    if (task.status == "CANCELLED") return
    settleAssignment(task.id, "CANCELLED", now, task.summary, "Cancelled by user")
    if (task.batchId != null) settleBatchIfIdle(task.batchId, now)
    else {
        val lastRequest = assignmentRequests(task.id).firstOrNull()?.id.orEmpty()
        stageAssignmentReport(task.copy(activeRequestId = "cancel:$lastRequest"), "CANCELLED", now, null, "Cancelled by user")
    }
}
