package top.wkbin.taixu.ui.developer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import top.wkbin.taixu.core.datastore.RemoteServerRepository
import top.wkbin.taixu.runtime.remote.RemoteSystemInspection
import top.wkbin.taixu.runtime.remote.RemoteSystemService
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Scaffold

@Composable
fun DeveloperScreen(onBack: () -> Unit, viewModel: DeveloperViewModel? = null) {
    val repository = koinInject<RemoteServerRepository>()
    val active by repository.activeId.collectAsStateWithLifecycle()
    val servers by repository.servers.collectAsStateWithLifecycle()
    if (active == null) LocalDeveloperScreen(onBack, viewModel ?: org.koin.compose.viewmodel.koinViewModel())
    else key(active, servers.firstOrNull { it.id == active }) { RemoteDeveloperScreen(checkNotNull(active), onBack) }
}

@Composable
internal fun RemoteDeveloperScreen(serverId: String, onBack: () -> Unit, service: RemoteSystemService? = previewOrNull { koinInject() }) {
    var refresh by remember { mutableIntStateOf(0) }
    val target = service?.let { runCatching { it.server(serverId) }.getOrNull() }
    val state by remember(serverId, refresh, service) {
        service?.observe(serverId, target) ?: kotlinx.coroutines.flow.flowOf(RemoteSystemInspection(loading = false))
    }.collectAsStateWithLifecycle(RemoteSystemInspection(loading = service != null))
    Scaffold(containerColor = RuntimeTheme.colorScheme.background,
        topBar = { RuntimeTopBar(title = "System status", statusText = target?.name ?: "Server", onBack = onBack,
            actions = { RuntimeIconButton(onClick = { refresh++ }, contentDescription = "Refresh") { RuntimeIcon(RuntimeIconName.Refresh) } }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().then(runtimeScrollViewport(padding)).verticalScroll(rememberScrollState()).padding(runtimeScrollContentPadding(padding, runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom))), verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap)) {
            SystemOverviewCard(target?.name ?: "Server", target?.let { "${it.username}@${it.host}:${it.port}" }.orEmpty(),
                target?.workspace.orEmpty(), state.loading, state.error, state.metrics?.let { listOf(
                    "Distribution" to it.distribution, "Architecture" to it.architecture, "Kernel" to it.kernel,
                    "Processes" to it.processCount.toString(), "Memory" to "${it.memoryUsedMb} / ${it.memoryTotalMb} MB", "Load" to it.load,
                ) }.orEmpty())
            service?.let { RemoteCommandPanel(serverId, it) }
        }
    }
}
