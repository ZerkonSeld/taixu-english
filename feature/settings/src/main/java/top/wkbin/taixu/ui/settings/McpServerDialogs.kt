package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.model.McpAuthMode
import top.wkbin.taixu.core.model.McpAuthState
import top.wkbin.taixu.core.model.McpServerConfig
import top.wkbin.taixu.core.model.McpToolInfo
import top.wkbin.taixu.core.model.McpToolPolicy
import top.wkbin.taixu.core.model.McpTransportType
import top.wkbin.taixu.ui.components.RuntimeSelectionSheet
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeFilledTonalButton as FilledTonalButton
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.miuix.RuntimeSpacing

/**
 * MCP 服务详情、命令预览、JSON 配置与工具探测弹窗
 */
@Composable
internal fun McpServerDetailDialog(
    server: McpServerConfig,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onTest: suspend () -> Result<List<McpToolInfo>>,
    onEdit: (() -> Unit)? = null,
    cachedTools: List<McpToolInfo> = emptyList(),
    toolPolicies: Map<String, McpToolPolicy> = emptyMap(),
    onSetToolEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onSetToolRisk: (String, String?) -> Unit = { _, _ -> },
    authState: McpAuthState = McpAuthState.Unsupported,
    onAuthorize: () -> Unit = {},
    onLogout: () -> Unit = {},
) {
    var testing by remember { mutableStateOf(false) }
    var discoveredTools by remember { mutableStateOf<List<McpToolInfo>?>(null) }
    var testError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val jsonConfig = remember(server) { server.toExportJsonConfig() }

    RuntimeSelectionSheet(
        title = server.name, subtitle = server.transportType.name, onDismissRequest = onDismiss,
        actions = if (onEdit != null || !server.isBuiltin) {
            {
                RuntimeActionRow(modifier = Modifier.fillMaxWidth(), spacing = RuntimeSpacing.dialogActionGap, scrollable = true) {
                    onEdit?.let { action -> OutlinedButton(onClick = action) { Text("Edit") } }
                    if (!server.isBuiltin) TextButton(onClick = onDelete) { Text("Delete service", color = RuntimeTheme.colorScheme.error) }
                }
            }
        } else {
            null
        },
    ) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (server.description.isNotBlank()) {
                    Text(
                        server.description,
                        style = RuntimeTheme.typography.bodyMedium,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // 启动命令 / URL 预览
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (server.transportType == McpTransportType.STDIO) "Start command" else "Service endpoint URL",
                        style = RuntimeTheme.typography.titleSmall,
                        color = RuntimeTheme.colorScheme.primary,
                    )
                    Surface(
                        shape = RuntimeTheme.shapes.small,
                        color = RuntimeTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val cmdText = if (server.transportType == McpTransportType.STDIO) {
                                "${server.command} ${server.args.joinToString(" ")}"
                            } else {
                                server.serverUrl
                            }
                            Text(
                                text = cmdText,
                                style = RuntimeTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = RuntimeTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("mcp_cmd", cmdText))
                                    Toast.makeText(context, "Command copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                RuntimeIcon(RuntimeIconName.Copy, Modifier.size(14.dp), RuntimeTheme.colorScheme.outline)
                            }
                        }
                    }
                }

                // JSON 配置代码块
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "MCP JSON config (Cursor / Claude format)",
                            style = RuntimeTheme.typography.titleSmall,
                            color = RuntimeTheme.colorScheme.primary,
                        )
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("mcp_json", jsonConfig))
                                Toast.makeText(context, "JSON config copied", Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text("Copy JSON", style = RuntimeTheme.typography.labelSmall)
                        }
                    }
                    Surface(
                        shape = RuntimeTheme.shapes.small,
                        color = RuntimeTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = jsonConfig,
                            style = RuntimeTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = RuntimeTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                // OAuth 身份与授权
                if (server.authMode == McpAuthMode.OAUTH) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Identity & authorization",
                            style = RuntimeTheme.typography.titleSmall,
                            color = RuntimeTheme.colorScheme.primary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val label = when (authState) {
                                McpAuthState.Unauthenticated -> "Not authorized"
                                McpAuthState.Authorizing -> "Authorizing…"
                                is McpAuthState.Authorized -> "Authorized"
                                is McpAuthState.Error -> "Authorization failed"
                                McpAuthState.Unsupported -> "Not supported"
                            }
                            Text(label, modifier = Modifier.weight(1f), style = RuntimeTheme.typography.bodySmall)
                            when (authState) {
                                McpAuthState.Unauthenticated, is McpAuthState.Error ->
                                    Button(onClick = onAuthorize, enabled = server.oauthClientId.isNotBlank()) { Text("Authorize") }
                                is McpAuthState.Authorized ->
                                    OutlinedButton(onClick = onLogout) { Text("Revoke authorization") }
                                McpAuthState.Authorizing ->
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp))
                                McpAuthState.Unsupported -> Unit
                            }
                        }
                    }
                }

                // 测试与工具探测区域
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "Sandbox connectivity & Tool probe",
                            style = RuntimeTheme.typography.titleSmall,
                            color = RuntimeTheme.colorScheme.primary,
                        )
                        FilledTonalButton(
                            onClick = {
                                if (!testing) {
                                    testing = true
                                    testError = null
                                    scope.launch {
                                        val res = onTest()
                                        testing = false
                                        res.onSuccess { tools ->
                                            discoveredTools = tools
                                            Toast.makeText(context, "Successfully detected ${tools.size} Tools", Toast.LENGTH_SHORT).show()
                                        }.onFailure { err ->
                                            testError = err.message ?: "Connection failed"
                                            Toast.makeText(context, "Connection failed: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                            shape = RuntimeTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            if (testing) {
                                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Probe Tools", style = RuntimeTheme.typography.labelLarge)
                        }
                    }

                    testError?.let {
                        Text(
                            "Probe failed: $it",
                            style = RuntimeTheme.typography.bodyMedium,
                            color = RuntimeTheme.colorScheme.error,
                        )
                    }

                    val tools = discoveredTools ?: cachedTools
                    if (tools.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Tools (${tools.size}) · toggles affect what the Model can see; risk overrides affect approval level (server annotations can only raise, never lower)",
                                style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = RuntimeTheme.colorScheme.primary,
                            )
                            tools.forEach { tool ->
                                McpToolPolicyRow(
                                    tool = tool,
                                    policy = toolPolicies[tool.name] ?: McpToolPolicy(),
                                    onEnabledChange = { onSetToolEnabled(tool.name, it) },
                                    onRiskChange = { onSetToolRisk(tool.name, it) },
                                )
                            }
                        }
                    } else if (discoveredTools != null) {
                        Text(
                            "The service is connected but returned no Tool definitions",
                            style = RuntimeTheme.typography.bodySmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
        }
    }
}
