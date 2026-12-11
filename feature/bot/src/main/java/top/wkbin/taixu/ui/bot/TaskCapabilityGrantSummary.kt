package top.wkbin.taixu.ui.bot

import androidx.compose.runtime.Composable
import top.wkbin.taixu.core.model.bot.BotAssignment
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

/** 展示创建时的上限；实际准入继续核验最新成员配置和父任务。 */
@Composable
internal fun TaskCapabilityGrantSummary(task: BotAssignment, now: Long) {
    taskCapabilityGrantSummary(task, now)?.let { summary ->
        Text(summary, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun taskCapabilityGrantSummary(task: BotAssignment, now: Long): String? {
    val grant = task.capabilityGrant ?: return null
    if (!grant.matches(task)) return "MCP authorization record is abnormal; calls are restricted."
    val policy = grant.policy
    val services = policy.servers?.let { "${it.size} services" } ?: "All services"
    val deadline = policy.expiresAt?.let { "Expires ${formatCapabilityDeadline(it)}" } ?: "Creation record has no time limit"
    val state = when {
        policy.isExpired(now) -> "Time limit reached; MCP calls are restricted."
        !task.status.isActive -> "Task is not in an executing state; MCP calls are restricted."
        else -> "The latest member configuration and parent task state are also verified before execution."
    }
    return "MCP permission cap at creation\n$services, ${policy.tools.size} services have tool restrictions, $deadline.\n$state"
}
