package top.wkbin.taixu.harness.plugins

import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.harness.bot.BotAssignmentRuntime

internal fun independentAssignmentTools(
    bots: PersonaBotRepository,
    groups: GroupChatRepository,
    runtime: (() -> BotAssignmentRuntime)?,
): List<PluginTool> = listOf(
    PluginTool(
        id = "continue-assignment",
        description = "Add requirements to or continue the original Task's independent Session; while running it only queues and does not interrupt the current Tool. Additional requirements reopen the owning work batch, which reports back together once everything finishes. Keeps the Task ID, execution environment and history. Only usable by the original dispatcher.",
        schema = pluginObjectSchema(listOf("assignment_id", "instruction"), mapOf(
            "assignment_id" to pluginStringProperty("Original Task ID"),
            "instruction" to pluginStringProperty("Full additional requirements; when blocked, provide the missing information; when results await verification, first ask for read-only verification"),
            "request_id" to pluginStringProperty("Optional idempotency ID; reuse it when retrying the same requirement, content must not change"),
        )),
    ) { request ->
        val caller = bots.getBotBySessionId(request.sessionId) ?: return@PluginTool PluginToolOutput(false, "Unable to confirm the current Bot identity")
        val engine = runtime?.invoke() ?: return@PluginTool PluginToolOutput(false, "Task executor not initialized yet")
        val id = request.arguments["assignment_id"]?.jsonPrimitive?.content.orEmpty()
        val task = engine.taskForId(id) ?: return@PluginTool PluginToolOutput(false, "Task does not exist")
        if (!assignmentInSessionGroup(request.sessionId, task, bots) || !canManageAssignment(caller, task, groups)) return@PluginTool PluginToolOutput(false, DIRECT_REPORT_ONLY)
        val groupId = task.groupId ?: return@PluginTool PluginToolOutput(false, "Task has no group chat source")
        if (resolveGroup(caller, groupId, groups) == null) return@PluginTool PluginToolOutput(false, "You are not a member of this group")
        val instruction = request.arguments["instruction"]?.jsonPrimitive?.content.orEmpty()
        val key = request.arguments["request_id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val receipt = if (key == null) engine.continueTask(id, groupId, instruction) else engine.continueTask(id, groupId, instruction, key)
        val batchNote = task.batchId?.let { "; reports back together after all Tasks in the batch finish" }.orEmpty()
        PluginToolOutput(true, "Additional requirements durably accepted (Task $id, requirement $receipt$batchNote); they will be executed in order in the original Session.")
    },
    PluginTool(
        id = "report-assignment",
        description = "Record the real blocking reason and artifact paths for the current independent Task. For ordinary preferences, pick the recommended option yourself and continue; do not treat a plan or handoff as completion. This Tool does not immediately end the running turn.",
        schema = pluginObjectSchema(emptyList(), mapOf(
            "blocked_reason" to pluginStringProperty("Fill in only when truly unable to continue; omit to clear this turn's blocked flag"),
            "artifact_paths" to pluginStringArrayProperty("Actual artifact paths from this turn, for reporting only, not a substitute for acceptance", "File path"),
        )),
    ) { request ->
        val engine = runtime?.invoke() ?: return@PluginTool PluginToolOutput(false, "Task executor not initialized yet")
        val task = engine.taskForSession(request.sessionId) ?: return@PluginTool PluginToolOutput(false, "Only independent Task Sessions can record their own report")
        val groupId = task.groupId
        if (groupId == null || groups.getMembers(groupId).none { it.id == task.botId }) {
            return@PluginTool PluginToolOutput(false, "The executing member is no longer in the source group chat")
        }
        val reason = request.arguments["blocked_reason"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }?.take(4_000)
        val saved = engine.report(request.sessionId, reason, request.stringArray("artifact_paths").take(20))
        PluginToolOutput(saved, if (saved) "This turn's report has been recorded; output the real results, and the original dispatcher will review them after the turn ends." else "This turn has ended or been cancelled; report not modified")
    },
)
