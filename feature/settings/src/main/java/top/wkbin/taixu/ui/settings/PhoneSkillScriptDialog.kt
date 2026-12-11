package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.harness.skill.PhoneSkillRecord
import top.wkbin.taixu.harness.skill.PhoneSkillScript
import top.wkbin.taixu.harness.skill.SkillPostcondition
import top.wkbin.taixu.harness.skill.SkillStepAction
import top.wkbin.taixu.ui.components.NoticeBanner
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import top.yukonga.miuix.kmp.squircle.squircleBackground

@Composable
internal fun PhoneSkillScriptDialog(
    record: PhoneSkillRecord,
    body: String,
    initialScript: PhoneSkillScript?,
    onRenameParam: (oldName: String, newName: String) -> Result<PhoneSkillScript>,
    onDismiss: () -> Unit,
) {
    var script by remember(record.name, initialScript) { mutableStateOf(initialScript) }
    var showMarkdown by remember(record.name) { mutableStateOf(initialScript == null) }
    var editingParam by remember(record.name) { mutableStateOf<String?>(null) }
    var newParamName by remember(record.name) { mutableStateOf("") }
    var feedback by remember(record.name) { mutableStateOf<Pair<String, Boolean>?>(null) }

    editingParam?.let { oldName ->
        RuntimeAlertDialog(
            onDismissRequest = { editingParam = null },
            title = { Text("Rename parameter \"$oldName\"", fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Only letters, digits or underscores (e.g. keyword, recipient); must not duplicate an existing parameter.",
                        style = RuntimeTheme.typography.bodySmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    RuntimeFilledTextField(
                        value = newParamName,
                        onValueChange = { newParamName = it },
                        modifier = Modifier.fillMaxWidth(),
                        labelText = resolveLegacyString("New parameter name"),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                RuntimeButton(
                    onClick = {
                        val trimmed = newParamName.trim()
                        onRenameParam(oldName, trimmed)
                            .onSuccess { updated ->
                                script = updated
                                editingParam = null
                                feedback = "Parameter renamed to $trimmed" to false
                            }
                            .onFailure { err ->
                                editingParam = null
                                feedback = (err.message ?: "Failed to rename parameter") to true
                            }
                    },
                    enabled = newParamName.isNotBlank(),
                ) { Text("Confirm") }
            },
            dismissButton = {
                RuntimeTextButton(onClick = { editingParam = null }) { Text("Cancel") }
            },
        )
    }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(record.displayName, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                script?.let { StatusBadge("Deterministic ${it.steps.size} steps") }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                feedback?.let { (msg, isError) -> NoticeBanner(text = msg, isError = isError) }
                val currentScript = script
                if (currentScript != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RuntimeOutlinedButton(
                            onClick = { showMarkdown = false },
                            enabled = showMarkdown,
                        ) { Text("Deterministic Script") }
                        RuntimeOutlinedButton(
                            onClick = { showMarkdown = true },
                            enabled = !showMarkdown,
                        ) { Text("Skill Documentation") }
                    }
                }
                if (currentScript == null || showMarkdown) {
                    Text(
                        body,
                        style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = RuntimeTheme.colorScheme.onSurface,
                    )
                } else {
                    if (currentScript.apps.isNotEmpty()) {
                        val appSummary = currentScript.apps.joinToString(" · ") { fp ->
                            if (fp.versionCode != null) "${fp.packageName} (v${fp.versionCode})" else fp.packageName
                        }
                        Text(
                            "Related apps: $appSummary",
                            style = RuntimeTheme.typography.labelSmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (currentScript.parameters.isNotEmpty()) {
                        Text(
                            "Bindable parameters (${currentScript.parameters.size})",
                            style = RuntimeTheme.typography.titleSmall,
                        )
                        currentScript.parameters.forEach { param ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .squircleBackground(RuntimeTheme.colorScheme.surfaceContainer, 12.dp)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "{{${param.name}}}",
                                        style = RuntimeTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    )
                                    if (param.label.isNotBlank()) {
                                        Text(
                                            param.label,
                                            style = RuntimeTheme.typography.bodySmall,
                                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                RuntimeTextButton(
                                    onClick = {
                                        newParamName = param.name
                                        editingParam = param.name
                                    },
                                ) { Text("Rename") }
                            }
                        }
                    }
                    Text("Compiled Steps & Post-checks", style = RuntimeTheme.typography.titleSmall)
                    currentScript.steps.forEachIndexed { index, step ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .squircleBackground(RuntimeTheme.colorScheme.surfaceContainer, 12.dp)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "${index + 1}. ${describeAction(step.action)}",
                                style = RuntimeTheme.typography.bodySmall,
                                color = RuntimeTheme.colorScheme.onSurface,
                            )
                            Text(
                                "Check: ${describeCondition(step.expect)} · Timeout ${step.timeoutMs}ms" +
                                    if (step.optional) " · Optional" else "",
                                style = RuntimeTheme.typography.labelSmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            RuntimeTextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun describeAction(action: SkillStepAction): String = when (action) {
    is SkillStepAction.Launch -> "Launch app ${action.packageName}"
    is SkillStepAction.Tap -> buildString {
        append(if (action.longPress) "Long press " else if (action.doubleTap) "Double tap " else "Tap ")
        append(action.selector.describe())
    }
    is SkillStepAction.TypeText ->
        "Type {{${action.paramName}}} into ${action.selector?.describe() ?: "current focus"}"
    is SkillStepAction.Key -> "Key ${action.key}"
    is SkillStepAction.Swipe -> "Swipe (${action.x1},${action.y1}) → (${action.x2},${action.y2})"
    is SkillStepAction.Wait -> "Wait ${action.durationMs}ms"
}

private fun describeCondition(condition: SkillPostcondition): String = when (condition) {
    is SkillPostcondition.AppForeground -> "Foreground app=${condition.packageName}"
    is SkillPostcondition.NodeExists -> "View appears(${condition.selector.describe()})"
    is SkillPostcondition.NodeGone -> "View disappears(${condition.selector.describe()})"
    is SkillPostcondition.TextEquals -> "Text=${condition.expectedText}"
    SkillPostcondition.ScreenChanged -> "Screen changed"
    is SkillPostcondition.AllOf -> "All of(${condition.conditions.size})"
    is SkillPostcondition.AnyOf -> "Any of(${condition.conditions.size})"
}
