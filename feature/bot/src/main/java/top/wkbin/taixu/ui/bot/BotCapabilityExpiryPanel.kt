package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import top.wkbin.taixu.ui.components.RuntimeFilterChip
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun BotCapabilityExpiryPanel(expiresAt: Long?, enabled: Boolean, onChange: (Long?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("MCP authorization validity", style = RuntimeTheme.typography.bodyMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RuntimeFilterChip(selected = expiresAt == null, onClick = { onChange(null) }, enabled = enabled,
                label = { Text("No limit") })
            listOf(15 to "15 minutes", 60 to "1 hour", 1440 to "24 hours").forEach { (minutes, label) ->
                RuntimeFilterChip(selected = false,
                    onClick = { onChange(System.currentTimeMillis() + minutes * 60_000L) }, enabled = enabled,
                    label = { Text(label) })
            }
        }
        val deadline = expiresAt?.let(::formatCapabilityDeadline)
        Text(deadline?.let { "Expires at $it; takes effect after saving. Tasks keep the time limit cap set at creation; resumed tasks keep their original limit." }
            ?: "After saving, the selected MCP tools may be used long-term. New delegated tasks are also constrained by the assigning member's and parent task's permissions.",
            style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun formatCapabilityDeadline(expiresAt: Long): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(expiresAt))
