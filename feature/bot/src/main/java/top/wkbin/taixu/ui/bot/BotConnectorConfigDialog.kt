package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSwitch
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground

@Composable
internal fun BotConnectorConfigDialog(
    status: BotConnectorLiveStatus,
    hasTargetBot: Boolean,
    oauthError: String? = null,
    onDismiss: () -> Unit,
    onOpenWebLogin: (String) -> Unit,
    onClearWebCookie: () -> Unit,
    onStartOAuth: (customMcpUrl: String) -> Unit,
    onSaveApiConnection: (token: String, customMcpUrl: String, onlyThisBot: Boolean) -> Unit,
    onDisconnect: () -> Unit,
) {
    val spec = status.spec
    var token by remember(spec.id) { mutableStateOf("") }
    var mcpUrl by remember(spec.id) { mutableStateOf(spec.defaultMcpUrl) }
    var onlyThisBot by remember(spec.id) { mutableStateOf(false) }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = spec.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (status.isConnected) StatusBadge("Connected")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = spec.summary,
                    style = RuntimeTheme.typography.labelMedium,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )

                // 方式一：网页账号登录授权
                if (spec.webLoginUrl != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleBackground(
                                RuntimeTheme.colorScheme.surfaceContainerLow,
                                cornerRadius = 12.dp,
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Web account authorization", style = RuntimeTheme.typography.titleSmall, maxLines = 1)
                            if (status.webLoggedIn) StatusBadge("Signed in on web")
                        }
                        Text(
                            text = "Sign in to your account in the built-in browser (QR code and two-step verification supported), and the Bot can share the sign-in session.",
                            style = RuntimeTheme.typography.labelSmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                        )
                        BotSheetActionButton(
                            text = if (status.webLoggedIn) "View or switch web account" else "Open built-in browser to sign in",
                            leadingIcon = RuntimeIconName.Globe,
                            primary = true,
                            onClick = {
                                onOpenWebLogin(spec.webLoginUrl)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (status.webLoggedIn) {
                            Text(
                                text = "Clear sign-in cookies for this site",
                                style = RuntimeTheme.typography.labelSmall,
                                color = RuntimeTheme.colorScheme.error,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .clickable {
                                        onClearWebCookie()
                                        onDismiss()
                                    }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                }

                // 方式二：MCP OAuth / API 令牌接入
                if (spec.secretEnvKey != null || spec.defaultMcpUrl.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleBackground(
                                RuntimeTheme.colorScheme.surfaceContainerLow,
                                cornerRadius = 12.dp,
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("MCP / API token access", style = RuntimeTheme.typography.titleSmall, maxLines = 1)
                            when {
                                status.oauthAuthorized -> StatusBadge("OAuth authorized")
                                status.secretConfigured || status.mcpEnabled -> StatusBadge("Token configured")
                            }
                        }
                        RuntimeFilledTextField(
                            value = mcpUrl,
                            onValueChange = { mcpUrl = it },
                            labelText = "Remote MCP URL (optional)",
                            placeholder = { Text("https://mcp.notion.com/mcp") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (mcpUrl.trim().startsWith("https://")) {
                            BotSheetActionButton(
                                text = "OAuth 2.0 one-tap authorization",
                                primary = false,
                                onClick = { onStartOAuth(mcpUrl) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!oauthError.isNullOrBlank()) {
                            Text(
                                text = oauthError,
                                style = RuntimeTheme.typography.labelSmall,
                                color = RuntimeTheme.colorScheme.error,
                            )
                        }
                        if (spec.secretEnvKey != null) {
                            RuntimeFilledTextField(
                                value = token,
                                onValueChange = { token = it },
                                labelText = spec.tokenLabel,
                                placeholder = {
                                    Text(
                                        if (status.secretConfigured) "Saved encrypted (enter a new value to overwrite)"
                                        else "Paste ${spec.secretEnvKey}…",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (hasTargetBot) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Private to current Bot only", style = RuntimeTheme.typography.bodySmall, maxLines = 1)
                                    RuntimeSwitch(checked = onlyThisBot, onCheckedChange = { onlyThisBot = it })
                                }
                            }
                        }
                        BotSheetActionButton(
                            text = "Save token and enable",
                            enabled = token.isNotBlank() || mcpUrl.isNotBlank(),
                            primary = spec.webLoginUrl == null,
                            onClick = {
                                onSaveApiConnection(token, mcpUrl, onlyThisBot)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (status.secretConfigured || status.mcpEnabled || status.oauthAuthorized) {
                    Text(
                        text = "Disconnect and clear API/OAuth credentials",
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.End)
                            .clickable {
                                onDisconnect()
                                onDismiss()
                            }
                            .padding(vertical = 2.dp),
                    )
                }
            }
        },
        confirmButton = {
            RuntimeTextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
