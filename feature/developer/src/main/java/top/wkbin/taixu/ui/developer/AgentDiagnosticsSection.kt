package top.wkbin.taixu.ui.developer

import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.database.AgentApprovalAuditEntity
import top.wkbin.taixu.core.database.AgentApprovalAuditRepository
import top.wkbin.taixu.core.database.AgentMessageFeedbackEntity
import top.wkbin.taixu.core.database.HarnessSessionRepository
import top.wkbin.taixu.core.database.MessageFeedbackService
import top.wkbin.taixu.ui.components.IconTile
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.SectionHeader
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.developer.LocalizedText as Text
import top.wkbin.taixu.ui.components.RuntimeSwitch as Switch
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.RuntimeActionRow
/**
 * 智能体诊断区：本地调试日志 + 消息反馈只读视图。
 *
 * 反馈在聊天页写入（[top.wkbin.taixu.core.database.MessageFeedbackService.set]），
 * 这里补上读取面，开发者可按会话核对用户评价，不再只写不读。
 */
@Composable
internal fun AgentDiagnosticsSection(
    agentLoggingEnabled: Boolean,
    agentLogSize: Long,
    agentLogLocation: String,
    onToggleLogging: (Boolean) -> Unit,
    onViewLogs: () -> Unit,
    onCopyLogs: () -> Unit,
    onClearLogs: () -> Unit,
    diagnostics: SessionDiagnosticsViewModel? = previewOrNull { koinViewModel() },
) {
    SectionHeader("Agent Diagnostics", "Agent execution flow, tool calls and error details persisted locally")
    RuntimeCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(RuntimeIconName.Shield)
            Column(Modifier.weight(1f)) {
                Text("Agent local debug log", style = RuntimeTheme.typography.titleMedium)
                Text(
                    if (agentLoggingEnabled) "Enabled (file size: ${agentLogSize.toReadableSize()})" else "Disabled (no local log file written)",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                if (agentLogLocation.isNotBlank()) {
                    Text(
                        "Log file: $agentLogLocation",
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(checked = agentLoggingEnabled, onCheckedChange = onToggleLogging)
        }
        if (agentLoggingEnabled || agentLogSize > 0L) {
            Spacer(Modifier.height(12.dp))
            RuntimeActionRow() {
                OutlinedButton(onClick = onViewLogs, modifier = Modifier) {
                    Text("View log")
                }
                OutlinedButton(onClick = onCopyLogs, modifier = Modifier) {
                    Text("Copy all")
                }
                TextButton(onClick = onClearLogs) {
                    Text("Clear", color = RuntimeTheme.colorScheme.error)
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    UnattendedApprovalDiagnosticsCard(diagnostics)
    Spacer(Modifier.height(10.dp))
    BrowserControlDiagnosticsCard(diagnostics)
    Spacer(Modifier.height(10.dp))
    MessageFeedbackDiagnosticsCard(diagnostics)
    Spacer(Modifier.height(10.dp))
    ProcessExitDiagnosticsCard()
}

@Composable
private fun UnattendedApprovalDiagnosticsCard(diagnostics: SessionDiagnosticsViewModel?) {
    val groups by diagnostics?.unattendedGroups?.collectAsStateWithLifecycle()
        ?: previewStateOf<List<UnattendedAuditSessionGroup>>(emptyList())
    val formatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    RuntimeCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(RuntimeIconName.Shield)
            Column(Modifier.weight(1f)) {
                Text("Unattended · Approval bypass", style = RuntimeTheme.typography.titleMedium)
                Text(
                    "Allow decisions, failures and approval-exempt bypasses under schedules / delegations / workflows (up to 50)",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge("${groups.sumOf { it.entries.size }} bypasses")
        }
        if (groups.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("No unattended bypass records yet", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            return@RuntimeCard
        }
        groups.forEach { group ->
            Spacer(Modifier.height(14.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                group.sessionTitle,
                style = RuntimeTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            group.entries.forEach { entry ->
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge(unattendedInitiatorLabel(entry.initiatorKind), RuntimeTheme.colorScheme.tertiary)
                    StatusBadge(unattendedAuditKindLabel(entry.kind))
                    Text(
                        formatter.format(Date(entry.createdAt)),
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(entry.toolName)
                        entry.initiatorId?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                    },
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BrowserControlDiagnosticsCard(diagnostics: SessionDiagnosticsViewModel?) {
    val entries by diagnostics?.controlEntries?.collectAsStateWithLifecycle()
        ?: previewStateOf<List<AgentApprovalAuditEntity>>(emptyList())
    val formatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    RuntimeCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(RuntimeIconName.Globe)
            Column(Modifier.weight(1f)) {
                Text("Browser takeover handoff", style = RuntimeTheme.typography.titleMedium)
                Text(
                    "Co-browse close/resume and Bot help requests during human takeover (control_* · help_requested, up to 50)",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge("${entries.size} handoffs")
        }
        if (entries.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("No takeover records yet", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            return@RuntimeCard
        }
        entries.forEach { entry ->
            Spacer(Modifier.height(10.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(unattendedAuditKindLabel(entry.kind))
                Text(
                    formatter.format(Date(entry.createdAt)),
                    style = RuntimeTheme.typography.labelSmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append(entry.toolName)
                    entry.detail?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                },
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MessageFeedbackDiagnosticsCard(diagnostics: SessionDiagnosticsViewModel?) {
    val groups by diagnostics?.groups?.collectAsStateWithLifecycle()
        ?: previewStateOf<List<FeedbackSessionGroup>>(emptyList())
    val formatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    RuntimeCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(RuntimeIconName.Chat)
            Column(Modifier.weight(1f)) {
                Text("Message feedback", style = RuntimeTheme.typography.titleMedium)
                Text(
                    "User ratings of assistant messages, read-only (up to 50)",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge("${groups.sumOf { it.entries.size }} feedback")
        }
        if (groups.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("No feedback yet", style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            return@RuntimeCard
        }
        groups.forEach { group ->
            Spacer(Modifier.height(14.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                group.sessionTitle,
                style = RuntimeTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            group.entries.forEach { entry ->
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val positive = entry.rating == AgentMessageFeedbackEntity.RATING_UP
                    StatusBadge(
                        if (positive) "Helpful" else "Problem",
                        if (positive) RuntimeTheme.colorScheme.secondary else RuntimeTheme.colorScheme.error,
                    )
                    Text(
                        formatter.format(Date(entry.updatedAt)),
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                entry.note?.let { note ->
                    Spacer(Modifier.height(4.dp))
                    Text(note, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** 一个会话下的反馈条目，保留查询返回的倒序。 */
internal data class FeedbackSessionGroup(
    val sessionId: String,
    val sessionTitle: String,
    val entries: List<AgentMessageFeedbackEntity>,
)

/** 一个会话下的无人盯着审批旁路条目（倒序来自查询）。 */
internal data class UnattendedAuditSessionGroup(
    val sessionId: String,
    val sessionTitle: String,
    val entries: List<AgentApprovalAuditEntity>,
)

/**
 * 按会话聚合最近反馈：分组顺序取反馈首次出现顺序（即最近反馈所属会话在前）；
 * 会话已不存在时退回占位标题，不隐藏记录。
 */
internal fun groupFeedbackBySession(
    entries: List<AgentMessageFeedbackEntity>,
    sessionTitles: Map<String, String>,
): List<FeedbackSessionGroup> = entries.groupBy { it.sessionId }.map { (sessionId, items) ->
    FeedbackSessionGroup(
        sessionId = sessionId,
        sessionTitle = sessionTitles[sessionId]?.takeIf { it.isNotBlank() } ?: "Unknown session",
        entries = items,
    )
}

/** 同 [groupFeedbackBySession]：保查询倒序下的会话首次出现顺序。 */
internal fun groupUnattendedAuditsBySession(
    entries: List<AgentApprovalAuditEntity>,
    sessionTitles: Map<String, String>,
): List<UnattendedAuditSessionGroup> {
    val order = entries.map { it.sessionId }.distinct()
    val bySession = entries.groupBy { it.sessionId }
    return order.map { sessionId ->
        UnattendedAuditSessionGroup(
            sessionId = sessionId,
            sessionTitle = sessionTitles[sessionId]?.takeIf { it.isNotBlank() } ?: "Unknown session",
            entries = bySession.getValue(sessionId),
        )
    }
}

internal fun unattendedInitiatorLabel(kind: String): String = when (kind) {
    "schedule" -> "Schedule"
    "handoff" -> "Delegation"
    "workflow" -> "Workflow"
    else -> kind
}

internal fun unattendedAuditKindLabel(kind: String): String = when (kind) {
    AgentApprovalAuditEntity.KIND_GRANT_WRITTEN -> "Session grant"
    AgentApprovalAuditEntity.KIND_GRANT_EXEMPTED -> "Grant exemption"
    AgentApprovalAuditEntity.KIND_DEFERRED -> "Lane handoff"
    AgentApprovalAuditEntity.KIND_POLICY_DENIED -> "Policy denial"
    AgentApprovalAuditEntity.KIND_DECISION_FORWARDED -> "Allow decision"
    AgentApprovalAuditEntity.KIND_ACTION_FAILED -> "Execution failed"
    AgentApprovalAuditEntity.KIND_CONTROL_TAKEN -> "Human takeover"
    AgentApprovalAuditEntity.KIND_CONTROL_RELEASED -> "Human handback"
    AgentApprovalAuditEntity.KIND_HELP_REQUESTED -> "Bot help request"
    else -> kind
}

/** 开发者诊断数据源：最近反馈 / 无人盯着审批旁路 × 会话标题。 */
internal class SessionDiagnosticsViewModel(
    feedback: MessageFeedbackService,
    sessions: HarnessSessionRepository,
    approvalAudits: AgentApprovalAuditRepository,
) : ViewModel() {

    val groups: StateFlow<List<FeedbackSessionGroup>> = combine(
        feedback.observeRecent(),
        sessions.observeAll(),
    ) { entries, allSessions ->
        groupFeedbackBySession(entries, allSessions.associate { it.id to it.title })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val unattendedGroups: StateFlow<List<UnattendedAuditSessionGroup>> = combine(
        approvalAudits.observeUnattendedRecent(),
        sessions.observeAll(),
    ) { entries, allSessions ->
        groupUnattendedAuditsBySession(entries, allSessions.associate { it.id to it.title })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val controlEntries: StateFlow<List<AgentApprovalAuditEntity>> =
        approvalAudits.observeControlRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

private fun Long.toReadableSize(): String {
    if (this < 1024L) return "$this B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = this.toDouble()
    var index = -1
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index += 1 }
    return "%.1f %s".format(value, units[index])
}
