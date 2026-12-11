package top.wkbin.taixu.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import org.koin.compose.koinInject
import top.wkbin.taixu.feature.home.R
import top.wkbin.taixu.runtime.remote.RemoteSystemInspection
import top.wkbin.taixu.runtime.remote.RemoteSystemService
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Scaffold
import top.wkbin.taixu.ui.miuix.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun HomeScreen(
    onNavigate: (MainDestination) -> Unit, onOpenTerminal: () -> Unit, onOpenToolCenter: () -> Unit = {},
    onOpenRemoteHome: (serverId: String) -> Unit = {}, onOpenStorageUsage: () -> Unit = { onNavigate(MainDestination.Settings) },
    viewModel: HomeViewModel? = null, onBack: () -> Unit = { onNavigate(MainDestination.Agent) },
) {
    // 主系统恒为本机；远程概览经 onOpenRemoteHome 独立打开。
    LocalHomeScreen(
        onNavigate = onNavigate, onOpenTerminal = onOpenTerminal, onOpenToolCenter = onOpenToolCenter,
        onOpenRemoteHome = onOpenRemoteHome, onOpenStorageUsage = onOpenStorageUsage,
        viewModel = viewModel ?: org.koin.compose.viewmodel.koinViewModel(), onBack = onBack,
    )
}

@Composable
fun RemoteHomeScreen(serverId: String, onNavigate: (MainDestination) -> Unit, service: RemoteSystemService? = previewOrNull { koinInject() }, onBack: () -> Unit = { onNavigate(MainDestination.Agent) }) {
    var refresh by remember { mutableIntStateOf(0) }
    val target = service?.let { runCatching { it.server(serverId) }.getOrNull() }
    val state by remember(serverId, refresh, service) {
        service?.observe(serverId, target) ?: kotlinx.coroutines.flow.flowOf(RemoteSystemInspection(loading = false))
    }.collectAsStateWithLifecycle(RemoteSystemInspection(loading = service != null))
    val metrics = state.metrics
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection), containerColor = RuntimeTheme.colorScheme.surface,
        topBar = { RuntimeTopBar(title = androidx.compose.ui.res.stringResource(R.string.home_dashboard_title), onBack = onBack, scrollBehavior = scrollBehavior, actions = {
            RuntimeIconButton(onClick = { refresh++ }, contentDescription = "Refresh") { RuntimeIcon(RuntimeIconName.Refresh) }
        }) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .then(runtimeScrollViewport(padding))
                .verticalScroll(rememberScrollState())
                .padding(runtimeScrollContentPadding(padding, runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom))),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        ) {
            Text("Server overview", style = RuntimeTheme.typography.titleMedium)
            SystemOverviewCard(target?.name ?: "Server", target?.let { "${it.username}@${it.host}:${it.port}" }.orEmpty(),
                target?.workspace.orEmpty(), state.loading, state.error, metrics?.let { listOf(
                    "Distribution" to it.distribution, "Architecture" to it.architecture,
                    "Memory" to "${it.memoryUsedMb} / ${it.memoryTotalMb} MB",
                    "Storage" to String.format(Locale.ROOT, "%.1f / %.1f GB", it.diskUsedGb, it.diskTotalGb),
                    "Load · 1/5/15 min" to it.load, "Processes" to it.processCount.toString(),
                    "Uptime" to "${it.uptimeSeconds / 3600} h", "Kernel" to it.kernel,
                ) }.orEmpty())
            RuntimeActionRow() {
                RuntimeButton(modifier = Modifier, onClick = { onNavigate(MainDestination.Agent) }) { Text("Open Hub") }
            }
            Text("Metrics are collected from this server and refresh every 15 seconds; the local primary system is not switched.", style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant)
        }
    }
}
