package top.wkbin.taixu.ui.workflow

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import top.wkbin.taixu.core.model.workflow.NodeRunStatus
import top.wkbin.taixu.core.model.workflow.WorkflowRunStatus
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.theme.semanticColors

@Composable
internal fun statusColor(status: NodeRunStatus): Color = when (status) {
    NodeRunStatus.SUCCESS -> semanticColors().success
    NodeRunStatus.FAILED, NodeRunStatus.CANCELLED -> RuntimeTheme.colorScheme.error
    NodeRunStatus.RUNNING, NodeRunStatus.STREAMING, NodeRunStatus.WAITING_APPROVAL -> RuntimeTheme.colorScheme.primary
    NodeRunStatus.SKIPPED -> RuntimeTheme.colorScheme.tertiary
    else -> RuntimeTheme.colorScheme.outline
}

internal fun statusIcon(status: NodeRunStatus) = when (status) {
    NodeRunStatus.SUCCESS -> RuntimeIconName.Check
    NodeRunStatus.FAILED, NodeRunStatus.CANCELLED -> RuntimeIconName.Alert
    NodeRunStatus.RUNNING, NodeRunStatus.STREAMING -> RuntimeIconName.Play
    NodeRunStatus.WAITING_APPROVAL -> RuntimeIconName.Shield
    NodeRunStatus.SKIPPED -> RuntimeIconName.ArrowUp
    else -> RuntimeIconName.Hub
}

internal fun statusLabel(status: NodeRunStatus) = when (status) {
    NodeRunStatus.IDLE -> "Idle"
    NodeRunStatus.PENDING -> "Waiting"
    NodeRunStatus.RUNNING -> "Running"
    NodeRunStatus.STREAMING -> "Outputting"
    NodeRunStatus.WAITING_APPROVAL -> "Awaiting confirmation"
    NodeRunStatus.SUCCESS -> "Success"
    NodeRunStatus.FAILED -> "Failed"
    NodeRunStatus.SKIPPED -> "Skipped"
    NodeRunStatus.CANCELLED -> "Cancelled"
}

internal fun workflowStatusLabel(status: WorkflowRunStatus) = when (status) {
    WorkflowRunStatus.IDLE -> "Preparing to run"
    WorkflowRunStatus.RUNNING -> "Workflow running"
    WorkflowRunStatus.WAITING_APPROVAL -> "Waiting for manual confirmation"
    WorkflowRunStatus.SUCCESS -> "Workflow completed"
    WorkflowRunStatus.FAILED -> "Workflow failed"
    WorkflowRunStatus.CANCELLED -> "Workflow cancelled"
}
