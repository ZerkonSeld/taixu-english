package top.wkbin.taixu.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.model.McpConnectionState
import top.wkbin.taixu.core.model.McpServerConfig
import top.wkbin.taixu.ui.components.RuntimePreview

/** No ViewModels, services, credentials, or connection probes are created by these fixtures. */
@Preview(name = "Service Status · Light", widthDp = 360, heightDp = 900, locale = "zh")
@Preview(name = "Service Status · Dark Large Font", widthDp = 360, heightDp = 900, fontScale = 1.3f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh")
@Composable
private fun PreferenceStatePreview() {
    RuntimePreview {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            McpServerItemCard(
                server = McpServerConfig(id = "online", name = "Workspace File & Project Analysis Service",
                    description = "Provides file query and analysis for the current Workspace", isEnabled = true),
                connectionState = McpConnectionState.ONLINE, error = null, togglePending = false,
                requiredComponentName = null, toolCount = 12, authLabel = "Authorized", authOk = true,
                onToggle = {}, onClickDetail = {})
            McpServerItemCard(
                server = McpServerConfig(id = "blocked", name = "Tool service awaiting install", isEnabled = false),
                connectionState = McpConnectionState.UNKNOWN, error = null, togglePending = false,
                requiredComponentName = "Sample Component", toolCount = null, authLabel = null, authOk = false,
                onToggle = {}, onClickDetail = {})
            McpServerItemCard(
                server = McpServerConfig(id = "offline", name = "Offline external service", isEnabled = true),
                connectionState = McpConnectionState.OFFLINE, error = "Unable to connect right now; check the service config in details.",
                togglePending = false, requiredComponentName = null, toolCount = 0,
                authLabel = "Not authorized", authOk = false, onToggle = {}, onClickDetail = {})
            EditorToggleRow("Auto-adapt to Model Capabilities", "Show relevant options based on the current model's capabilities", true, onCheckedChange = {})
        }
    }
}
