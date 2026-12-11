package top.wkbin.taixu.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.model.bot.*

@Entity(tableName = "group_governance", foreignKeys = [ForeignKey(entity = GroupChatEntity::class,
    parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE)])
data class GroupGovernanceEntity(@PrimaryKey val groupId: String, val payload: String)

@Entity(tableName = "group_proposals", primaryKeys = ["id", "version"],
    foreignKeys = [ForeignKey(entity = GroupChatEntity::class, parentColumns = ["id"],
        childColumns = ["groupId"], onDelete = ForeignKey.CASCADE)], indices = [Index("groupId")])
data class GroupProposalEntity(val id: String, val version: Int, val groupId: String, val payload: String)

@Dao
interface GroupGovernanceDao : GroupTeamDao {
    @Query("SELECT * FROM group_governance WHERE groupId = :groupId")
    suspend fun governanceRow(groupId: String): GroupGovernanceEntity?

    @Query("SELECT * FROM group_governance WHERE groupId = :groupId")
    fun observeGovernanceRow(groupId: String): Flow<GroupGovernanceEntity?>

    @Upsert suspend fun putGovernance(row: GroupGovernanceEntity)

    @Query("SELECT * FROM group_proposals WHERE id = :id ORDER BY version DESC LIMIT 1")
    suspend fun proposalRow(id: String): GroupProposalEntity?

    @Query("SELECT * FROM group_proposals WHERE groupId = :groupId ORDER BY id, version DESC")
    fun observeProposalRows(groupId: String): Flow<List<GroupProposalEntity>>

    @Upsert suspend fun putProposal(row: GroupProposalEntity)

    suspend fun governance(groupId: String): GroupGovernance {
        if (linkedTeamId(groupId) != null) return Json.decodeFromString<BotTeamDefinition>(requireNotNull(linkedDefinition(groupId))).governance
        return governanceRow(groupId)?.let {
        Json.decodeFromString<GroupGovernance>(it.payload)
    } ?: GroupGovernance()
    }

    suspend fun proposal(id: String): GroupProposal? = proposalRow(id)?.let { Json.decodeFromString<GroupProposal>(it.payload) }

    suspend fun governanceTeam(groupId: String): GroupTeam = effectiveTeam(groupId)

    @Transaction suspend fun saveGovernance(groupId: String, policy: GroupGovernance) {
        require(linkedTeamId(groupId) == null) { "Edit review rules in the team group" }
        policy.validate(governanceTeam(groupId))
        putGovernance(GroupGovernanceEntity(groupId, Json.encodeToString(policy)))
    }

    @Transaction suspend fun submitProposal(groupId: String, callerId: String, ruleId: String,
        proposalId: String, expectedVersion: Int, content: String, rootWorkId: String? = null): GroupProposal {
        val team = governanceTeam(groupId)
        val policy = governance(groupId).also { it.validate(team) }
        val rule = requireNotNull(policy.rules.find { it.id == ruleId }) { "Review rule does not exist" }
        require(callerId == rule.authorId) { "Only the designated drafting member can submit proposals" }
        require(content.isNotBlank() && content.length <= 32_000) { "Proposal must be 1 to 32000 characters" }
        val old = proposal(proposalId)
        require(old?.groupId == null || old.groupId == groupId) { "Proposal does not belong to this group" }
        require((old?.version ?: 0) == expectedVersion) { "Proposal version has changed, please reload" }
        require(old == null || old.rule == rule && old.teamGroupId == linkedTeamId(groupId) && old.teamVersion == linkedVersion(groupId)) { "Rules have changed, please create a new proposal" }
        require(old == null || old.decision in setOf(ProposalDecision.REJECTED, ProposalDecision.APPROVED)) { "Only rejected or approved proposals can be edited; the new version must be reviewed again" }
        val next = GroupProposal(proposalId, groupId, rule, expectedVersion + 1, content,
            if (expectedVersion >= rule.maxRevisions) ProposalDecision.ESCALATED else ProposalDecision.PENDING, teamGroupId = linkedTeamId(groupId), teamVersion = linkedVersion(groupId), rootWorkId = old?.rootWorkId ?: rootWorkId)
        require(next.version <= rule.maxRevisions + 1) { "Revision limit reached, please submit to the lead for a ruling" }
        putProposal(GroupProposalEntity(next.id, next.version, groupId, Json.encodeToString(next)))
        return next
    }

    @Transaction suspend fun decideProposal(groupId: String, callerId: String, id: String, version: Int,
        decision: ProposalDecision, reason: String): GroupProposal {
        val current = requireNotNull(proposal(id)) { "Proposal does not exist" }
        val team = governanceTeam(groupId)
        val policy = governance(groupId).also { it.validate(team) }
        require(current.groupId == groupId && current.version == version) { "Proposal does not belong to this group or its version has changed" }
        require(current.rule in policy.rules && current.teamGroupId == linkedTeamId(groupId) && current.teamVersion == linkedVersion(groupId)) { "Rules have changed, please resubmit the proposal" }
        require(callerId in team.memberIds && (callerId == current.rule.reviewerId ||
            (callerId == team.adminBotId && current.decision == ProposalDecision.ESCALATED))) { "Not authorized to review or rule on this proposal" }
        require(current.decision in setOf(ProposalDecision.PENDING, ProposalDecision.ESCALATED)) { "This version has already been ruled on and cannot be overridden" }
        require(current.decision != ProposalDecision.ESCALATED || callerId == team.adminBotId) { "Revision limit reached, the group lead must make a ruling" }
        require(decision in setOf(ProposalDecision.APPROVED, ProposalDecision.REJECTED, ProposalDecision.ESCALATED))
        require(reason.isNotBlank() && reason.length <= 4000) { "A review reason is required (max 4000 characters)" }
        val next = current.copy(decision = decision, reason = reason, decidedBy = callerId)
        putProposal(GroupProposalEntity(id, version, groupId, Json.encodeToString(next)))
        return next
    }
}

/** Admission and each execution claim recheck the precise approved version. */
internal suspend fun BotAssignmentDao.governanceAllows(task: BotAssignmentEntity): Boolean {
    val group = task.groupId ?: return true
    if (task.teamBinding != linkedBinding(group)) return false
    val policy = governance(group)
    val team = governanceTeam(group)
    if (runCatching { policy.validate(team) }.isFailure) return false
    val required = policy.executionRules(team, task.botId)
    if (task.proposalId == null) return required.isEmpty()
    val proposal = proposal(task.proposalId) ?: return false
    if (proposal.groupId != group || proposal.version != task.proposalVersion || proposal.rule !in policy.rules || proposal.teamGroupId != linkedTeamId(group) || proposal.teamVersion != linkedVersion(group)) return false
    if (required.isNotEmpty()) return required.all { it == proposal.rule } && proposal.decision == ProposalDecision.APPROVED
    return task.botId == proposal.rule.reviewerId && proposal.decision == ProposalDecision.PENDING
}
