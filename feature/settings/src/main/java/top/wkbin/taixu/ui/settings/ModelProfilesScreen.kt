package top.wkbin.taixu.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.database.AiModelEntity
import top.wkbin.taixu.core.model.ModelGroup
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton
import top.wkbin.taixu.ui.components.RuntimeIconMenu
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.RuntimeTopBar
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.ButtonDefaults
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Scaffold
import top.wkbin.taixu.ui.miuix.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text

/** 模型档案与故障转移组管理独立页面 */
@Composable
fun ModelProfilesScreen(
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    onCreateGroup: () -> Unit = {},
    onEditGroup: (String) -> Unit = {},
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
    groupsViewModel: ModelGroupsViewModel? = previewOrNull { koinViewModel() },
) {
    val models by viewModel?.models?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val groups by groupsViewModel?.groups?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showingGroups by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportAllDialog by remember { mutableStateOf(false) }
    var singleExportModel by remember { mutableStateOf<AiModelEntity?>(null) }
    var modelPendingDelete by remember { mutableStateOf<AiModelEntity?>(null) }
    var groupPendingDelete by remember { mutableStateOf<ModelGroup?>(null) }
    var importing by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        containerColor = RuntimeTheme.colorScheme.surface,
        topBar = {
            RuntimeTopBar(
                title = "Model Profiles",
                onBack = onBack,
                scrollBehavior = scrollBehavior,
                actions = {
                    RuntimeIconButton(
                        onClick = { if (showingGroups) onCreateGroup() else onCreate() },
                        contentDescription = if (showingGroups) "New Failover Group" else "New Model profile",
                    ) {
                        RuntimeIcon(RuntimeIconName.Plus, Modifier.size(20.dp))
                    }
                    RuntimeIconMenu(
                        entries = listOf(
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                        text = "New Failover Group",
                                        icon = { mod -> RuntimeIcon(RuntimeIconName.Hub, mod) },
                                        onClick = onCreateGroup,
                                    ),
                                    DropdownItem(
                                        text = "Import Model configuration",
                                        icon = { mod -> RuntimeIcon(RuntimeIconName.Download, mod) },
                                        onClick = { showImportDialog = true },
                                    ),
                                    DropdownItem(
                                        text = "Export All Configs",
                                        icon = { mod -> RuntimeIcon(RuntimeIconName.OpenInNew, mod) },
                                        onClick = {
                                            if (models.isEmpty()) {
                                                Toast.makeText(context, "No model profiles to export", Toast.LENGTH_SHORT).show()
                                            } else {
                                                showExportAllDialog = true
                                            }
                                        },
                                    ),
                                ),
                            ),
                        ),
                        modifier = Modifier.size(40.dp),
                    ) {
                        RuntimeIcon(RuntimeIconName.More, Modifier.size(20.dp))
                    }
                },
            )
        },
    ) { padding ->
        ModelProfilesContent(
            modifier = runtimeScrollViewport(padding),
            scaffoldPadding = padding,
            topBarScroll = scrollBehavior.nestedScrollConnection,
            models = models,
            onEdit = { model -> onEdit(model.id) },
            onActivate = { id -> viewModel?.setActiveModel(id) },
            onDelete = { model -> modelPendingDelete = model },
            onExportSingle = { model -> singleExportModel = model },
            groups = groups,
            showingGroups = showingGroups,
            onShowingGroupsChange = { showingGroups = it },
            onEditGroup = { group -> onEditGroup(group.id) },
            onActivateGroup = { id -> groupsViewModel?.activateGroup(id) },
            onDeleteGroup = { group -> groupPendingDelete = group },
        )
    }

    if (showImportDialog) {
        ModelImportDialog(
            onDismiss = { showImportDialog = false },
            importing = importing,
            models = models,
            parseProfiles = { raw -> viewModel?.parseProfilesFromJson(raw) ?: Result.failure(IllegalStateException()) },
            onImportJson = { jsonStr, mode ->
                if (importing) return@ModelImportDialog
                importing = true
                coroutineScope.launch {
                    val result = viewModel?.importProfilesFromJson(jsonStr, mode)
                    importing = false
                    result?.fold(
                        onSuccess = { count ->
                            Toast.makeText(context, "Imported $count model profiles", Toast.LENGTH_SHORT).show()
                            showImportDialog = false
                        },
                        onFailure = { _ ->
                            Toast.makeText(context, "Import failed: JSON could not be parsed or config is invalid. Please check and retry", Toast.LENGTH_LONG).show()
                        },
                    )
                }
            },
        )
    }

    if (showExportAllDialog) {
        val groupHint = if (groups.isNotEmpty()) " (including ${groups.size} failover groups)" else ""
        ModelExportDialog(
            title = "Bulk Export Model Profiles",
            subtitle = "Ready to export ${models.size} model profile configs$groupHint",
            onDismiss = { showExportAllDialog = false },
            onGenerateJson = { includeKeys ->
                viewModel?.exportAllProfilesJson(includeKeys).orEmpty()
            },
        )
    }

    singleExportModel?.let { targetModel ->
        ModelExportDialog(
            title = "Export Model Profile Config",
            subtitle = "Model: ${targetModel.name} (${targetModel.provider})",
            defaultFileName = "taixu_model_${targetModel.name.replace(" ", "_")}.json",
            onDismiss = { singleExportModel = null },
            onGenerateJson = { includeKeys ->
                viewModel?.exportSingleProfileJson(targetModel.id, includeKeys) ?: ""
            },
        )
    }

    modelPendingDelete?.let { target ->
        RuntimeAlertDialog(
            onDismissRequest = { modelPendingDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeIcon(RuntimeIconName.Alert, Modifier.size(20.dp), RuntimeTheme.colorScheme.error)
                    Text("Delete Model Profile")
                }
            },
            text = { Text("Delete model profile \"${target.name}\"? This also clears the API Keys saved for this model and its model group references.") },
            confirmButton = {
                RuntimeTextButton(
                    onClick = {
                        viewModel?.deleteModel(target.id)
                        modelPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuntimeTheme.colorScheme.error,
                        contentColor = RuntimeTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Confirm delete", color = RuntimeTheme.colorScheme.onError)
                }
            },
            dismissButton = { RuntimeTextButton(onClick = { modelPendingDelete = null }) { Text("Cancel") } },
        )
    }

    groupPendingDelete?.let { target ->
        RuntimeAlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeIcon(RuntimeIconName.Alert, Modifier.size(20.dp), RuntimeTheme.colorScheme.error)
                    Text("Delete Failover Group")
                }
            },
            text = { Text("Delete failover group \"${target.name}\"? The single-model profiles referenced in the group will not be deleted.") },
            confirmButton = {
                RuntimeTextButton(
                    onClick = {
                        groupsViewModel?.deleteGroup(target.id)
                        groupPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RuntimeTheme.colorScheme.error,
                        contentColor = RuntimeTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Confirm delete", color = RuntimeTheme.colorScheme.onError)
                }
            },
            dismissButton = { RuntimeTextButton(onClick = { groupPendingDelete = null }) { Text("Cancel") } },
        )
    }
}
