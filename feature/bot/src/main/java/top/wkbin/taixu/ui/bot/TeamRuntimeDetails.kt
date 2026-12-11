package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.model.bot.*
import top.wkbin.taixu.ui.components.*

@Composable
internal fun TeamRuntimeDetails(runtime: TeamGraphRuntime, members: List<Bot>, memberId: String?,
    proposalIds: List<String>?, onDismiss: () -> Unit) {
    val name = members.firstOrNull { it.id == memberId }?.name ?: "Proposal flow"
    val tasks = runtime.tasks.filter { task -> if (memberId != null) task.botId == memberId else task.proposalId in proposalIds.orEmpty() }
    val proposals = runtime.proposals.filter { if (proposalIds != null) it.id in proposalIds else memberId in listOf(it.rule.authorId, it.rule.reviewerId, it.rule.executorId, it.decidedBy) || it.decision == ProposalDecision.ESCALATED && memberId == runtime.group.adminBotId }
    RuntimeAlertDialog(onDismissRequest = onDismiss, title = { Text(name) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${runtime.group.name} · Team v${runtime.group.teamVersion ?: 0}", style = RuntimeTheme.typography.bodySmall)
            memberId?.let { Text(runtime.nodes[it]?.label.orEmpty()) }
            if (tasks.isEmpty() && proposals.isEmpty()) Text("No tasks or proposals yet.")
            tasks.sortedByDescending { it.createdAt }.take(20).forEach { task ->
                RuntimeCard(modifier = Modifier.fillMaxWidth()) {
                    Text("${task.title} · ${statusLabel(task.status)}", style = RuntimeTheme.typography.titleSmall)
                    Text(task.error ?: task.summary ?: task.task, style = RuntimeTheme.typography.bodySmall)
                    Text("Task ${task.id}" + (task.proposalVersion?.let { " · Proposal v$it" } ?: ""), style = RuntimeTheme.typography.labelSmall)
                }
            }
            proposals.forEach { proposal ->
                RuntimeCard(modifier = Modifier.fillMaxWidth()) {
                    Text("${proposal.rule.name} · v${proposal.version} · ${when (proposal.decision) { ProposalDecision.PENDING -> "Pending review"; ProposalDecision.APPROVED -> "Approved"; ProposalDecision.REJECTED -> "Vetoed"; ProposalDecision.ESCALATED -> "Awaiting lead ruling" }}", style = RuntimeTheme.typography.titleSmall)
                    Text(proposal.content, style = RuntimeTheme.typography.bodySmall)
                    if (proposal.reason.isNotBlank()) Text("Review basis: ${proposal.reason}", style = RuntimeTheme.typography.bodySmall)
                }
            }
        }
    }, confirmButton = { RuntimeTextButton(onClick = onDismiss) { Text("Close") } })
}
