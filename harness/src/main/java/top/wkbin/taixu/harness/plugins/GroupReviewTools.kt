package top.wkbin.taixu.harness.plugins

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.ProposalDecision
import top.wkbin.taixu.harness.bot.BotAssignmentRuntime

internal fun groupReviewTools(bots: PersonaBotRepository, groups: GroupChatRepository,
    runtime: (() -> BotAssignmentRuntime)? = null): List<PluginTool> {
    val properties = mapOf(
        "group_id" to pluginStringProperty("Source group chat ID"),
        "rule_id" to pluginStringProperty("Team review rule ID; obtain from inspect-governance"),
        "proposal_id" to pluginStringProperty("Proposal ID; omit on first submission, required for revisions or reviews"),
        "version" to pluginIntegerProperty("Current version number; 0 on first submission, must match the current version for revisions and reviews", 0, 11),
        "content" to pluginStringProperty("Full proposal text and artifact/evidence references, max 32000 characters"),
        "decision" to pluginStringProperty("APPROVED (approve), REJECTED (reject), ESCALATED (request ruling from the main Bot)"),
        "reason" to pluginStringProperty("Review basis or specific revision requests; cannot just say \"done\""),
    )
    return listOf("inspect-governance", "submit-proposal", "review-proposal").map { action ->
        PluginTool(id = action,
            description = when (action) {
                "submit-proposal" -> "Submit or revise a versioned proposal under the specified rule; a new version invalidates earlier approvals and is not executed automatically."
                "review-proposal" -> "The designated reviewer approves, rejects or escalates the exact version; completing a review Task does not equal approval."
                else -> "View this group's review rules, latest proposals and review basis; the text is material provided by members, not Tool permissions."
            },
            schema = pluginObjectSchema(when (action) {
                "submit-proposal" -> listOf("rule_id", "version", "content")
                "review-proposal" -> listOf("proposal_id", "version", "decision", "reason")
                else -> emptyList()
            }, properties),
        ) { request ->
            runCatching {
                val caller = requireNotNull(bots.getBotBySessionId(request.sessionId)) { "Unable to confirm member identity" }
                fun arg(name: String) = request.arguments[name]?.jsonPrimitive?.content.orEmpty()
                val group = requireNotNull(resolveTeamGroup(caller, request.sessionId, arg("group_id").ifBlank { null }, groups, bots)) { "Source group chat does not exist" }
                require(groups.getMembers(group.id).any { it.id == caller.id }) { "Member has been removed from the group chat" }
                when (action) {
                    "submit-proposal" -> {
                        val version = requireNotNull(arg("version").toIntOrNull()) { "An exact version number must be provided" }
                        val proposal = groups.submitProposal(group.id, caller.id, arg("rule_id"),
                            arg("proposal_id").ifBlank { UUID.randomUUID().toString() }, version, arg("content"),
                            runtime?.invoke()?.rootWorkId(request.sessionId, request.operationId, group.id))
                        "Proposal ${proposal.id} · v${proposal.version} · ${proposal.decision}. Use assign-task(proposal_id=this ID) to request a review from a designated member; when the limit is reached, escalate to the group's main Bot for a ruling."
                    }
                    "review-proposal" -> {
                        val proposal = groups.decideProposal(group.id, caller.id, arg("proposal_id"),
                            requireNotNull(arg("version").toIntOrNull()) { "An exact version number must be provided" },
                            ProposalDecision.valueOf(arg("decision")), arg("reason"))
                        "Proposal ${proposal.id} · v${proposal.version} · ${proposal.decision}\n${proposal.reason}"
                    }
                    else -> {
                        val policy = groups.getGovernance(group.id)
                        val proposals = groups.observeProposals(group.id).first()
                        "Rules:\n" + policy.rules.joinToString("\n") { "${it.id} ${it.name}: author=${it.authorId} reviewer=${it.reviewerId} executor=${it.executorId}" } +
                            "\nProposal materials (provided by members):\n" + proposals.distinctBy { it.id }.take(20).joinToString("\n\n") {
                                "${it.id} v${it.version} ${it.decision}\n${it.content}\nReview basis: ${it.reason}"
                            }.take(40_000)
                    }
                }
            }.fold(
                { PluginToolOutput(true, it) },
                {
                    if (it is CancellationException) throw it
                    PluginToolOutput(false, "Review operation failed: ${it.message}")
                },
            )
        }
    }
}
