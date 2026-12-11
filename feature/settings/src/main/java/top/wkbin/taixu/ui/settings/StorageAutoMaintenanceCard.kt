package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.ui.components.RuntimeSwitchPreference
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

@Immutable
data class StorageAutoMaintenanceUiState(
    val enabled: Boolean = false,
    val onlyCharging: Boolean = true,
    val lastRunSummary: String = "",
)

/** 低打扰周期存储自动维护设置卡（默认关闭，仅处理零业务副作用残留）。 */
@Composable
internal fun StorageAutoMaintenanceCard(
    state: StorageAutoMaintenanceUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleOnlyCharging: (Boolean) -> Unit,
) = SettingsDetailCard(Modifier.fillMaxWidth()) {
    RuntimeSwitchPreference(
        title = "Daily auto maintenance (low disruption)",
        summary = "Background cleanup only removes dead-process PRoot leftovers, archived logs and browser screenshots older than 7 days, and expired trash batches; build and dependency caches are not deleted",
        checked = state.enabled,
        onCheckedChange = onToggleEnabled,
        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
    )
    if (state.enabled) {
        RuntimeSwitchPreference(
            title = "Only run while charging",
            summary = "Avoids background wakeups on low battery; backs off automatically if a terminal or task is active",
            checked = state.onlyCharging,
            onCheckedChange = onToggleOnlyCharging,
            insideMargin = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
        )
    }
    if (state.lastRunSummary.isNotBlank()) {
        Text(
            state.lastRunSummary,
            style = RuntimeTheme.typography.bodySmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
    }
}
