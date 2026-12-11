package top.wkbin.taixu.harness.plugins

import kotlinx.coroutines.flow.first
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotAssignment
import top.wkbin.taixu.core.model.bot.GroupChat

internal const val DIRECT_REPORT_ONLY = "You can only dispatch new Tasks to direct subordinates in this group; existing Tasks can only be continued or cancelled by the original dispatcher"

internal suspend fun assignmentInSessionGroup(sessionId: String, task: BotAssignment, bots: PersonaBotRepository): Boolean {
    val groupId = bots.observeGroupSessionRefs().first()[sessionId]?.groupId
    return groupId == null || groupId == task.groupId
}

/** A group-bound session must not silently fall back to another team. */
internal suspend fun resolveTeamGroup(caller: Bot, sessionId: String, requested: String?, groups: GroupChatRepository,
    bots: PersonaBotRepository): GroupChat? {
    val bound = bots.observeGroupSessionRefs().first()[sessionId]?.groupId
    if (bound != null && !requested.isNullOrBlank() && requested != bound) return null
    return resolveGroup(caller, bound ?: requested, groups)
}

internal suspend fun canManageAssignment(caller: Bot, task: BotAssignment, groups: GroupChatRepository): Boolean {
    val groupId = task.groupId ?: return caller.isMainBot
    if (groups.getMembers(groupId).none { it.id == caller.id }) return false
    return task.reportToBotId == caller.id || (task.reportToBotId == null && groups.getGroup(groupId)?.adminBotId == caller.id)
}

internal suspend fun canInspectAssignment(caller: Bot, task: BotAssignment, groups: GroupChatRepository): Boolean {
    val groupId = task.groupId ?: return caller.isMainBot
    return canManageAssignment(caller, task, groups) || groups.getTeam(groupId).canInspect(caller.id, task.botId)
}
