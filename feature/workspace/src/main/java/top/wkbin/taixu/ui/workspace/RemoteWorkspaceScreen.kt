package top.wkbin.taixu.ui.workspace

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import top.wkbin.taixu.core.model.RemoteServer
import top.wkbin.taixu.runtime.environment.ExecutionFileEntry
import top.wkbin.taixu.runtime.remote.RemoteSystemService
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Scaffold
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun RemoteWorkspaceScreen(serverId: String, onNavigate: (MainDestination) -> Unit, service: RemoteSystemService? = previewOrNull { koinInject() }, onBack: () -> Unit = { onNavigate(MainDestination.Agent) }) {
    var path by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var entries by remember(path) { mutableStateOf(emptyList<ExecutionFileEntry>()) }
    var loading by remember(path) { mutableStateOf(true) }
    var message by remember(path) { mutableStateOf<String?>(null) }
    var createProject by remember { mutableStateOf(false) }
    var projectName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<Pair<String, String>?>(null) }
    val scope = rememberCoroutineScope()
    val target = service?.let { runCatching { it.server(serverId) }.getOrNull() }
    LaunchedEffect(path, refresh, service) {
        val current = service
        if (current == null) { loading = false; entries = emptyList(); message = null; return@LaunchedEffect }
        loading = true; entries = emptyList(); message = null
        try { entries = if (path.isEmpty()) current.projects(serverId, target) else current.list(serverId, path, target) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = "Cannot read the server directory; check the connection, working directory and permissions" }
        finally { loading = false }
    }
    BackHandler(path.isNotBlank()) { path = path.substringBeforeLast('/', "") }
    Scaffold(containerColor = RuntimeTheme.colorScheme.background,
        topBar = { RuntimeTopBar(title = if (path.isBlank()) "workshop" else path.substringAfterLast('/'),
            statusText = target?.name ?: "Current server", onBack = { if (path.isNotBlank()) path = path.substringBeforeLast('/', "") else onBack() },
            actions = { RuntimeIconButton(onClick = { refresh++ }, contentDescription = "Refresh") { RuntimeIcon(RuntimeIconName.Refresh) } }) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().then(runtimeScrollViewport(padding)).runtimeListScrollEffects(), contentPadding = runtimeScrollContentPadding(padding, runtimeContentPadding(top = 12.dp, bottom = 24.dp)), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), containerColor = RuntimeTheme.colorScheme.surfaceContainerLow) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IconTile(RuntimeIconName.FolderOpen, size = 40.dp, color = RuntimeTheme.colorScheme.onSurface)
                            Column(Modifier.weight(1f)) {
                                Text(if (path.isBlank()) "Server projects" else "Project files", style = RuntimeTheme.typography.titleMedium)
                                Text((target?.workspace.orEmpty().trimEnd('/') + "/" + path).trimEnd('/'), style = RuntimeTheme.typography.bodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (path.isBlank()) RuntimeFilledTonalButton(onClick = { projectName = ""; message = null; createProject = true }) { Text("New project") }
                    }
                }
            }
            if (loading) item { RuntimeLinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            message?.let { item { Text(it, color = RuntimeTheme.colorScheme.error) } }
            if (!loading && entries.isEmpty() && message == null) item {
                Text(if (path.isBlank()) "There are no projects in the working directory yet; create one here or put an existing project into the server working directory." else "This directory is empty.",
                    style = RuntimeTheme.typography.bodyMedium, color = RuntimeTheme.colorScheme.onSurfaceVariant)
            }
            items(entries, key = { it.name }) { item ->
                RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), onClick = {
                    if (loading) return@RuntimeCard
                    val relative = listOf(path, item.name).filter { it.isNotEmpty() }.joinToString("/")
                    val parent = path
                    if (item.directory) path = relative
                    else scope.launch {
                        val current = service ?: return@launch
                        loading = true
                        try { val content = current.read(serverId, relative, target); if (path == parent) editor = relative to content }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { message = "Cannot open file; only UTF-8 text files up to 1 MiB are supported" }
                        finally { loading = false }
                    }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(if (item.directory) RuntimeIconName.Folder else RuntimeIconName.Code, size = 36.dp, color = RuntimeTheme.colorScheme.onSurface)
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = RuntimeTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (item.directory) "Browse directory" else "${item.size / 1024} KB · tap to edit", style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant)
                        }
                        RuntimeIcon(RuntimeIconName.ChevronRight, modifier = Modifier.size(20.dp), tint = RuntimeTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (createProject) RuntimeAlertDialog(onDismissRequest = { if (!creating) createProject = false }, title = { Text("New server project") },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("A project directory will be created under the current server's working directory.")
            RuntimeFilledTextField(projectName, { projectName = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !creating,
 labelText = "Project name")
            message?.let { Text(it, color = RuntimeTheme.colorScheme.error) }
        } }, confirmButton = { RuntimeTextButton(enabled = !creating && projectName.isNotBlank(), onClick = {
            val snapshot = projectName.trim()
            scope.launch {
                val current = service ?: return@launch
                creating = true
                try { current.createProject(serverId, snapshot, target); createProject = false; refresh++ }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = "Creation failed; check whether the name is valid, not a duplicate, and directory permissions" }
                finally { creating = false }
            }
        }) { Text(if (creating) "Creating…" else "Create") } },
        dismissButton = { RuntimeTextButton(enabled = !creating, onClick = { createProject = false }) { Text("Cancel") } })
    service?.let { current -> editor?.let { (file, original) -> RemoteFileEditor(serverId, file, original, current, target) { editor = null; refresh++ } } }
}

@Composable
private fun RemoteFileEditor(serverId: String, path: String, original: String, service: RemoteSystemService, target: RemoteServer?, onDismiss: () -> Unit) {
    var content by remember(path, original) { mutableStateOf(original) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    RuntimeAlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(path, style = RuntimeTheme.typography.bodySmall)
            RuntimeFilledTextField(content, { content = it }, modifier = Modifier.fillMaxWidth(), maxLines = 14, minLines = 8,
                enabled = !busy, textStyle = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error) }
        } }, confirmButton = { RuntimeTextButton(enabled = !busy && content != original, onClick = {
            val snapshot = content
            scope.launch {
                busy = true
                try { service.save(serverId, path, original, snapshot, target); onDismiss() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = "Save failed; the file may have been modified externally. Reopen it and check the connection and permissions" }
                finally { busy = false }
            }
        }) { Text(if (busy) "Saving…" else "Save to server") } },
        dismissButton = { RuntimeTextButton(enabled = !busy, onClick = onDismiss) { Text("Close") } })
}
