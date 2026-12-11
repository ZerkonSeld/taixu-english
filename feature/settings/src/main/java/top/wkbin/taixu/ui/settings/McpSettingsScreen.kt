package top.wkbin.taixu.ui.settings
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.model.McpAuthState
import top.wkbin.taixu.core.model.McpConnectionState
import top.wkbin.taixu.core.model.McpServerConfig
import top.wkbin.taixu.feature.settings.R
import top.wkbin.taixu.harness.mcp.server.AgentMcpAccess
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimePullToRefresh
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.RuntimeTopBar
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeListScrollEffects
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.*
import top.wkbin.taixu.ui.settings.LocalizedText as Text
@Composable
fun McpSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
    catalogViewModel: McpCatalogViewModel? = previewOrNull { koinViewModel() },
    toolPolicyViewModel: McpToolPolicyViewModel? = previewOrNull { koinViewModel() },
) {
    val servers by viewModel?.mcpServers?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val toggleOverrides by viewModel?.mcpToggleOverrides?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val connectionStates by viewModel?.mcpConnectionStates?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val mcpAuthStates by viewModel?.mcpAuthStates?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val mcpToolCounts by viewModel?.mcpToolCounts?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val mcpToolPolicies by toolPolicyViewModel?.policies?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val cachedMcpTools by toolPolicyViewModel?.cachedTools?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val mcpEnabledCounts by toolPolicyViewModel?.enabledCounts?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val browserGates by viewModel?.browserGates?.collectAsStateWithLifecycle() ?: previewStateOf(BrowserGateState())
    // 未安装的按需能力：id → 待安装组件名。用于禁用开关并给出"先去安装"的直达提示。
    val mcpInstallBlocked by catalogViewModel?.installBlocked?.collectAsStateWithLifecycle() ?: previewStateOf(emptyMap())
    val mcpInstallNotice by catalogViewModel?.installNotice?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val screenScope = rememberCoroutineScope()
    val screenContext = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<McpServerConfig?>(null) }
    var showLocalDiscoveryDialog by remember { mutableStateOf(false) }
    var viewingDetailServer by remember { mutableStateOf<McpServerConfig?>(null) }
    // 待确认删除的服务 id（破坏性操作二次确认）；McpServerConfig 非 Parcelable，仅保存 id
    var pendingDeleteServerId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDeleteServer = pendingDeleteServerId?.let { id -> servers.firstOrNull { it.id == id } }
    // 进入设置页时：对齐组件探针（决定哪些能力"还没装"）并探测一次已启用服务的连通性
    LaunchedEffect(Unit) {
        catalogViewModel?.refresh()
        viewModel?.refreshMcpConnections(probeSleeping = false)
    }
    // 详情打开时加载缓存工具清单（不启动进程），供逐工具开关与风险覆盖。
    LaunchedEffect(viewingDetailServer?.id) {
        viewingDetailServer?.let { toolPolicyViewModel?.loadTools(it.id) }
    }
    // 未安装能力的提示只展示一次，避免每次重组都弹
    LaunchedEffect(mcpInstallNotice) {
        mcpInstallNotice?.let { message ->
            Toast.makeText(screenContext, message, Toast.LENGTH_LONG).show()
            catalogViewModel?.consumeInstallNotice()
        }
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        containerColor = RuntimeTheme.colorScheme.surface,
        topBar = {
            RuntimeTopBar(
                title = androidx.compose.ui.res.stringResource(R.string.personal_mcp_title),
                onBack = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        var mcpRefreshing by remember { mutableStateOf(false) }
        RuntimePullToRefresh(
            isRefreshing = mcpRefreshing,
            onRefresh = { mcpRefreshing = true; viewModel?.refreshMcpConnections(); mcpRefreshing = false },
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding()),
            topAppBarScrollBehavior = scrollBehavior,
        ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(runtimeScrollViewport(padding))
                .runtimeListScrollEffects(scrollBehavior.nestedScrollConnection),
            contentPadding = runtimeScrollContentPadding(padding, runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom)),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        ) {
            item {
                McpClientSettingsSection()
            }
            item {
                McpManagementActions(
                    count = servers.size,
                    onRefresh = { viewModel?.refreshMcpConnections() },
                    onDiscover = { showLocalDiscoveryDialog = true; viewModel?.discoverLocalMcpServers() },
                    onAdd = { showAddDialog = true },
                )
            }
            val builtinServers = servers.filter { it.isBuiltin }
            val customServers = servers.filterNot { it.isBuiltin }
            if (builtinServers.isNotEmpty()) {
                item(key = "mcp_section_builtin") {
                    McpSectionHeader(
                        title = "Core system MCP",
                        subtitle = "TaiXu built-in system-level capabilities, off by default; once enabled they stay resident in this Session and the harness can call them anytime (not part of @ mentions)." +
                            "Capabilities marked \"Install required\" come from upstream packages; install them as needed in the \"Plugin Center\"",
                        count = builtinServers.size,
                    )
                }
                items(builtinServers, key = { it.id }) { server ->
                    val authBadge = authBadgeFor(mcpAuthStates[server.id] ?: McpAuthState.Unsupported)
                    McpServerItemCard(
                        server = server,
                        connectionState = connectionStates[server.id] ?: McpConnectionState.UNKNOWN,
                        error = viewModel?.mcpLastError(server.id),
                        togglePending = server.id in toggleOverrides,
                        requiredComponentName = mcpInstallBlocked[server.id],
                        toolCount = mcpEnabledCounts[server.id] ?: mcpToolCounts[server.id],
                        authLabel = authBadge?.first,
                        authOk = authBadge?.second ?: false,
                        onToggle = { enabled ->
                            if (catalogViewModel?.onToggleRequested(server.id, enabled) == true) {
                                viewModel?.toggleMcpServer(server.id, enabled)
                            }
                        },
                        onClickDetail = { viewingDetailServer = server },
                    )
                }
            }
            if (customServers.isNotEmpty()) {
                item(key = "mcp_section_custom") {
                    McpSectionHeader(
                        title = "Custom & third-party MCP",
                        subtitle = "External MCP services imported via \"Add service\"; can be @ mentioned",
                        count = customServers.size,
                    )
                }
                items(customServers, key = { it.id }) { server ->
                    val authBadge = authBadgeFor(mcpAuthStates[server.id] ?: McpAuthState.Unsupported)
                    McpServerItemCard(
                        server = server,
                        connectionState = connectionStates[server.id] ?: McpConnectionState.UNKNOWN,
                        error = viewModel?.mcpLastError(server.id),
                        togglePending = server.id in toggleOverrides,
                        requiredComponentName = null,
                        toolCount = mcpEnabledCounts[server.id] ?: mcpToolCounts[server.id],
                        authLabel = authBadge?.first,
                        authOk = authBadge?.second ?: false,
                        onToggle = { enabled -> viewModel?.toggleMcpServer(server.id, enabled) },
                        onClickDetail = { viewingDetailServer = server },
                    )
                }
            }
            item(key = "mcp_section_browser_gates") {
                BrowserGatesCard(gates = browserGates, viewModel = viewModel)
            }
            item(key = "mcp_section_host_action_policy") {
                HostActionPolicyCard(viewModel = viewModel)
            }
            item(key = "mcp_section_agent_server") {
                AgentServerCard(
                    state = (viewModel?.agentServerState?.collectAsStateWithLifecycle() ?: previewStateOf(AgentServerState())).value,
                    viewModel = viewModel,
                )
            }
        }
        }
    }

    if (showAddDialog) {
        McpServerEditorDialog(
            onDismiss = { showAddDialog = false },
            onSave = { newServer ->
                viewModel?.saveMcpServer(newServer)
                showAddDialog = false
            },
            onSaveBatch = { serversList ->
                serversList.forEach { viewModel?.saveMcpServer(it) }
                showAddDialog = false
            },
        )
    }

    if (showEditorDialog && editingServer != null) {
        McpServerEditorDialog(
            initial = editingServer,
            onDismiss = { showEditorDialog = false; editingServer = null },
            onSave = { updated ->
                viewModel?.saveMcpServer(updated)
                showEditorDialog = false
                editingServer = null
            },
        )
    }

    if (showLocalDiscoveryDialog) {
        LocalMcpDiscoveryDialog(
            state = (viewModel?.localMcpDiscovery?.collectAsStateWithLifecycle() ?: previewStateOf(LocalMcpDiscoveryState.Idle)).value,
            onDismiss = { showLocalDiscoveryDialog = false },
            onRetry = { viewModel?.discoverLocalMcpServers() },
            onAdd = { arg0 -> viewModel?.saveMcpServer(arg0) },
        )
    }

    pendingDeleteServer?.let { server ->
        RuntimeAlertDialog(
            onDismissRequest = { pendingDeleteServerId = null },
            title = { Text("Delete MCP service", fontWeight = FontWeight.Medium) },
            text = {
                Text("Delete \"${server.name}\"? After deletion its Tool capabilities will no longer be injected into the Zhishu Agent; core system MCP can be restored by re-enabling it.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel?.deleteMcpServer(server.id)
                        pendingDeleteServerId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuntimeTheme.colorScheme.error,
                    ),
                ) {
                    Text("Confirm delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteServerId = null }) { Text("Cancel") }
            },
        )
    }

    viewingDetailServer?.let { server ->
        McpServerDetailDialog(
            server = server,
            onDismiss = { viewingDetailServer = null },
            onEdit = if (server.isBuiltin) null else ({
                editingServer = server
                viewingDetailServer = null
                showEditorDialog = true
            }),
            cachedTools = cachedMcpTools[server.id].orEmpty(),
            toolPolicies = mcpToolPolicies[server.id].orEmpty(),
            onSetToolEnabled = { tool, enabled -> toolPolicyViewModel?.setEnabled(server.id, tool, enabled) },
            onSetToolRisk = { tool, risk -> toolPolicyViewModel?.setRiskOverride(server.id, tool, risk) },
            onDelete = {
                pendingDeleteServerId = server.id
                viewingDetailServer = null
            },
            onTest = {
                val res = viewModel?.testMcpServer(server) ?: Result.success(emptyList())
                if (res.isSuccess) toolPolicyViewModel?.loadTools(server.id)
                viewModel?.refreshMcpConnections()
                res
            },
            authState = mcpAuthStates[server.id] ?: McpAuthState.Unsupported,
            onAuthorize = {
                screenScope.launch {
                    runCatching { viewModel?.beginMcpAuthorization(server) }
                        .onSuccess {
                            runCatching { screenContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
                                .onFailure { error -> Toast.makeText(screenContext, "Failed to start authorization: ${error.message}", Toast.LENGTH_SHORT).show() }
                        }
                        .onFailure { Toast.makeText(screenContext, "Failed to start authorization: ${it.message}", Toast.LENGTH_SHORT).show() }
                }
            },
            onLogout = { viewModel?.logoutMcpAuthorization(server.id) },
        )
    }
}

/** 仅展示已通过 MCP 协议握手的 127.0.0.1 服务；用户确认后才写入配置。 */
@Composable
private fun LocalMcpDiscoveryDialog(
    state: LocalMcpDiscoveryState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onAdd: (McpServerConfig) -> Unit,
) {
    var addedIds by remember { mutableStateOf(emptySet<String>()) }
    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Probe local MCP", fontWeight = FontWeight.Medium) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Checking listening ports on 127.0.0.1 and verifying via the MCP protocol. Only truly usable services are shown; nothing is added automatically.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                when (state) {
                    LocalMcpDiscoveryState.Idle, LocalMcpDiscoveryState.Scanning -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Probing local services…", style = RuntimeTheme.typography.bodyMedium)
                        }
                    }
                    is LocalMcpDiscoveryState.Error -> {
                        Text(state.message, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall)
                    }
                    is LocalMcpDiscoveryState.Results -> {
                        if (state.servers.isEmpty()) {
                            Text(
                                "No usable local MCP services found. Make sure the service is running and listening on 127.0.0.1.",
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            state.servers.forEach { detected ->
                                RuntimeCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
                                    contentPadding = PaddingValues(10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                detected.serverUrl,
                                                style = RuntimeTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "Verified · ${detected.toolCount} Tools",
                                                style = RuntimeTheme.typography.bodySmall,
                                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        if (detected.server.id in addedIds) {
                                            Text("Added", style = RuntimeTheme.typography.labelSmall, color = RuntimeTheme.colorScheme.primary)
                                        } else {
                                            OutlinedButton(
                                                onClick = {
                                                    onAdd(detected.server)
                                                    addedIds = addedIds + detected.server.id
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            ) { Text("Add", style = RuntimeTheme.typography.labelSmall) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                LocalMcpDiscoveryState.Scanning -> Unit
                else -> TextButton(onClick = onRetry) { Text("Probe again") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/**
 * 浏览器 MCP 安全门禁卡片：内置浏览器服务的危险能力开关（最小权限，默认全关）。
 * 门禁为引擎池级/工具快照级配置，修改后需重启应用生效。
 */
@Composable
private fun BrowserGatesCard(gates: BrowserGateState, viewModel: SettingsViewModel?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "Browser MCP security gate",
            style = RuntimeTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = RuntimeTheme.colorScheme.primary,
        )
        Text(
            "Switches for dangerous capabilities of the built-in browser service, all off by default; changes take effect after restarting the app",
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
            BrowserGateRow(
                title = "Remote connections",
                description = "Allow LAN devices to connect to the browser MCP service (binds 0.0.0.0); when off, loopback only. Bearer auth is always enforced",
                checked = gates.allowRemoteConnect,
                onCheckedChange = { arg0 -> viewModel?.setBrowserAllowRemoteConnect(arg0) },
            )
            BrowserGateRow(
                title = "Page JS execution",
                description = "Allow the Agent to run arbitrary JavaScript in the page context (browser.evaluate)",
                checked = gates.allowEvalJs,
                onCheckedChange = { arg0 -> viewModel?.setBrowserAllowEvalJs(arg0) },
            )
            BrowserGateRow(
                title = "Injected Hooks",
                description = "Allow injected scripts to intercept/rewrite page network requests and JS functions (log/block/redirect/mock)",
                checked = gates.allowHooks,
                onCheckedChange = { arg0 -> viewModel?.setBrowserAllowHooks(arg0) },
            )
            BrowserGateRow(
                title = "CDP debugging (breakpoints)",
                description = "Allow attaching to pages via the DevTools protocol: real breakpoints, reading/writing variables while paused, Worker-level request interception; enabling exposes this process's DevTools socket (other apps on the same device could theoretically connect), use only in controlled environments",
                checked = gates.allowCdp,
                onCheckedChange = { arg0 -> viewModel?.setBrowserAllowCdp(arg0) },
            )
            BrowserGateRow(
                title = "Page debug panel (vConsole)",
                description = "Inject a floating vConsole panel (console / network / storage) into every page for manual troubleshooting while browsing; unrelated to the Agent Tool gate, applies to new tabs after restart",
                checked = gates.allowVConsole,
                onCheckedChange = { arg0 -> viewModel?.setBrowserAllowVConsole(arg0) },
            )
        }
    }
}

@Composable
private fun BrowserGateRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    top.wkbin.taixu.ui.components.RuntimeSwitchPreference(
        title = resolveLegacyString(title), summary = resolveLegacyString(description),
        checked = checked, onCheckedChange = onCheckedChange,
        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 16.dp),
    )
}

/**
 * MCP 被控端（服务端）卡片：让外部 AI 客户端（Claude Desktop / Cursor 等）通过 MCP 控制本 App。
 *
 * 与上面的浏览器门禁不同，被控端是**独立端点**（默认 8890）且使用**持久化令牌**，
 * 配置变更由 AgentMcpBootstrap 监听偏好后即时重启，无需重启应用。
 */
@Composable
private fun AgentServerCard(state: AgentServerState, viewModel: SettingsViewModel?) {
    val context = LocalContext.current
    val lanIp = remember { detectLanIp() }
    // 配置变更后 Bootstrap 异步重启，延迟一拍再读实际监听状态，避免刚切换时显示过期状态
    var runtimeTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.enabled, state.port, state.allowRemote, state.token) {
        runtimeTick++
        delay(700)
        runtimeTick++
    }
    val running = remember(runtimeTick) { AgentMcpAccess.running }
    val boundPort = remember(runtimeTick) { AgentMcpAccess.port ?: state.port }

    var portText by remember(state.port) { mutableStateOf(state.port.toString()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "Server (controlled side)",
            style = RuntimeTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = RuntimeTheme.colorScheme.primary,
        )
        Text(
            "Let external AI clients (Claude Desktop / Cursor, etc.) control this device via MCP: read/write Workspace files, run Sandbox commands, operate the Host app",
            style = RuntimeTheme.typography.bodySmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
    }
    RuntimeCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BrowserGateRow(
                title = "Enable controlled side",
                description = "Start an independent MCP service endpoint on this device; stops listening immediately when turned off",
                checked = state.enabled,
                onCheckedChange = { arg0 -> viewModel?.setAgentServerEnabled(arg0) },
            )

            AnimatedVisibility(visible = state.enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BrowserGateRow(
                        title = "Allow LAN connections",
                        description = "Binds 0.0.0.0 so devices on the same subnet can connect; when off, loopback only. Both modes enforce Bearer auth",
                        checked = state.allowRemote,
                        onCheckedChange = { arg0 -> viewModel?.setAgentServerAllowRemote(arg0) },
                    )
                    BrowserGateRow(
                        title = "Allow write & execute",
                        description = "Enables write/edit/base/process/download and Host write operations; when off, only read and read-only host/memory actions are provided",
                        checked = state.allowWriteTools,
                        onCheckedChange = { arg0 -> viewModel?.setAgentServerAllowWriteTools(arg0) },
                    )

                    // 端口
                    RuntimeFilledTextField(
                        value = portText,
                        onValueChange = { input ->
                            portText = input.filter { it.isDigit() }.take(5)
                            portText.toIntOrNull()?.let({ arg0 -> viewModel?.setAgentServerPort(arg0) })
                        },
                        labelText = resolveLegacyString("Listening port"),
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                        ),
                        supportingText = { Text("Default 8890; if taken, automatically tries the next 10 adjacent ports", style = RuntimeTheme.typography.bodySmall) },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // 运行状态与连接地址
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (running) successStatusColor() else RuntimeTheme.colorScheme.outline),
                            )
                            Text(
                                if (running) "Running · listening on ${boundPort}" else "Stopped",
                                style = RuntimeTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = RuntimeTheme.colorScheme.onSurface,
                            )
                        }
                        val loopbackUrl = "http://127.0.0.1:$boundPort/mcp"
                        val lanUrl = lanIp?.let { "http://$it:$boundPort/mcp" }
                        CopyableLine(label = "Local address", value = loopbackUrl, context = context)
                        if (state.allowRemote && lanUrl != null) {
                            CopyableLine(label = "LAN address", value = lanUrl, context = context)
                        }
                    }

                    // 持久化令牌
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Access token (Bearer)",
                            style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = RuntimeTheme.colorScheme.primary,
                        )
                        Surface(
                            shape = RuntimeTheme.shapes.chip,
                            color = RuntimeTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = state.token.ifBlank { "Generated automatically when enabled" },
                                    style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                    color = RuntimeTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("mcp_agent_token", state.token))
                                        Toast.makeText(context, "Token copied", Toast.LENGTH_SHORT).show()
                                    },
                                    enabled = state.token.isNotBlank(),
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    RuntimeIcon(RuntimeIconName.Copy, Modifier.size(14.dp), RuntimeTheme.colorScheme.outline)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "The token is persisted so external clients can reuse it long-term; after resetting, update client configs accordingly",
                                style = RuntimeTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel?.resetAgentServerToken() }) {
                                Text("Reset token", style = RuntimeTheme.typography.labelSmall)
                            }
                        }
                    }

                    Text(
                        "External client config example: enter the address above in the MCP config and send the header Authorization: Bearer <token>.",
                        style = RuntimeTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )

                    Text(
                        "When enabled, a persistent notification is shown to keep it alive in the background, so the system doesn't cut the connection when the app goes to the background.",
                        style = RuntimeTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 一行「标签 + 等宽值 + 复制按钮」，用于展示连接地址。 */
@Composable
private fun CopyableLine(label: String, value: String, context: Context) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = RuntimeTheme.typography.labelSmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
            color = RuntimeTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("mcp_agent_url", value))
                Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.size(24.dp),
        ) {
            RuntimeIcon(RuntimeIconName.Copy, Modifier.size(14.dp), RuntimeTheme.colorScheme.outline)
        }
    }
}

/** OAuth 列表徽章：非 OAuth 服务不展示；返回 文案 to 是否成功态。 */
private fun authBadgeFor(state: McpAuthState): Pair<String, Boolean>? = when (state) {
    McpAuthState.Unsupported -> null
    McpAuthState.Unauthenticated -> "Not authorized" to false
    McpAuthState.Authorizing -> null
    is McpAuthState.Authorized -> "Authorized" to true
    is McpAuthState.Error -> "Authorization failed" to false
}
