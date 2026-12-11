package top.wkbin.taixu.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.runtime.notice.NoticeInboxCenter
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun PhoneSystemIntegrationSection(
    noticeEnabled: Boolean,
    noticeGranted: Boolean,
    noticeStatus: String,
    silentAudioEnabled: Boolean,
    silentAudioStatus: String,
    onToggleNoticeInbox: (Boolean) -> Unit,
    onClearNoticeInbox: () -> Unit,
    onToggleSilentAudio: (Boolean) -> Unit,
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RuntimeSectionTitle("Notification Access & Silent Background Keep-alive")

        RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
            ToggleRow(
                icon = RuntimeIconName.Chat,
                title = "System Notification Inbox (Agent read-only)",
                subtitle = noticeStatus,
                checked = noticeEnabled,
                change = onToggleNoticeInbox,
            )
        }

        if (noticeEnabled) {
            RuntimeCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!noticeGranted) {
                        NoticeBanner(
                            text = "System \"Notification access\" has not been granted, so the Agent cannot receive external notifications yet. Please grant the permission in system Settings.",
                            isError = true,
                        )
                    } else {
                        Text(
                            "Recent notifications are available for read-only queries only while the device is unlocked; verification codes, OTPs, passwords and persistent foreground notifications are blocked locally and never enter the inbox.",
                            style = RuntimeTheme.typography.bodySmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                        RuntimeOutlinedButton(
                            onClick = {
                                if (!NoticeInboxCenter.openListenerSettings(context)) {
                                    Toast.makeText(context, "Unable to open system Settings directly; please enable TaiXu manually under system \"Notification access\"", Toast.LENGTH_LONG).show()
                                }
                            },
                        ) {
                            Text(if (noticeGranted) "Notification Access Settings" else "Enable Notification Access")
                        }
                        RuntimeOutlinedButton(onClick = onClearNoticeInbox) {
                            Text("Clear Cached Notifications")
                        }
                    }
                }
            }
        }

        RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
            ToggleRow(
                icon = RuntimeIconName.Battery,
                title = "Silent Background Keep-alive for Tasks",
                subtitle = silentAudioStatus,
                checked = silentAudioEnabled,
                change = onToggleSilentAudio,
            )
        }
    }
}
