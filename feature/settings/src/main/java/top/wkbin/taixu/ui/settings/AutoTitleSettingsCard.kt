package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.database.AiModelEntity
import top.wkbin.taixu.ui.components.RuntimeDropdownField
/**
 * 自动会话标题配置卡片：开关、自定义提示词（空白用内置默认）、指定模型档案
 * （空白 = 跟随会话绑定模型）。偏好读写由调用方代理到 AgentPreferences。
 */
@Composable
internal fun AutoTitleSettingsCard(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    prompt: String,
    onPromptChange: (String) -> Unit,
    modelId: String,
    onModelIdChange: (String) -> Unit,
    models: List<AiModelEntity>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        top.wkbin.taixu.ui.components.RuntimeSwitchPreference(
            title = "Auto-generate session title after each turn",
            summary = "Only applies to sessions still using a default title like \"New session\"; tried once per session",
            checked = enabled, onCheckedChange = onEnabledChange,
            insideMargin = PaddingValues(horizontal = 0.dp, vertical = 16.dp),
        )

        if (enabled) {
            RuntimeFilledTextField(
                value = prompt,
                onValueChange = onPromptChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                placeholder = { Text("Custom title prompt (blank = built-in default)") },
                supportingText = { Text("The prompt must itself ask for title text only (result capped at 24 characters)") },
            )

            val options = remember(models) {
                listOf("" to "Follow session-bound model") + models.map { it.id to it.name }
            }
            val selectedIndex = options.indexOfFirst { it.first == modelId }.let { if (it < 0) 0 else it }
            RuntimeDropdownField(
                title = "Title generation model",
                items = options.map { it.second },
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { onModelIdChange(options[it].first) },
                summary = "Sessions without a bound model use the profile set here; if both are empty, title generation is skipped",
            )
        }
    }
}
