package top.wkbin.taixu.harness.groupchat

import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.GroupGovernance

internal fun formatGovernance(policy: GroupGovernance, members: List<Bot>): String = buildString {
    val names = members.associate { it.id to it.name }
    appendLine("[Program-enforced team review]")
    policy.rules.forEach {
        appendLine("Rule ${it.id} \"${it.name}\": drafted by ${names[it.authorId]} → reviewed by ${names[it.reviewerId]} → executed by ${names[it.executorId]} and subordinates; at most ${it.maxRevisions} rounds, disputes are decided by the group lead.")
    }
    appendLine("First use inspect-governance to view the version and review basis. The drafter submits with submit-proposal(rule_id, version=0, content); revisions must pass proposal_id and the current version.")
    appendLine("When dispatching to the reviewer, pass proposal_id and require them to call review-proposal(proposal_id, version, decision, reason). A review Task being COMPLETED does not mean APPROVED.")
    appendLine("After rejection, the original drafter revises and resubmits for review; modifying an approved proposal invalidates the old approval. Only the exact APPROVED version can be dispatched to executing members; assign-task must pass proposal_id, inherited by subordinates.")
    appendLine("After the proposal bound to an old execution Task expires, do not use the new version to impersonate the original approval; after verifying existing side effects, create a new execution Task for the newly approved version.")
    appendLine("For each phase, the original owner in the dispatch receipt is authoritative; do not start another Task for the same phase. Group announcements for already-dispatched Tasks need not @ the executor again; repeated dispatch only returns the original Task; use continue-assignment for additional requirements.")
    appendLine("The execution owner should first check direct members: split by verifiable deliverables into non-conflicting work_item_id, write_paths and dependencies, then dispatch in parallel to suitable development/test members. Coordinate acceptance yourself; members report back to the original owner; when there is no work to split, do not force extra people in.")
    appendLine("In this group, ordinary messages, drafting and reviewing only allow reading and team coordination; code writes, Shell, Host, external MCP and general-purpose sub-Agents are only allowed for approved execution tasks and cannot be used as a fallback bypass in the lead session.")
}
