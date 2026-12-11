package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.database.AiModelEntity
import top.wkbin.taixu.core.model.ModelGroup
import top.wkbin.taixu.ui.components.EmptyPanel
import top.wkbin.taixu.ui.components.RuntimeFilterChip
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSearchBar
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.fullWidthItem
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeListScrollEffects
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ModelProfilesContent(
    modifier: Modifier,
    scaffoldPadding: PaddingValues = PaddingValues(),
    topBarScroll: NestedScrollConnection? = null,
    models: List<AiModelEntity>,
    onEdit: (AiModelEntity) -> Unit,
    onActivate: (String) -> Unit,
    onDelete: (AiModelEntity) -> Unit,
    onExportSingle: (AiModelEntity) -> Unit,
    groups: List<ModelGroup> = emptyList(),
    showingGroups: Boolean = false,
    onShowingGroupsChange: ((Boolean) -> Unit)? = null,
    onEditGroup: (ModelGroup) -> Unit = {},
    onActivateGroup: (String) -> Unit = {},
    onDeleteGroup: (ModelGroup) -> Unit = {},
) {
    var localShowGroups by rememberSaveable { mutableStateOf(false) }
    val isGroupsTab = if (onShowingGroupsChange != null) showingGroups else localShowGroups
    val setGroupsTab: (Boolean) -> Unit = onShowingGroupsChange ?: { localShowGroups = it }

    var query by rememberSaveable { mutableStateOf("") }
    var defaultOnly by rememberSaveable { mutableStateOf(false) }
    val modelsById = remember(models) { models.associateBy { it.id } }
    val filteredModels = remember(models, query, defaultOnly) { filterModelProfiles(models, query, defaultOnly) }
    val filteredGroups = remember(groups, query, defaultOnly, modelsById) {
        filterModelGroups(groups, query, defaultOnly, modelsById)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(340.dp),
        modifier = modifier.fillMaxSize().imePadding().runtimeListScrollEffects(topBarScroll),
        contentPadding = runtimeScrollContentPadding(
            scaffoldPadding,
            runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom),
        ),
        horizontalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
    ) {
        fullWidthItem(key = "profiles-header") {
            Column(verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeFilterChip(
                        selected = !isGroupsTab,
                        onClick = { setGroupsTab(false) },
                        label = { Text("Single-model Profiles (${models.size})") },
                        shape = RuntimeTheme.shapes.small,
                    )
                    RuntimeFilterChip(
                        selected = isGroupsTab,
                        onClick = { setGroupsTab(true) },
                        label = { Text("Failover Groups (${groups.size})") },
                        shape = RuntimeTheme.shapes.small,
                    )
                }
                RuntimeSectionTitle(if (isGroupsTab) "${groups.size} failover groups" else "${models.size} model profiles")
                RuntimeSearchBar(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth(),
                    placeholder = if (isGroupsTab) "Search group names or member models" else "Search profiles, Providers or models",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeFilterChip(!defaultOnly, { defaultOnly = false }, label = { Text("All") }, shape = RuntimeTheme.shapes.small)
                    RuntimeFilterChip(defaultOnly, { defaultOnly = true }, label = { Text("Global Default") }, shape = RuntimeTheme.shapes.small)
                }
            }
        }
        if (!isGroupsTab) {
            if (filteredModels.isEmpty()) {
                fullWidthItem(key = "profiles-empty") {
                    EmptyPanel(
                        RuntimeIconName.Model,
                        if (models.isEmpty()) "No model profiles" else "No matching profiles",
                        if (models.isEmpty()) "Tap Add, or import model config from the top right" else "Try other keywords, or switch to all profiles",
                    )
                }
            }
            items(filteredModels, key = { it.id }) { model ->
                ModelProfileCard(
                    model,
                    onEdit = { onEdit(model) },
                    onActivate = { onActivate(model.id) },
                    onDelete = { onDelete(model) },
                    onExport = { onExportSingle(model) },
                )
            }
        } else {
            if (filteredGroups.isEmpty()) {
                fullWidthItem(key = "groups-empty") {
                    EmptyPanel(
                        RuntimeIconName.Hub,
                        if (groups.isEmpty()) "No failover groups" else "No matching model groups",
                        if (groups.isEmpty()) "Tap + at the top right to arrange multiple models into a primary/backup auto-fallback chain" else "Try other keywords, or switch to All",
                    )
                }
            }
            items(filteredGroups, key = { "group-${it.id}" }) { group ->
                ModelGroupCard(
                    group = group,
                    modelsById = modelsById,
                    onEdit = { onEditGroup(group) },
                    onActivate = { onActivateGroup(group.id) },
                    onDelete = { onDeleteGroup(group) },
                )
            }
        }
    }
}

internal fun filterModelProfiles(models: List<AiModelEntity>, query: String, defaultOnly: Boolean): List<AiModelEntity> =
    models.filter { model ->
        (!defaultOnly || model.isActive) && (query.isBlank() || listOf(model.name, model.provider, model.model)
            .any { it.contains(query.trim(), ignoreCase = true) })
    }

internal fun filterModelGroups(
    groups: List<ModelGroup>,
    query: String,
    defaultOnly: Boolean,
    modelsById: Map<String, AiModelEntity>,
): List<ModelGroup> {
    val trimmed = query.trim()
    return groups.filter { group ->
        (!defaultOnly || group.isActive) && (trimmed.isBlank() ||
            group.name.contains(trimmed, ignoreCase = true) ||
            group.description.contains(trimmed, ignoreCase = true) ||
            group.members.any { m ->
                m.modelVariant?.contains(trimmed, ignoreCase = true) == true ||
                    modelsById[m.modelId]?.let { p ->
                        p.name.contains(trimmed, true) || p.provider.contains(trimmed, true) || p.model.contains(trimmed, true)
                    } == true
            })
    }
}
