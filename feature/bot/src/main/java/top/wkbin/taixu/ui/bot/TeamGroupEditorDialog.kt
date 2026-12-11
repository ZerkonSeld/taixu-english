package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.model.bot.*
import top.wkbin.taixu.ui.components.*
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun TeamGroupEditorDialog(group: BotMemberGroup, bots: List<Bot>, onDismiss: () -> Unit,
    onSave: suspend (BotMemberGroup) -> Unit) {
    val baseRevision = rememberSaveable(group.id) { group.draftRevision }
    var name by rememberSaveable(group.id) { mutableStateOf(group.name) }
    var selected by rememberSaveable(group.id, stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })) {
        mutableStateOf(group.memberIds.toSet())
    }
    var root by rememberSaveable(group.id) { mutableStateOf(group.definition?.adminBotId ?: group.memberIds.firstOrNull().orEmpty()) }
    var supervisors by rememberSaveable(group.id, stateSaver = SupervisorMapSaver) { mutableStateOf(group.definition?.supervisors.orEmpty()) }
    var rules by rememberSaveable(group.id, stateSaver = ReviewRulesSaver) { mutableStateOf(group.definition?.governance?.rules.orEmpty()) }
    var selectingRoot by rememberSaveable { mutableStateOf(false) }
    var editingManagement by rememberSaveable { mutableStateOf(false) }
    var selectedNode by rememberSaveable { mutableStateOf<String?>(null) }
    var editingReview by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val members = bots.filter { it.id in selected }
    val definition = BotTeamDefinition(root, supervisors.filter { it.key in selected && it.value in selected && it.key != root }, GroupGovernance(rules))
    val team = definition.team(selected)
    RuntimeAlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text("Create team group") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RuntimeFilledTextField(value = name, onValueChange = { name = it.take(40) },
 labelText = "Team name", enabled = !saving, modifier = Modifier.fillMaxWidth())
            Text("Changes are saved as a draft first and don't affect groups that use this team. Go back to the team list and use \"Publish & upgrade\" to choose the version and upgrade scope.", style = RuntimeTheme.typography.bodySmall)
            MemberSelection(bots = bots, selectedIds = selected, onSelectionChange = {
                selected = it
                if (root !in selected) root = bots.firstOrNull { bot -> bot.id in selected }?.id.orEmpty()
            })
            RuntimeTextButton(enabled = !saving && members.isNotEmpty(), onClick = { selectingRoot = true }) {
                Text("Team lead: ${members.firstOrNull { it.id == root }?.name ?: "Please select"}")
            }
            if (root in selected) {
                Text("Organization & review structure", style = RuntimeTheme.typography.titleMedium)
                TeamArchitectureGraph(team, definition.governance, members, editable = !saving) { id ->
                    if (id == root) selectingRoot = true else { selectedNode = id; editingManagement = true }
                }
                RuntimeActionRow() {
                    RuntimeTextButton(enabled = !saving, onClick = { selectedNode = null; editingManagement = true }) { Text("Edit management relations") }
                    RuntimeTextButton(enabled = !saving, onClick = { editingReview = true }) { Text("Edit review rules") }
                }
            }
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error) }
        }
    }, confirmButton = {
        RuntimeTextButton(enabled = !saving && name.isNotBlank() && root in selected, onClick = {
            saving = true
            scope.launch {
                try {
                    definition.validate(selected)
                    onSave(group.copy(draftRevision = baseRevision, name = name.trim(), memberIds = bots.filter { it.id in selected }.map { it.id }, definition = definition))
                } catch (failure: Exception) { error = failure.message }
                finally { saving = false }
            }
        }) { Text(if (saving) "Saving…" else "Save draft") }
    }, dismissButton = { RuntimeTextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } })
    if (selectingRoot) RuntimeAlertDialog(onDismissRequest = { selectingRoot = false }, title = { Text("Choose team lead") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            members.forEach { member -> RuntimeTextButton(onClick = { root = member.id; selectingRoot = false }) { Text(member.name) } }
        }
    }, confirmButton = { RuntimeTextButton(onClick = { selectingRoot = false }) { Text("Cancel") } })
    if (editingManagement) GroupTeamDialog(team, members, { editingManagement = false },
        governance = definition.governance, initialMemberId = selectedNode) { supervisors = it }
    if (editingReview) GroupGovernanceDialog(definition.governance, team, members, emptyList(), { editingReview = false }) { rules = it.rules }
}

internal val SupervisorMapSaver = listSaver<Map<String, String>, String>(
    save = { it.entries.flatMap { entry -> listOf(entry.key, entry.value) } },
    restore = { it.chunked(2).associate { entry -> entry[0] to entry[1] } },
)
