package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.*
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.model.bot.*
import top.wkbin.taixu.feature.bot.R
import top.wkbin.taixu.harness.bot.market.GroupTeamTemplates
import top.wkbin.taixu.ui.components.*

@Composable
internal fun TeamTemplateDialog(onDismiss: () -> Unit,
    initialTemplateId: String? = null, onImport: suspend (String, String) -> Unit) {
    val initial = GroupTeamTemplates.all.firstOrNull { it.id == initialTemplateId } ?: GroupTeamTemplates.all.first()
    var selected by rememberSaveable { mutableStateOf(initial.id) }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val template = GroupTeamTemplates.all.single { it.id == selected }
    RuntimeAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.fbot_team_import)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.fbot_template_hint))
                GroupTeamTemplates.all.forEach { candidate ->
                    RuntimeCard(modifier = Modifier.fillMaxWidth(), onClick = {
                        if (!saving) { selected = candidate.id; name = candidate.name }
                    }) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text((if (selected == candidate.id) "✓ " else "") + candidate.name, style = RuntimeTheme.typography.titleSmall)
                            Text(candidate.description, style = RuntimeTheme.typography.bodySmall)
                        }
                    }
                }
                RuntimeFilledTextField(value = name, onValueChange = { name = it.take(40) },
                    labelText = "Team group name", modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !saving)
                val previewMembers = remember(template.id) { template.members.map { member ->
                    Bot(member.key, templateMemberName(member.key), member.role ?: "Team members", "", member.key,
                        sessionId = "preview:${member.key}", createdAt = 0, updatedAt = 0)
                } }
                val previewTeam = GroupTeam(template.adminKey, template.members.map { it.key }.toSet(),
                    template.members.mapNotNull { member -> member.supervisorKey?.let { member.key to it } }.toMap())
                Text("Template structure preview", style = RuntimeTheme.typography.titleSmall)
                TeamArchitectureGraph(previewTeam, GroupGovernance(template.rules), previewMembers)
                error?.let { Text(it, color = RuntimeTheme.colorScheme.error) }
            }
        },
        confirmButton = { RuntimeTextButton(enabled = !saving && name.isNotBlank(), onClick = {
            saving = true
            scope.launch {
                try { onImport(selected, name); onDismiss() } catch (failure: Exception) { error = failure.message }
                finally { saving = false }
            }
        }) { Text(stringResource(if (saving) R.string.fbot_template_importing else R.string.fbot_team_import)) } },
        dismissButton = { RuntimeTextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.fbot_cancel)) } },
    )
}

private fun templateMemberName(key: String): String = mapOf("taizi" to "Crown Prince", "zhongshu" to "Secretariat", "menxia" to "Chancellery",
    "shangshu" to "Department of State Affairs", "libu-hr" to "Ministry of Personnel", "hubu" to "Ministry of Revenue", "libu" to "Ministry of Rites", "bingbu" to "Ministry of War",
    "xingbu" to "Ministry of Justice", "gongbu" to "Ministry of Works", "chief" to "Delivery lead", "product" to "Product", "review" to "Test review",
    "lead" to "R&D coordination", "frontend" to "Frontend", "backend" to "Backend").getValue(key)
