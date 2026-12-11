package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.datastore.AgentPreferences
import top.wkbin.taixu.harness.text.HashlineEditStats
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import top.wkbin.taixu.ui.components.RuntimeActionRow
/**
 * Hashline 编辑闸门与累计观测计数（自 [AgentSettingsScreen] 抽出）。
 * 偏好经 [AgentPreferences] 直连；计数来自 [HashlineEditStats]（DataStore 跨启动保留）。
 * 不自动改默认；观测启发式仅软提示（关 / 临时开 legacy）。
 */
internal fun LazyListScope.hashlineSettingsItems(agentPrefs: AgentPreferences) {
    item { AgentBlockTitle("Hashline editing") }
    item {
        val scope = rememberCoroutineScope()
        val readAnchors by agentPrefs.hashlineReadAnchorsDefault.collectAsStateWithLifecycle(initialValue = true)
        val opsEnabled by agentPrefs.hashlineEditOpsEnabled.collectAsStateWithLifecycle(initialValue = true)
        val legacyEnabled by agentPrefs.hashlineLegacyEditEnabled.collectAsStateWithLifecycle(initialValue = false)
        PreferenceSegments {
            row {
                AgentToggleRow(
                    icon = RuntimeIconName.Code,
                    title = "read attaches line anchors by default",
                    subtitle = "When off, read no longer outputs the n:h| prefix by default; the tool parameter can still pass anchors=true explicitly",
                    checked = readAnchors,
                    onCheckedChange = { scope.launch { agentPrefs.setHashlineReadAnchorsDefault(it) } },
                )
            }
            row {
                AgentToggleRow(
                    icon = RuntimeIconName.Edit,
                    title = "Allow Hashline ops editing",
                    subtitle = "When off, edit rejects ops and only oldText/newText can be used",
                    checked = opsEnabled,
                    onCheckedChange = { scope.launch { agentPrefs.setHashlineEditOpsEnabled(it) } },
                )
            }
            row {
                AgentToggleRow(
                    icon = RuntimeIconName.History,
                    title = "Allow legacy oldText editing",
                    subtitle = "Off by default; oldText/newText is only accepted when enabled (for weaker models)",
                    checked = legacyEnabled,
                    onCheckedChange = { scope.launch { agentPrefs.setHashlineLegacyEditEnabled(it) } },
                )
            }
            row {
                HashlineStatsRow(
                    legacyEnabled = legacyEnabled,
                    onDisableLegacy = { scope.launch { agentPrefs.setHashlineLegacyEditEnabled(false) } },
                    onEnableLegacy = { scope.launch { agentPrefs.setHashlineLegacyEditEnabled(true) } },
                )
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun HashlineStatsRow(
    legacyEnabled: Boolean,
    onDisableLegacy: () -> Unit,
    onEnableLegacy: () -> Unit,
) {
    var tick by remember { mutableIntStateOf(0) }
    val stats = remember(tick) { HashlineEditStats.snapshot() }
    val suggestDisableLegacy = remember(tick, legacyEnabled) {
        legacyEnabled && HashlineEditStats.shouldSuggestDisableLegacy()
    }
    val suggestEnableLegacy = remember(tick, legacyEnabled) {
        !legacyEnabled && HashlineEditStats.shouldSuggestEnableLegacy()
    }
    val opsOk = stats["ops_success"] ?: 0
    val opsStale = stats["ops_stale"] ?: 0
    val opsFail = stats["ops_other_failure"] ?: 0
    val legacyOk = stats["legacy_success"] ?: 0
    val legacyFail = stats["legacy_failure"] ?: 0
    val legacyRejected = stats["legacy_disabled"] ?: 0
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Cumulative edit counts (kept across launches)", style = RuntimeTheme.typography.titleSmall)
        Text(
            "ops ok $opsOk · stale anchors $opsStale · other failures $opsFail\n" +
                "legacy ok $legacyOk · legacy failed $legacyFail · legacy rejected $legacyRejected",
            style = RuntimeTheme.typography.bodySmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
        if (suggestDisableLegacy) {
            Text(
                "Observation tip: ops are fairly stable and legacy still fails; consider turning off \"Allow legacy oldText editing\"",
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.tertiary,
            )
            TextButton(onClick = onDisableLegacy) {
                Text("Turn off legacy editing")
            }
        }
        if (suggestEnableLegacy) {
            Text(
                "Observation tip: the model still submits many rejected oldText edits and ops are not clearly working yet; consider temporarily enabling \"Allow legacy oldText editing\"",
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.tertiary,
            )
            TextButton(onClick = onEnableLegacy) {
                Text("Temporarily enable legacy editing")
            }
        }
        RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = {
                HashlineEditStats.flush()
                tick++
            }) { Text("Refresh") }
            TextButton(onClick = { HashlineEditStats.reset(); tick++ }) {
                Text("Reset", color = RuntimeTheme.colorScheme.error)
            }
        }
    }
}
