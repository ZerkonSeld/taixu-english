package top.wkbin.taixu.ui.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import top.wkbin.taixu.ui.miuix.AssistChip
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.feature.chat.R
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton
import top.wkbin.taixu.ui.components.RuntimeIconName

/** 系统分享快捷指令：对预填文本的一键包装动作。 */
enum class ShareQuickAction(@StringRes val labelRes: Int) {
    SUMMARIZE(R.string.chat_share_chip_summarize),
    TRANSLATE_ZH(R.string.chat_share_chip_translate),
    SAVE_TO_SANDBOX(R.string.chat_share_chip_save),
}

/** 分享快捷指令行的状态：null 表示隐藏；onAction/onDismiss 由 ViewModel 提供。 */
data class ShareQuickActionsState(
    val text: String,
    val onAction: (ShareQuickAction) -> Unit,
    val onDismiss: () -> Unit,
)

/** 把分享文本包装成对应指令的完整 prompt（--- 围栏隔离原文，避免与指令混淆）。 */
fun wrapSharePrompt(action: ShareQuickAction, text: String): String = when (action) {
    ShareQuickAction.SUMMARIZE ->
        "Please summarize the following shared content: first summarize the key points in three sentences, then list the key details and conclusions.\n\n---\n$text\n---"
    ShareQuickAction.TRANSLATE_ZH ->
        "Please translate the following content into Chinese: keep the original formatting, do not translate code, commands or proper nouns, and include the original term the first time a technical term appears.\n\n---\n$text\n---"
    ShareQuickAction.SAVE_TO_SANDBOX ->
        "Please save the following content as-is to the sandbox's /workspace/shared/ directory: name the file with a short English slug of the content's topic plus a .md suffix, create the directory first if it does not exist; after saving, report the full path and file size, and do not modify the content.\n\n---\n$text\n---"
}

/** 输入框上方的分享快捷指令行：预填后出现，点 chip 才发送。 */
@Composable
fun ShareQuickActionsRow(
    state: ShareQuickActionsState,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RuntimeTheme.shapes.small,
        color = RuntimeTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RuntimeIcon(
                name = RuntimeIconName.OpenInNew,
                modifier = Modifier.size(15.dp),
                tint = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.chat_share_received),
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(2.dp))
            ShareQuickAction.entries.forEach { action ->
                AssistChip(
                    onClick = { state.onAction(action) },
                    label = { Text(stringResource(action.labelRes), style = RuntimeTheme.typography.bodySmall) },
                )
            }
            RuntimeIconButton(
                onClick = state.onDismiss,
                modifier = Modifier.size(32.dp),
                contentDescription = stringResource(R.string.chat_close),
            ) {
                RuntimeIcon(
                    name = RuntimeIconName.Close,
                    modifier = Modifier.size(15.dp),
                    tint = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
