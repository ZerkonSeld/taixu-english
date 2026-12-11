package top.wkbin.taixu.core.database

internal fun childResultReceiptId(id: String, revision: Int, status: String) = "child-result:$id:$revision:$status"

/** Persist first: synchronous waiters acknowledge this receipt, later results resume the original task. */
internal suspend fun BotAssignmentDao.stageUnbatchedChildResult(child: BotAssignmentEntity, status: String, content: String, now: Long) {
    if (status == "QUEUED") return
    val parent = child.parentAssignmentId?.let { findById(it) } ?: return
    if (!parent.independent || parent.sessionId == null || parent.groupId != child.groupId || parent.botId != child.reportToBotId ||
        parent.status in setOf("CANCELLED", "INTERRUPTED", "FAILED") || !hasOpenTaskAncestry(parent) ||
        !deliveryMember(requireNotNull(parent.groupId), parent.botId)) return
    enqueueRequest(BotAssignmentRequestEntity(
        id = childResultReceiptId(child.id, child.revision, status), assignmentId = parent.id,
        instruction = content + "\nThis is a delivery from a direct subordinate of the original task. Verify it in the original session before delivering to your superior.", createdAt = now,
    ))
}
