package top.wkbin.taixu.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

internal const val BATCH_OPERATION_STALE_MS = 2L * 60 * 60 * 1000

@Entity(
    tableName = "bot_work_batches",
    foreignKeys = [
        ForeignKey(
            entity = GroupChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = BotEntity::class,
            parentColumns = ["id"],
            childColumns = ["requesterBotId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["groupId", "createdAt"]),
        Index(value = ["status", "updatedAt"]),
        Index(value = ["requesterBotId"]),
    ],
)
data class BotWorkBatchEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val requesterBotId: String,
    val requesterSessionId: String,
    val originOperationId: String?,
    @ColumnInfo(defaultValue = "0") val revision: Int = 0,
    val reportRevision: Int? = null,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val settledAt: Long? = null,
)

private const val REPORT_SUMMARY_MAX = 2_000
private const val REPORT_ERROR_MAX = 1_000
private const val REPORT_TOTAL_MAX = 12_000

internal fun buildBatchReport(batch: BotWorkBatchEntity, tasks: List<BotAssignmentEntity>): String {
    val body = buildString {
        appendLine("[Team work report] ${tasks.size} tasks finished (work ${batch.id.take(8)})")
        tasks.forEach { task ->
            appendLine()
            appendLine("${statusMark(task.status)} ${task.botName} \"${task.title}\" (task ${task.id})")
            val summary = task.summary?.trim().orEmpty().take(REPORT_SUMMARY_MAX)
            val error = task.error?.trim().orEmpty().take(REPORT_ERROR_MAX)
            when (task.status) {
                "COMPLETED" -> appendLine(summary.ifBlank { "(No result summary)" })
                "CANCELLED" -> appendLine("Cancelled" + error.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty())
                else -> {
                    appendLine(assignmentStatusLabel(task.status) + error.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty())
                    if (summary.isNotBlank()) appendLine(summary)
                }
            }
        }
        appendLine()
        append("Above are all results of the same batch. Check the artifacts; if a result is unknown, verify read-only first and do not re-run; use continue-assignment to continue the original task if more is needed.")
    }
    if (body.length <= REPORT_TOTAL_MAX) return body
    val suffix = "\n… (summary truncated; see inspect-assignment for full results)"
    return body.take(REPORT_TOTAL_MAX - suffix.length).trimEnd() + suffix
}

private fun assignmentStatusLabel(status: String): String = when (status) {
    "COMPLETED" -> "Completed"
    "FAILED" -> "Execution incomplete"
    "BLOCKED" -> "Blocked"
    "INTERRUPTED" -> "Execution result needs review"
    "CANCELLED" -> "Cancelled"
    "QUEUED" -> "Queued"
    "RUNNING" -> "Running"
    else -> "Incomplete"
}

private fun statusMark(status: String): String = when (status) {
    "COMPLETED" -> "✅"
    "CANCELLED" -> "⏹"
    else -> "⚠️"
}
