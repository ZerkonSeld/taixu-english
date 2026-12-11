package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.model.bot.*
import top.wkbin.taixu.ui.components.*

@Composable
internal fun TeamReferenceDialog(groups: List<BotMemberGroup>, members: List<Bot>, currentId: String?, onDismiss: () -> Unit,
    onSelect: suspend (String) -> Unit) {
    var selected by remember { mutableStateOf(currentId) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val available = groups.filter { it.publishedSnapshot != null }
    RuntimeAlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text("Use team group") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Group chats reference a published team version. Drafts and new releases do not change this group automatically; switching is unavailable while tasks are unfinished.", style = RuntimeTheme.typography.bodySmall)
            if (available.isEmpty()) Text("Save and publish in the team group first, or import a team template from the marketplace.")
            available.forEach { group ->
                RuntimeCard(modifier = Modifier.fillMaxWidth(), onClick = { if (!saving) selected = group.id }) {
                    Text((if (selected == group.id) "✓ " else "") + group.name, style = RuntimeTheme.typography.titleSmall)
                    Text("v${group.publishedVersion} · ${group.publishedSnapshot?.memberIds?.size ?: 0} members")
                }
            }
            available.firstOrNull { it.id == selected }?.let { group ->
                group.publishedSnapshot?.let { TeamArchitectureGraph(it.definition.team(it.memberIds), it.definition.governance, members) }
            }
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error) }
        }
    }, confirmButton = { RuntimeTextButton(enabled = !saving && available.any { it.id == selected }, onClick = {
        saving = true
        scope.launch {
            try { onSelect(requireNotNull(selected)); onDismiss() } catch (failure: Exception) { error = failure.message }
            finally { saving = false }
        }
    }) { Text(if (saving) "Referencing…" else "Reference team") } },
        dismissButton = { RuntimeTextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun TeamGraphDialog(team: GroupTeam, governance: GroupGovernance, members: List<Bot>, onDismiss: () -> Unit,
    tasks: List<BotAssignment> = emptyList(), proposals: List<GroupProposal> = emptyList(), group: GroupChat? = null, messages: List<GroupMessage> = emptyList()) {
    val runtime = remember(group, team, governance, tasks, proposals, messages) { group?.let { buildTeamRuntime(it, team, governance, tasks, proposals, messages) } }
    TeamArchitecturePage(team, governance, members, onDismiss = onDismiss, runtime = runtime)
}

@Composable
internal fun ProposalRecordsDialog(proposals: List<GroupProposal>, onDismiss: () -> Unit) {
    RuntimeAlertDialog(onDismissRequest = onDismiss, title = { Text("Proposal review records for this group") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (proposals.isEmpty()) Text("No proposal records yet. Rules come from the team group; each group's proposals and review results are stored separately.")
            proposals.take(40).forEach { proposal -> RuntimeCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("${proposal.rule.name} · v${proposal.version} · ${proposal.decision}", style = RuntimeTheme.typography.titleSmall)
                    Text(proposal.reason.ifBlank { proposal.content.take(1000) }, style = RuntimeTheme.typography.bodySmall)
                }
            } }
        }
    }, confirmButton = { RuntimeTextButton(onClick = onDismiss) { Text("Close") } })
}
