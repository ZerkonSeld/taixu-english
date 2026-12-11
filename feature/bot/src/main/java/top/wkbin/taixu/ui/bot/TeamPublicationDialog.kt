package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.model.bot.*
import top.wkbin.taixu.ui.components.*

@Composable
internal fun TeamPublicationDialog(group: BotMemberGroup, onDismiss: () -> Unit,
    loadImpact: suspend (String) -> List<TeamUpgradeImpact>, loadVersions: suspend (String) -> List<TeamPublishedVersion>,
    onPublish: suspend (String, Int, Set<String>) -> Int, onUpgrade: suspend (String, Int, Set<String>) -> Unit) {
    var impact by remember { mutableStateOf<List<TeamUpgradeImpact>>(emptyList()) }
    var versions by remember { mutableStateOf<List<TeamPublishedVersion>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by rememberSaveable(stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(emptySet()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(group.id, group.draftRevision, group.publishedVersion, refresh) {
        loaded = false
        try { impact = loadImpact(group.id); versions = loadVersions(group.id); loaded = true }
        catch (failure: Exception) { error = failure.message }
    }
    val latest = versions.firstOrNull()
    val changed = latest == null || latest.name != group.name || latest.memberIds != group.memberIds || latest.definition != group.definition
    val target = if (changed) group.publishedVersion + 1 else group.publishedVersion
    RuntimeAlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text("Publish team · ${group.name}") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (changed) "The draft will be published as v$target; published versions won't be overwritten." else "The current draft matches v$target; selected groups can be upgraded.")
            if (loaded && changed) {
                val before = latest?.memberIds.orEmpty().toSet()
                val after = group.memberIds.toSet()
                val oldRules = latest?.definition?.governance?.rules.orEmpty().associateBy { it.id }
                val newRules = group.definition?.governance?.rules.orEmpty().associateBy { it.id }
                Text("Members added ${(after - before).size}, removed ${(before - after).size}; review rules changed ${(oldRules.keys + newRules.keys).count { oldRules[it] != newRules[it] }}.", style = RuntimeTheme.typography.bodySmall)
            }
            Text("Choose the scope of this upgrade. Unselected groups stay on their current version; groups with unfinished tasks, results awaiting review or pending messages must finish their work, refresh, and then upgrade.", style = RuntimeTheme.typography.bodySmall)
            Text("After upgrading, old proposals must be resubmitted for review under the new team version; historical results are kept, and old tasks do not carry over across versions.", style = RuntimeTheme.typography.bodySmall)
            Text("Referenced by ${impact.size} groups · ${impact.sumOf { it.unfinishedTasks }} unfinished tasks · ${selected.size} groups selected")
            if (!loaded) Text("Reading release impact…")
            impact.forEach { row ->
                RuntimeCard(modifier = Modifier.fillMaxWidth()) {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("${row.name} · v${row.version ?: 0}")
                            Text(if (row.canUpgrade) "Can upgrade to v$target" else "Keep old version: ${row.unfinishedTasks} unfinished tasks, ${row.pendingWork} pending work items", style = RuntimeTheme.typography.bodySmall)
                        }
                        RuntimeSwitch(modifier = Modifier.testTag("upgrade-${row.groupId}").semantics { contentDescription = "Upgrade ${row.name}" }, checked = row.groupId in selected && row.canUpgrade,
                            enabled = loaded && !saving && row.canUpgrade && row.version != target,
                            onCheckedChange = { selected = if (it) selected + row.groupId else selected - row.groupId })
                    }
                }
            }
            RuntimeTextButton(enabled = !saving, onClick = { selected = emptySet(); refresh++ }) { Text("Refresh impact scope") }
            if (versions.isNotEmpty()) {
                Text("Release history", style = RuntimeTheme.typography.titleSmall)
                versions.forEach { Text("v${it.version} · ${it.memberIds.size} members · ${it.definition.governance.rules.size} review rules", style = RuntimeTheme.typography.bodySmall) }
            }
            error?.let { Text(it, color = RuntimeTheme.colorScheme.error) }
        }
    }, confirmButton = { RuntimeTextButton(enabled = loaded && !saving && group.definition != null && (changed || selected.isNotEmpty()), onClick = {
        saving = true
        scope.launch {
            try {
                // Recheck the selection in the transaction; a busy room rejects the whole publication.
                if (changed) onPublish(group.id, group.draftRevision, selected) else onUpgrade(group.id, target, selected)
                onDismiss()
            } catch (failure: Exception) { error = failure.message; selected = emptySet(); refresh++ }
            finally { saving = false }
        }
    }) { Text(if (saving) "Publishing…" else if (changed) "Publish v$target" else "Upgrade to v$target") } },
        dismissButton = { RuntimeTextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } })
}
