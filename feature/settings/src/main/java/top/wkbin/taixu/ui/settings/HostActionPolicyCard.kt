package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import top.wkbin.taixu.ui.miuix.FilterChip
import top.wkbin.taixu.ui.miuix.FilterChipDefaults
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.browser.ActionPolicyDocument
import top.wkbin.taixu.core.browser.HostActionPolicy
import top.wkbin.taixu.core.browser.HostActionPolicyPresets
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.settings.LocalizedText as Text

/**
 * CEL-lite 主机动作策略编辑：deny→allow，失败封闭；保存即时生效并写入 DataStore。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HostActionPolicyCard(viewModel: SettingsViewModel?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stored by viewModel?.hostActionPolicyJson?.collectAsStateWithLifecycle()
        ?: previewStateOf(HostActionPolicy.encodePretty(ActionPolicyDocument.DEFAULT))
    var draft by remember(stored) { mutableStateOf(stored) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "Host action policy (CEL-lite)",
            style = RuntimeTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = RuntimeTheme.colorScheme.primary,
        )
        Text(
            "Bot browser tools evaluate deny→allow after human takeover; cloud metadata is always hard-denied. Takes effect immediately on save, no restart needed.",
            style = RuntimeTheme.typography.bodySmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
    }
    RuntimeCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Fields: tool.name / page.url / page.host / initiator.kind / intent;" +
                    "Operators: == != && || ! contains matches. Example deny: contains(page.host, 'evil')",
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Common presets (fills the draft, still need to tap Save)",
                style = RuntimeTheme.typography.labelMedium,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HostActionPolicyPresets.ALL.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            draft = HostActionPolicy.encodePretty(preset.document)
                            error = null
                        },
                        label = { Text(preset.title) },
                        colors = FilterChipDefaults.filterChipColors(),
                    )
                }
            }
            RuntimeFilledTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    error = null
                },
                labelText = resolveLegacyString("Policy JSON"),
                minLines = 3,
                maxLines = 10,
                textStyle = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                isError = error != null,
                supportingText = {
                    Text(
                        error ?: "Factory default deny:[] + allow:[\"true\"]; allow must not be empty",
                        style = RuntimeTheme.typography.bodySmall,
                        color = if (error != null) {
                            RuntimeTheme.colorScheme.error
                        } else {
                            RuntimeTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            top.wkbin.taixu.ui.components.RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val result = HostActionPolicy.validateAndParse(draft)
                        if (result.isSuccess) {
                            error = null
                            Toast.makeText(context, "Policy syntax is valid", Toast.LENGTH_SHORT).show()
                        } else {
                            error = result.exceptionOrNull()?.message ?: "Validation failed"
                        }
                    },
                    enabled = !saving,
                ) { Text("Validate") }
                OutlinedButton(
                    onClick = {
                        viewModel?.resetHostActionPolicy()
                        error = null
                        Toast.makeText(context, "Restored factory defaults", Toast.LENGTH_SHORT).show()
                    },
                    enabled = viewModel != null && !saving,
                ) { Text("Default") }
                Button(
                    onClick = {
                        val vm = viewModel ?: return@Button
                        saving = true
                        scope.launch {
                            val result = vm.saveHostActionPolicy(draft)
                            saving = false
                            if (result.isSuccess) {
                                error = null
                                Toast.makeText(context, "Policy saved and in effect", Toast.LENGTH_SHORT).show()
                            } else {
                                error = result.exceptionOrNull()?.message ?: "Save failed"
                            }
                        }
                    },
                    enabled = viewModel != null && !saving,
                ) { Text(if (saving) "…" else "Save") }
            }
        }
    }
}
