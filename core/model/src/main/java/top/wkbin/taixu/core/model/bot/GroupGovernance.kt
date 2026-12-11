package top.wkbin.taixu.core.model.bot

import kotlinx.serialization.Serializable

/** Reporting lines and review authority are deliberately independent. */
@Serializable
data class GroupReviewRule(
    val id: String,
    val name: String,
    val authorId: String,
    val reviewerId: String,
    val executorId: String,
    val maxRevisions: Int = 3,
)

@Serializable
data class GroupGovernance(val rules: List<GroupReviewRule> = emptyList()) {
    fun validate(team: GroupTeam) {
        require(rules.size <= 20 && rules.map { it.id }.distinct().size == rules.size) { "Review rules are duplicated or exceed 20" }
        require(team.memberIds.all { executionRules(team, it).size <= 1 }) { "An execution team cannot be covered by multiple rules" }
        require(rules.all { executionRules(team, it.authorId).isEmpty() && executionRules(team, it.reviewerId).isEmpty() }) { "Drafting or reviewing members cannot be in the controlled execution team" }
        rules.forEach {
            require(it.id.isNotBlank() && it.name.isNotBlank()) { "Please enter a rule name" }
            require(setOf(it.authorId, it.reviewerId, it.executorId).size == 3) { "Drafting, reviewing and execution must be handled by different members" }
            require(listOf(it.authorId, it.reviewerId, it.executorId).all { id -> id in team.memberIds }) { "Rule members must be in this group" }
            require(it.maxRevisions in 1..10) { "Revision limit must be 1 to 10 rounds" }
        }
    }

    fun canRoute(caller: String, target: String): Boolean = rules.any {
        (caller == it.authorId && target == it.reviewerId) ||
            (caller in setOf(it.authorId, it.reviewerId) && target == it.executorId)
    }

    fun executionRules(team: GroupTeam, botId: String): List<GroupReviewRule> =
        rules.filter { team.canInspect(it.executorId, botId) }
}

@Serializable
enum class ProposalDecision { PENDING, APPROVED, REJECTED, ESCALATED }

@Serializable
data class GroupProposal(
    val id: String,
    val groupId: String,
    val rule: GroupReviewRule,
    val version: Int,
    val content: String,
    val decision: ProposalDecision = ProposalDecision.PENDING,
    val reason: String = "",
    val decidedBy: String? = null,
    val teamGroupId: String? = null,
    val teamVersion: Int? = null,
    val rootWorkId: String? = null,
)
