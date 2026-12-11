package top.wkbin.taixu.ui.workflow

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import top.wkbin.taixu.ui.miuix.FilterChip
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.database.AiModelEntity
import top.wkbin.taixu.core.database.WorkflowScheduleEntity
import top.wkbin.taixu.core.model.workflow.WorkflowDefinition
import top.wkbin.taixu.core.model.workflow.WorkflowScheduleRepeat
import top.wkbin.taixu.harness.workflow.WorkflowScheduleRepository
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.RuntimeDropdownField
import top.wkbin.taixu.ui.components.RuntimeNumberPicker
/** 重复方式的展示文案（列表与对话框共用）。 */
fun scheduleRepeatLabel(entity: WorkflowScheduleEntity): String = when (WorkflowScheduleRepeat.valueOf(entity.repeatType)) {
    WorkflowScheduleRepeat.DAILY -> "Daily ${"%02d".format(entity.hour ?: 0)}:${"%02d".format(entity.minute ?: 0)}"
    WorkflowScheduleRepeat.INTERVAL -> "Every ${entity.intervalMinutes ?: WorkflowScheduleRepository.MIN_INTERVAL_MINUTES} min"
    WorkflowScheduleRepeat.ONCE -> "One-time · ${
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(entity.onceAtEpochMillis ?: 0L))
    }"
}

/**
 * 定时计划新建/编辑对话框：选工作流 + 重复方式（每天 HH:mm / 每 N 分钟 / 一次性时刻）+
 * 变量（KEY=VALUE 行式）+ 工作区 + 可选模型。变量与时刻在保存前做格式校验；
 * 编辑时保留原 id 与启用状态，避免 upsert 产生孤儿行。
 */
@Composable
fun WorkflowScheduleEditDialog(
    definitions: List<WorkflowDefinition>,
    models: List<AiModelEntity>,
    existing: WorkflowScheduleEntity?,
    onDismiss: () -> Unit,
    onSave: (WorkflowScheduleEntity) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var workflowId by remember { mutableStateOf(existing?.workflowId ?: definitions.firstOrNull()?.id.orEmpty()) }
    var repeat by remember {
        mutableStateOf(existing?.let { WorkflowScheduleRepeat.valueOf(it.repeatType) } ?: WorkflowScheduleRepeat.DAILY)
    }
    var hour by remember { mutableStateOf((existing?.hour ?: 9).toString()) }
    var minute by remember { mutableStateOf((existing?.minute ?: 0).toString()) }
    var intervalMinutes by remember {
        mutableStateOf((existing?.intervalMinutes ?: 60).toString())
    }
    var onceAt by remember {
        mutableStateOf(
            existing?.onceAtEpochMillis?.let {
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(it))
            }.orEmpty(),
        )
    }
    var variablesText by remember { mutableStateOf(formatVariables(existing?.variablesJson)) }
    var workspacePath by remember {
        mutableStateOf(existing?.workspacePath?.ifBlank { "/workspace" } ?: "/workspace")
    }
    var modelId by remember { mutableStateOf(existing?.modelId.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    RuntimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New schedule" else "Edit schedule") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                RuntimeFilledTextField(
                    value = name,
                    onValueChange = { name = it },
                    labelText = "Schedule name",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val workflowOptions = definitions.map { it.id to it.name }
                RuntimeDropdownField(
                    title = "Target Workflow",
                    items = workflowOptions.map { it.second }.ifEmpty { listOf("Please select") },
                    selectedIndex = workflowOptions.indexOfFirst { it.first == workflowId }.coerceAtLeast(0),
                    onSelectedIndexChange = { index -> workflowOptions.getOrNull(index)?.let { workflowId = it.first } },
                    enabled = workflowOptions.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = repeat == WorkflowScheduleRepeat.DAILY, onClick = { repeat = WorkflowScheduleRepeat.DAILY }, label = { Text("Daily") })
                    FilterChip(selected = repeat == WorkflowScheduleRepeat.INTERVAL, onClick = { repeat = WorkflowScheduleRepeat.INTERVAL }, label = { Text("Interval") })
                    FilterChip(selected = repeat == WorkflowScheduleRepeat.ONCE, onClick = { repeat = WorkflowScheduleRepeat.ONCE }, label = { Text("One-time") })
                }
                when (repeat) {
                    WorkflowScheduleRepeat.DAILY -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Hour", style = RuntimeTheme.typography.labelMedium)
                            RuntimeNumberPicker(
                                value = hour.toIntOrNull()?.coerceIn(0, 23) ?: 9,
                                onValueChange = { hour = it.toString() },
                                range = 0..23,
                                label = { "%02d".format(it) },
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Minute", style = RuntimeTheme.typography.labelMedium)
                            RuntimeNumberPicker(
                                value = minute.toIntOrNull()?.coerceIn(0, 59) ?: 0,
                                onValueChange = { minute = it.toString() },
                                range = 0..59,
                                label = { "%02d".format(it) },
                            )
                        }
                    }
                    WorkflowScheduleRepeat.INTERVAL -> RuntimeFilledTextField(
                        value = intervalMinutes, onValueChange = { intervalMinutes = it.filter(Char::isDigit).take(4) },
                        labelText = "Interval minutes (≥15)", singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    WorkflowScheduleRepeat.ONCE -> RuntimeFilledTextField(
                        value = onceAt, onValueChange = { onceAt = it },
                        labelText = "Trigger time (yyyy-MM-dd HH:mm)", singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                RuntimeFilledTextField(
                    value = variablesText,
                    onValueChange = { variablesText = it },
                    labelText = "Variables (one KEY=VALUE per line, optional)",
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = RuntimeTheme.typography.bodySmall.fontSize),
                )
                RuntimeFilledTextField(
                    value = workspacePath,
                    onValueChange = { workspacePath = it },
                    labelText = "Workspace path",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val modelOptions = listOf("" to "Global Default") + models.map { it.id to it.name }
                RuntimeDropdownField(
                    title = "Model (optional, uses global default)",
                    items = modelOptions.map { it.second },
                    selectedIndex = modelOptions.indexOfFirst { it.first == modelId }.coerceAtLeast(0),
                    onSelectedIndexChange = { index -> modelOptions.getOrNull(index)?.let { modelId = it.first } },
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = RuntimeTheme.colorScheme.error, style = RuntimeTheme.typography.bodySmall) }
            }
        },
        dismissButton = { RuntimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            RuntimeTextButton(
                onClick = {
                    val parsed = validateAndBuild(
                        existing = existing,
                        name = name, workflowId = workflowId, definitions = definitions,
                        repeat = repeat, hour = hour, minute = minute,
                        intervalMinutes = intervalMinutes, onceAt = onceAt,
                        variablesText = variablesText, workspacePath = workspacePath, modelId = modelId,
                    )
                    parsed.fold(
                        onSuccess = { onSave(it) },
                        onFailure = { error = it.message },
                    )
                },
            ) { Text("Save") }
        },
    )
}

private fun validateAndBuild(
    existing: WorkflowScheduleEntity?,
    name: String,
    workflowId: String,
    definitions: List<WorkflowDefinition>,
    repeat: WorkflowScheduleRepeat,
    hour: String,
    minute: String,
    intervalMinutes: String,
    onceAt: String,
    variablesText: String,
    workspacePath: String,
    modelId: String,
): Result<WorkflowScheduleEntity> {
    if (name.isBlank()) return Result.failure(IllegalArgumentException("Please enter a schedule name"))
    if (definitions.none { it.id == workflowId }) return Result.failure(IllegalArgumentException("Please select a target Workflow"))
    val variables = parseVariables(variablesText).fold(
        onSuccess = { it },
        onFailure = { return Result.failure(it) },
    )
    val now = System.currentTimeMillis()
    return when (repeat) {
        WorkflowScheduleRepeat.DAILY -> {
            val h = hour.toIntOrNull() ?: return Result.failure(IllegalArgumentException("Hour must be a number"))
            val m = minute.toIntOrNull() ?: return Result.failure(IllegalArgumentException("Minute must be a number"))
            if (h !in 0..23 || m !in 0..59) return Result.failure(IllegalArgumentException("Time out of range"))
            Result.success(buildEntity(existing, name, workflowId, repeat, h, m, null, null, variables, workspacePath, modelId, now))
        }
        WorkflowScheduleRepeat.INTERVAL -> {
            val minutes = intervalMinutes.toIntOrNull()
                ?: return Result.failure(IllegalArgumentException("Interval must be a number"))
            if (minutes < WorkflowScheduleRepository.MIN_INTERVAL_MINUTES) {
                return Result.failure(IllegalArgumentException("Interval must be at least ${WorkflowScheduleRepository.MIN_INTERVAL_MINUTES} minutes"))
            }
            Result.success(buildEntity(existing, name, workflowId, repeat, null, null, minutes, null, variables, workspacePath, modelId, now))
        }
        WorkflowScheduleRepeat.ONCE -> {
            val parser = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).apply { isLenient = false }
            val target = try {
                parser.parse(onceAt.trim())?.time
            } catch (_: ParseException) {
                null
            } ?: return Result.failure(IllegalArgumentException("Trigger time format should be yyyy-MM-dd HH:mm"))
            if (target <= now) return Result.failure(IllegalArgumentException("Trigger time must be later than now"))
            Result.success(buildEntity(existing, name, workflowId, repeat, null, null, null, target, variables, workspacePath, modelId, now))
        }
    }
}

private fun buildEntity(
    existing: WorkflowScheduleEntity?,
    name: String,
    workflowId: String,
    repeat: WorkflowScheduleRepeat,
    hour: Int?,
    minute: Int?,
    intervalMinutes: Int?,
    onceAtEpochMillis: Long?,
    variables: Map<String, String>,
    workspacePath: String,
    modelId: String,
    now: Long,
): WorkflowScheduleEntity = WorkflowScheduleEntity(
    id = existing?.id ?: "sched_${UUID.randomUUID().toString().take(12)}",
    workflowId = workflowId,
    name = name,
    enabled = existing?.enabled ?: true,
    repeatType = repeat.name,
    hour = hour,
    minute = minute,
    intervalMinutes = intervalMinutes,
    onceAtEpochMillis = onceAtEpochMillis,
    variablesJson = Json.encodeToString(variables),
    workspacePath = workspacePath,
    modelId = modelId.ifBlank { null },
    modelVariant = existing?.modelVariant,
    lastExecutionId = existing?.lastExecutionId,
    lastRunAt = existing?.lastRunAt,
    nextRunAt = existing?.nextRunAt,
    createdAt = existing?.createdAt ?: now,
)

private fun parseVariables(text: String): Result<Map<String, String>> {
    val map = linkedMapOf<String, String>()
    text.lines().forEach { raw ->
        val line = raw.trim().takeIf { it.isNotEmpty() } ?: return@forEach
        val index = line.indexOf('=')
        if (index <= 0) return Result.failure(IllegalArgumentException("Invalid variable line format: $line"))
        map[line.substring(0, index).trim()] = line.substring(index + 1).trim()
    }
    return Result.success(map)
}

private fun formatVariables(variablesJson: String?): String {
    if (variablesJson.isNullOrBlank()) return ""
    return runCatching {
        Json.decodeFromString<Map<String, String>>(variablesJson)
            .entries.joinToString("\n") { "${it.key}=${it.value}" }
    }.getOrDefault("")
}

