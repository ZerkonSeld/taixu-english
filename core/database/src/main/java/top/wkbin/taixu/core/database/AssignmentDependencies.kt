package top.wkbin.taixu.core.database

import kotlinx.serialization.json.Json

internal const val DEPENDENCY_BLOCK_REASON = "Prerequisite task not finished, or plan version/review not approved; verify dependencies, review rules and the approved version, then continue the original task."

/** Snapshot checks belong to the same transaction as admission/claim, not just the model-facing tool. */
internal suspend fun BotAssignmentDao.hasCompletedDependencies(task: BotAssignmentEntity): Boolean {
    if (!governanceAllows(task)) return false
    val ids = runCatching { Json.decodeFromString<List<String>>(task.dependsOnJson) }.getOrElse { return false }
    return ids.all { id ->
        id != task.id && findById(id)?.let { it.groupId == task.groupId && it.status == "COMPLETED" } == true
    }
}
