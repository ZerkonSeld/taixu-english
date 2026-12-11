package top.wkbin.taixu.harness.bot

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import top.wkbin.taixu.core.database.repository.BotAssignmentRepository
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.ProposalDecision
import top.wkbin.taixu.harness.HarnessTool
import top.wkbin.taixu.harness.ToolCall

/** Runs even for approved/replayed calls. A team review is separate from tool approval. */
class GroupGovernanceGuard(private val groups: GroupChatRepository, private val bots: PersonaBotRepository,
    private val tasks: BotAssignmentRepository) {
    suspend fun blockReason(sessionId: String, call: ToolCall, workspace: String = ""): String? = try {
        verify(sessionId, call, workspace)
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (_: Exception) { "Cannot verify team review status; this Tool was not executed. Check the group chat and plan records first" }

    private suspend fun verify(sessionId: String, call: ToolCall, workspace: String): String? {
        BotPrivacyPolicy.checkToolAccess(sessionId, call, bots, workspace)?.let { return it }
        val task = tasks.assignmentForSession(sessionId)
        val groupId = task?.groupId ?: bots.observeGroupSessionRefs().first()[sessionId]?.groupId ?: return null
        val group = groups.getGroup(groupId)
        val binding = group?.teamGroupId?.let { "$it@${group.teamVersion}" }
        if (task != null && task.teamBinding != binding) return "Team version changed; old tasks cannot carry over the new version's permissions. Create a new task"
        val policy = groups.getGovernance(groupId)
        if (policy.rules.isEmpty()) return null
        val team = groups.getTeam(groupId)
        if (runCatching { policy.validate(team) }.isFailure) return "Review members or organization changed; fix the rules in the team group"
        val botId = task?.botId ?: bots.getBotBySessionId(sessionId)?.id
        if (botId !in team.memberIds) return "Executing member has left the group chat"
        if (call.tool in READ_ONLY) return null
        if (call.tool == HarnessTool.MCP && call.rawToolName == "use_capability") {
            val action = (call.args["action"] as? JsonPrimitive)?.content
            if (action in setOf("inspect", "list")) return null
            if (action == "call" && (call.args["server"] as? JsonPrimitive)?.content == "plugin.taixu.bot-management" &&
                (call.args["tool"] as? JsonPrimitive)?.content in TEAM_TOOLS) return null
        }
        if (task != null && task.status.name == "RUNNING") {
            val proposal = task.proposalId?.let { groups.getProposal(it) }
            if (proposal != null && proposal.groupId == groupId && proposal.version == task.proposalVersion &&
                proposal.teamGroupId == group?.teamGroupId && proposal.teamVersion == group?.teamVersion && proposal.rule in policy.rules && proposal.decision == ProposalDecision.APPROVED &&
                policy.executionRules(team, task.botId).singleOrNull() == proposal.rule) return null
        }
        return "Team review gate: only execution tasks with an exactly approved plan version may call this Tool. Complete drafting and review first, then dispatch execution with proposal_id."
    }

    companion object {
        private val READ_ONLY = setOf(HarnessTool.READ, HarnessTool.HISTORY_SEARCH, HarnessTool.HISTORY_READ,
            HarnessTool.PLAN, HarnessTool.SCRATCHPAD, HarnessTool.ASK_USER, HarnessTool.LOAD_RULE,
            HarnessTool.LOAD_SKILL, HarnessTool.COMPRESS)
        private val TEAM_TOOLS = setOf("list-bots", "list-assignments", "inspect-assignment", "assign-task",
            "continue-assignment", "cancel-assignment", "report-assignment", "list-models", "select-model",
            "inspect-governance", "submit-proposal", "review-proposal", "group-todo", "note-bot", "message-bot")
    }
}
