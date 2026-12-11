package top.wkbin.taixu.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.harness.skill.PhoneSkillDisableReason
import top.wkbin.taixu.harness.skill.PhoneSkillRecord
import top.wkbin.taixu.harness.skill.PhoneSkillScript
import top.wkbin.taixu.harness.skill.PhoneSkillState
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun PhoneSkillsSection(
    skills: List<PhoneSkillRecord>,
    readBody: (String) -> String?,
    onAcceptDraft: (String) -> Unit,
    onDisable: (String) -> Unit,
    onRestore: (String) -> Unit,
    onDelete: (String) -> Unit,
    readScript: (String) -> PhoneSkillScript? = { null },
    onRenameParam: (String, String, String) -> Result<PhoneSkillScript> = { _, _, _ ->
        Result.failure(UnsupportedOperationException())
    },
    onExportBundleJson: (() -> Result<String>)? = null,
    onImportBundleJson: ((String) -> Result<String>)? = null,
) {
    val context = LocalContext.current
    var previewSkill by remember { mutableStateOf<Triple<PhoneSkillRecord, String, PhoneSkillScript?>?>(null) }
    var bundleNotice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null || onExportBundleJson == null) return@rememberLauncherForActivityResult
        onExportBundleJson()
            .onSuccess { jsonText ->
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(jsonText.toByteArray(Charsets.UTF_8)) }
                        ?: error("Unable to write to the selected file")
                }.onSuccess {
                    bundleNotice = "Exported sanitized phone Skill pack (with deterministic scripts)" to false
                }.onFailure { err ->
                    bundleNotice = (err.message ?: "Failed to export Skill pack") to true
                }
            }
            .onFailure { err -> bundleNotice = (err.message ?: "Failed to export Skill pack") to true }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || onImportBundleJson == null) return@rememberLauncherForActivityResult
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: error("Unable to read the selected Skill pack")
            onImportBundleJson(raw).getOrThrow()
        }.onSuccess { summary ->
            bundleNotice = summary to false
        }.onFailure { err ->
            bundleNotice = (err.message ?: "Failed to import Skill pack") to true
        }
    }

    previewSkill?.let { (record, body, script) ->
        PhoneSkillScriptDialog(
            record = record,
            body = body,
            initialScript = script,
            onRenameParam = { oldName, newName -> onRenameParam(record.name, oldName, newName) },
            onDismiss = { previewSkill = null },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RuntimeSectionTitle("Auto-learned Phone Skills (${skills.size})")
        if (onExportBundleJson != null || onImportBundleJson != null) {
            RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                onExportBundleJson?.let {
                    RuntimeOutlinedButton(
                        onClick = { exportLauncher.launch("taixu-phone-skills.json") },
                        enabled = skills.isNotEmpty(),
                    ) { Text("Export Skill Pack") }
                }
                onImportBundleJson?.let {
                    RuntimeOutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    ) { Text("Import Skill Pack") }
                }
            }
        }
        bundleNotice?.let { (msg, isErr) -> NoticeBanner(text = msg, isError = isErr) }
        if (skills.isEmpty()) {
            RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Text(
                    "After the virtual screen cleanly completes a task of 3+ consecutive successful steps, a reusable 5-section phone Skill card is automatically sanitized and drafted.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            skills.forEach { skill ->
                val compiledScript = remember(skill.name, skill.updatedAtMs) { readScript(skill.name) }
                PhoneSkillItemCard(
                    skill = skill,
                    scriptStepCount = compiledScript?.steps?.size,
                    onInspect = {
                        previewSkill = Triple(skill, readBody(skill.name) ?: "(content missing)", readScript(skill.name))
                    },
                    onAcceptDraft = { onAcceptDraft(skill.name) },
                    onDisable = { onDisable(skill.name) },
                    onRestore = { onRestore(skill.name) },
                    onDelete = { onDelete(skill.name) },
                )
            }
        }
    }
}

@Composable
private fun PhoneSkillItemCard(
    skill: PhoneSkillRecord,
    scriptStepCount: Int?,
    onInspect: () -> Unit,
    onAcceptDraft: () -> Unit,
    onDisable: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val badge = when (skill.state) {
        PhoneSkillState.DRAFT -> "Draft Pending Review"
        PhoneSkillState.TRIAL -> "On Trial"
        PhoneSkillState.TRUSTED -> "Frequent"
        PhoneSkillState.DISABLED -> if (skill.disableReason == PhoneSkillDisableReason.MISSES) {
            "Disabled · Repeated failures"
        } else {
            "Disabled"
        }
    }
    RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    skill.displayName,
                    modifier = Modifier.weight(1f),
                    style = RuntimeTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusBadge(badge)
                scriptStepCount?.let { count -> StatusBadge("Script ${count} steps") }
            }
            Text(
                skill.description,
                style = RuntimeTheme.typography.bodySmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val appText = skill.apps.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "Any App"
            Text(
                "$appText · Success ${skill.successCount} · Failed ${skill.missCount} · Skipped ${skill.voidCount}",
                style = RuntimeTheme.typography.labelSmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
            RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                RuntimeOutlinedButton(onClick = onInspect) { Text("View Steps") }
                when (skill.state) {
                    PhoneSkillState.DRAFT -> {
                        RuntimeButton(onClick = onAcceptDraft) { Text("Enable Trial") }
                        RuntimeTextButton(onClick = onDelete) { Text("Delete") }
                    }
                    PhoneSkillState.TRIAL, PhoneSkillState.TRUSTED -> {
                        RuntimeTextButton(onClick = onDisable) { Text("Disable") }
                    }
                    PhoneSkillState.DISABLED -> {
                        RuntimeButton(onClick = onRestore) { Text("Resume Trial") }
                        RuntimeTextButton(onClick = onDelete) { Text("Delete") }
                    }
                }
            }
        }
    }
}
