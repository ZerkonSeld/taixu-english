package top.wkbin.taixu.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.database.AiModelEntity
import top.wkbin.taixu.core.model.ModelFallbackPolicy
import top.wkbin.taixu.core.model.ModelGroupMember
import top.wkbin.taixu.ui.components.EmptyPanel
import top.wkbin.taixu.ui.components.ModelBadge
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeFilledTonalButton
import top.wkbin.taixu.ui.components.RuntimeFilterChip
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeSwitch
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.RuntimeTopBar
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeListScrollEffects
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.Scaffold
import top.yukonga.miuix.kmp.basic.Text

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelGroupEditorScreen(
    groupId: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: ModelGroupsViewModel? = previewOrNull { koinViewModel() },
) {
    val models by viewModel?.models?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val modelsById = remember(models) { models.associateBy { it.id } }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loaded by rememberSaveable(groupId) { mutableStateOf(groupId == null) }
    var name by rememberSaveable(groupId) { mutableStateOf("") }
    var description by rememberSaveable(groupId) { mutableStateOf("") }
    var policyId by rememberSaveable(groupId) { mutableStateOf(ModelFallbackPolicy.RETRYABLE_FAILURES.id) }
    var members by remember(groupId) { mutableStateOf<List<ModelGroupMember>>(emptyList()) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(groupId, viewModel) {
        if (groupId != null && viewModel != null && !loaded) {
            viewModel.loadGroup(groupId)?.let { existing ->
                name = existing.name
                description = existing.description
                policyId = existing.fallbackPolicy.id
                members = existing.members
            }
            loaded = true
        }
    }

    val selectedPolicy = ModelFallbackPolicy.fromId(policyId)

    Scaffold(
        containerColor = RuntimeTheme.colorScheme.surface,
        topBar = {
            RuntimeTopBar(
                title = if (groupId == null) "New Failover Group" else "Edit Failover Group",
                onBack = onBack,
                actions = {
                    RuntimeIconButton(
                        onClick = { showAddDialog = true },
                        contentDescription = "Add Candidate Model",
                    ) {
                        RuntimeIcon(RuntimeIconName.Plus, Modifier.size(20.dp))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = runtimeScrollViewport(padding)
                .fillMaxSize()
                .imePadding()
                .runtimeListScrollEffects(),
            contentPadding = runtimeScrollContentPadding(
                padding,
                runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom),
            ),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        ) {
            item(key = "group-basic") {
                Column(verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap)) {
                    RuntimeFilledTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Model group name (e.g. Main Coding / Unattended Failover)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    RuntimeFilledTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
            }

            item(key = "group-policy") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeSectionTitle("Auto-fallback Policy")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RuntimeFilterChip(
                            selected = selectedPolicy == ModelFallbackPolicy.RETRYABLE_FAILURES,
                            onClick = { policyId = ModelFallbackPolicy.RETRYABLE_FAILURES.id },
                            shape = RuntimeTheme.shapes.small,
                            label = { Text("Standard failover (429/billing/5xx/timeout)") },
                        )
                        RuntimeFilterChip(
                            selected = selectedPolicy == ModelFallbackPolicy.ANY_ERROR,
                            onClick = { policyId = ModelFallbackPolicy.ANY_ERROR.id },
                            shape = RuntimeTheme.shapes.small,
                            label = { Text("Aggressive failover (fall back on any remote error)") },
                        )
                    }
                    Text(
                        "Requests always go to the first healthy model first to preserve prefix cache and native reasoning chains; on failure, the model cools down automatically, the next in order takes over, and the context window is recalculated.",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "group-members-header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    RuntimeSectionTitle("Primary/backup order (${members.size})")
                    RuntimeFilledTonalButton(onClick = { showAddDialog = true }) {
                        RuntimeIcon(RuntimeIconName.Plus, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Add Model")
                    }
                }
            }

            if (members.isEmpty()) {
                item(key = "group-members-empty") {
                    EmptyPanel(
                        RuntimeIconName.Hub,
                        "No candidate models added yet",
                        "Recommended order: \"Main model → Same-tier backup → Cost-effective fallback\"",
                    )
                }
            }

            itemsIndexed(
                items = members,
                key = { index, m -> "${m.modelId}::${m.modelVariant.orEmpty()}::$index" },
            ) { index, member ->
                GroupMemberOrderRow(
                    index = index,
                    total = members.size,
                    member = member,
                    entity = modelsById[member.modelId],
                    onMoveUp = {
                        if (index > 0) {
                            members = members.toMutableList().apply {
                                val item = removeAt(index)
                                add(index - 1, item)
                            }
                        }
                    },
                    onMoveDown = {
                        if (index < members.lastIndex) {
                            members = members.toMutableList().apply {
                                val item = removeAt(index)
                                add(index + 1, item)
                            }
                        }
                    },
                    onToggleEnabled = { enabled ->
                        members = members.mapIndexed { i, m -> if (i == index) m.copy(enabled = enabled) else m }
                    },
                    onRemove = {
                        members = members.filterIndexed { i, _ -> i != index }
                    },
                )
            }

            item(key = "group-actions") {
                Spacer(Modifier.height(4.dp))
                RuntimeActionRow(spacing = 20.dp) {
                    RuntimeTextButton(onClick = onBack, enabled = !saving) { Text("Cancel") }
                    RuntimeButton(
                        enabled = !saving,
                        onClick = {
                            val trimmedName = name.trim()
                            if (trimmedName.isBlank()) {
                                Toast.makeText(context, "Please enter a model group name", Toast.LENGTH_SHORT).show()
                                return@RuntimeButton
                            }
                            if (members.none { it.enabled && it.modelId in modelsById }) {
                                Toast.makeText(context, "Keep at least one enabled, valid model member", Toast.LENGTH_SHORT).show()
                                return@RuntimeButton
                            }
                            saving = true
                            scope.launch {
                                runCatching {
                                    viewModel?.saveGroup(
                                        id = groupId,
                                        name = trimmedName,
                                        description = description,
                                        fallbackPolicy = selectedPolicy,
                                        members = members,
                                    )
                                }.onSuccess {
                                    saving = false
                                    onSaved()
                                }.onFailure { err ->
                                    saving = false
                                    Toast.makeText(context, err.message ?: "Save failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                    ) {
                        Text("Save Model Group")
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddModelGroupMemberDialog(
            models = models,
            existingMembers = members,
            onAdd = { modelId, variant ->
                members = members + ModelGroupMember(
                    modelId = modelId,
                    modelVariant = variant,
                    sortOrder = members.size,
                    enabled = true,
                )
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun GroupMemberOrderRow(
    index: Int,
    total: Int,
    member: ModelGroupMember,
    entity: AiModelEntity?,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val roleTag = if (index == 0) "#1 Primary" else "#${index + 1} Backup"
    val concreteModel = member.modelVariant?.takeIf { it.isNotBlank() }
        ?: entity?.model?.substringBefore(',')?.trim().orEmpty()
    val title = entity?.name?.ifBlank { entity.provider } ?: "Deleted profile (${member.modelId.take(8)})"
    val subtitle = if (entity != null) {
        "$roleTag · ${entity.provider} · $concreteModel"
    } else {
        "$roleTag · Original model profile no longer exists; removal recommended"
    }

    RuntimeCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModelBadge(
                modelId = concreteModel,
                providerIdOrName = entity?.provider ?: "Custom",
                size = 32.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = RuntimeTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = RuntimeTheme.typography.bodySmall,
                    color = if (entity == null) RuntimeTheme.colorScheme.error else RuntimeTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RuntimeSwitch(checked = member.enabled, onCheckedChange = onToggleEnabled)
            RuntimeIconButton(onClick = onMoveUp, enabled = index > 0, contentDescription = "Move Up") {
                RuntimeIcon(RuntimeIconName.ChevronUp, Modifier.size(18.dp))
            }
            RuntimeIconButton(onClick = onMoveDown, enabled = index < total - 1, contentDescription = "Move Down") {
                RuntimeIcon(RuntimeIconName.ChevronDown, Modifier.size(18.dp))
            }
            RuntimeIconButton(onClick = onRemove, contentDescription = "Remove Member") {
                RuntimeIcon(RuntimeIconName.Trash, Modifier.size(18.dp), RuntimeTheme.colorScheme.error)
            }
        }
    }
}
