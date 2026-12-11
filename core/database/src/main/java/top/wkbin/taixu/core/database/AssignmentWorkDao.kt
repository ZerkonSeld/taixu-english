package top.wkbin.taixu.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Insert
import androidx.room.OnConflictStrategy

/** Called inside admission's transaction; the first task owns the stage dispatch lease. */
@Dao
interface AssignmentWorkDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun recordDispatch(receipt: AssignmentDispatchReceipt)

    @Query("SELECT DISTINCT botId FROM assignment_dispatch_receipts WHERE groupId = :groupId AND (operationId = :operationId OR nativeTaskId = :nativeTaskId)")
    suspend fun dispatchedBots(groupId: String, operationId: String, nativeTaskId: String?): List<String>

    @Query("SELECT * FROM bot_assignments WHERE groupId = :groupId AND rootWorkId = :workId AND stageId = :stageId ORDER BY createdAt, id")
    suspend fun stageAssignments(groupId: String, workId: String, stageId: String): List<BotAssignmentEntity>

    suspend fun existingWorkTask(task: BotAssignmentEntity): String? {
        val work = task.rootWorkId ?: return null
        val stage = requireNotNull(task.stageId)
        val item = requireNotNull(task.workItemId)
        val rows = stageAssignments(requireNotNull(task.groupId), work, stage)
        val existing = rows.firstOrNull { it.workItemId == item }
        if (existing != null) {
            require(existing.teamBinding == task.teamBinding) { "The original work item belongs to another team version; verify the old task first" }
            require(existing.proposalId == task.proposalId && existing.proposalVersion == task.proposalVersion) { "The plan version bound to the original work item does not match" }
            require(existing.botId == task.botId) { "This work item was already assigned to ${existing.botName}; check the original task ${existing.id}" }
            return existing.id
        }
        require(rows.isEmpty() || rows.first().reportToBotId == task.reportToBotId) {
            "This stage is dispatched by ${rows.first().reportToBotId}; report to the original owner instead of opening a new work item"
        }
        return null
    }
}
