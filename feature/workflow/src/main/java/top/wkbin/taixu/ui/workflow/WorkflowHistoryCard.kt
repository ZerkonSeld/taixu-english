package top.wkbin.taixu.ui.workflow

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.wkbin.taixu.core.model.workflow.*
import top.wkbin.taixu.ui.components.*
@Composable
internal fun WorkflowHistoryCard(
    entry: WorkflowHistoryEntry,
    onRerun: (WorkflowHistoryEntry) -> Unit,
    onHistory: (WorkflowRuntimeState) -> Unit,
    onResume: (WorkflowRuntimeState, Set<String>) -> Unit,
) {
    val run = entry.state
    val plan = remember(run) { WorkflowRecovery.inspect(run) }
    var showResume by remember { mutableStateOf(false) }
    RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${run.definition.name} · ${workflowStatusLabel(run.status)} · ${SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(run.startedAt ?: 0))}",
                style = RuntimeTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (entry.triggerSource == "SCHEDULE") "Triggered by schedule" else "Manual trigger",
                style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            if (!plan.canResume && run.status in setOf(WorkflowRunStatus.FAILED, WorkflowRunStatus.CANCELLED)) {
                Text(plan.blockedReason.orEmpty(), style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            }
            RuntimeActionRow(modifier = Modifier.align(Alignment.End)) {
                if (plan.canResume) RuntimeOutlinedButton(onClick = { showResume = true }) {
                    Text("Resume", maxLines = 1)
                }
                RuntimeOutlinedButton(onClick = { onRerun(entry) }) { Text("Rerun", maxLines = 1) }
                RuntimeOutlinedButton(onClick = { onHistory(run) }) { RuntimeIcon(RuntimeIconName.List, Modifier.size(16.dp)) }
            }
        }
    }
    if (showResume) WorkflowResumeDialog(run, plan, onDismiss = { showResume = false }) { retry ->
        showResume = false
        onResume(run, retry)
    }
}

@Composable
private fun WorkflowResumeDialog(
    run: WorkflowRuntimeState,
    plan: WorkflowRecoveryPlan,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    var retries by remember(run) { mutableStateOf(emptySet<String>()) }
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Continue ${run.definition.name}") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reusing ${plan.cachedOutputs.size} saved results, running ${plan.pendingNodeIds.size} remaining nodes.")
                Text("Please review Workspace files, app state and produced artifacts first. Continuing reuses the original plan and completed approvals; pending approvals will be requested again.")
                Text("Workspace: ${run.context?.workspacePath.orEmpty()}", style = RuntimeTheme.typography.bodySmall)
                run.definition.nodes.filter { it.id in plan.pendingNodeIds }.forEach { node ->
                    if (node.id in plan.retryNodeIds) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${node.title}: failed or result uncertain. Enable once you confirm it is safe to retry.", Modifier.weight(1f), style = RuntimeTheme.typography.bodySmall)
                            RuntimeSwitch(checked = node.id in retries, onCheckedChange = { checked ->
                                retries = if (checked) retries + node.id else retries - node.id
                            })
                        }
                    } else Text("Pending: ${node.title}", style = RuntimeTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = { RuntimeTextButton(onClick = { onConfirm(retries) }, enabled = retries == plan.retryNodeIds) { Text("Continue") } },
    )
}
