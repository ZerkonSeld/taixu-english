package top.wkbin.taixu.harness.plugins

import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.repository.BotScheduleRepository
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotSchedule
import top.wkbin.taixu.harness.bot.schedule.BotScheduleWakeup
import top.wkbin.taixu.harness.bot.schedule.CronSchedule

/**
 * 定时唤醒工具：把 5 段 Cron 指令写成 BotSchedule，由宿主 WorkManager 触发。
 *
 * 任何 Bot 都可以为自己排期；操作其他 Bot 的排期需要主控身份。
 */
fun botSchedulePlugin(
    botRepository: PersonaBotRepository,
    groupRepository: GroupChatRepository,
    scheduleRepository: BotScheduleRepository,
    wakeup: () -> BotScheduleWakeup?,
    logger: AppLogger,
): HarnessPlugin {
    val descriptor = botScheduleDescriptor()
    val scheduleSchema = pluginObjectSchema(
        required = listOf("cron", "instruction"),
        properties = mapOf(
            "cron" to pluginStringProperty("5-field Cron: minute hour day month weekday, e.g. 0 9 * * 1-5"),
            "instruction" to pluginStringProperty("Full instruction to execute when the time comes"),
            "bot_name" to pluginStringProperty("Target Bot name; defaults to the current Bot if omitted"),
            "group_id" to pluginStringProperty("Optional group chat ID; defaults to the group the target Bot is in if omitted"),
        ),
    )
    val listSchema = pluginObjectSchema(
        emptyList(),
        properties = mapOf(
            "all" to pluginBooleanProperty("The main Bot can set this to true to view schedules of all Bots"),
        ),
    )
    val cancelSchema = pluginObjectSchema(
        required = listOf("schedule_id"),
        properties = mapOf("schedule_id" to pluginStringProperty("Schedule ID, obtainable from list-schedules")),
    )
    return HarnessPlugin(
        descriptor = descriptor,
        tools = listOf(
            PluginTool(
                id = "schedule-task",
                description = "Create a recurring Task for a Bot (standard 5-field Cron). When the time comes, the Bot proactively executes it in the group chat and reports back.",
                schema = scheduleSchema,
            ) { request ->
                val caller = botRepository.getBotBySessionId(request.sessionId)
                    ?: return@PluginTool PluginToolOutput(false, "Only Bot Sessions can create scheduled Tasks")
                val cron = request.arguments["cron"]?.jsonPrimitive?.content.orEmpty().trim()
                val instruction = request.arguments["instruction"]?.jsonPrimitive?.content.orEmpty().trim()
                if (instruction.isBlank()) return@PluginTool PluginToolOutput(false, "Scheduled instruction cannot be empty")
                val cronError = CronSchedule.validate(cron)
                if (cronError != null) return@PluginTool PluginToolOutput(false, "Invalid Cron: $cronError")
                val targetName = request.arguments["bot_name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                val target = if (targetName == null || targetName.equals(caller.name, ignoreCase = true)) {
                    caller
                } else {
                    if (!caller.isMainBot) return@PluginTool PluginToolOutput(false, "Only the main Bot can schedule for other Bots")
                    botRepository.findBotByName(targetName)
                        ?: return@PluginTool PluginToolOutput(false, "No Bot named \"$targetName\" found")
                }
                val requestedGroupId = request.arguments["group_id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                val groupId = if (requestedGroupId == null) {
                    null
                } else {
                    val group = groupRepository.getGroup(requestedGroupId)
                        ?: return@PluginTool PluginToolOutput(false, "Group chat \"$requestedGroupId\" not found")
                    if (groupRepository.getMembers(group.id).none { it.id == target.id }) {
                        return@PluginTool PluginToolOutput(false, "${target.name} is not in group chat \"${group.name}\"")
                    }
                    group.id
                }
                val now = System.currentTimeMillis()
                val nextRunAt = CronSchedule.parse(cron).nextAfter(now)
                    ?: return@PluginTool PluginToolOutput(false, "This Cron has no trigger time within two years")
                val schedule = BotSchedule(
                    id = UUID.randomUUID().toString(),
                    botId = target.id,
                    groupId = groupId,
                    cron = cron,
                    instruction = instruction,
                    enabled = true,
                    nextRunAt = nextRunAt,
                    createdAt = now,
                )
                scheduleRepository.saveSchedule(schedule)
                runCatching { wakeup()?.request() }
                    .onFailure { logger.w("[BotSchedulePlugin] Failed to reschedule wake-up: ${it.message}", it) }
                PluginToolOutput(
                    true,
                    "⏰ Scheduled for ${target.name} (${schedule.id.take(8)}): $cron\nNext trigger: ${formatTime(nextRunAt)}",
                )
            },
            PluginTool(
                id = "list-schedules",
                description = "View a Bot's recurring Tasks and their next trigger times.",
                schema = listSchema,
            ) { request ->
                val caller = botRepository.getBotBySessionId(request.sessionId)
                    ?: return@PluginTool PluginToolOutput(false, "Only Bot Sessions can view schedules")
                val all = request.arguments["all"]?.jsonPrimitive?.booleanOrNull == true && caller.isMainBot
                val bots = if (all) botRepository.listBots() else listOf(caller)
                val lines = buildList {
                    bots.forEach { bot ->
                        val schedules = scheduleRepository.observeForBot(bot.id).first()
                        schedules.forEach { schedule ->
                            add(
                                "- ${schedule.id.take(8)} · ${bot.name} · ${schedule.cron} · " +
                                    "Next ${formatTime(schedule.nextRunAt)} · ${schedule.instruction.take(60)}",
                            )
                        }
                    }
                }
                PluginToolOutput(true, lines.joinToString("\n").ifBlank { "(no scheduled Tasks)" }.take(MAX_TOOL_CHARS))
            },
            PluginTool(
                id = "cancel-schedule",
                description = "Cancel a scheduled Task.",
                schema = cancelSchema,
            ) { request ->
                val caller = botRepository.getBotBySessionId(request.sessionId)
                    ?: return@PluginTool PluginToolOutput(false, "Only Bot Sessions can cancel schedules")
                val rawId = request.arguments["schedule_id"]?.jsonPrimitive?.content.orEmpty().trim()
                val schedule = findSchedule(rawId, caller, botRepository, scheduleRepository)
                    ?: return@PluginTool PluginToolOutput(false, "Schedule \"$rawId\" not found")
                if (schedule.botId != caller.id && !caller.isMainBot) {
                    return@PluginTool PluginToolOutput(false, "Only the main Bot can cancel other Bots' schedules")
                }
                scheduleRepository.deleteSchedule(schedule.id)
                runCatching { wakeup()?.request() }
                PluginToolOutput(true, "🗑️ Cancelled schedule ${schedule.id.take(8)}")
            },
        ),
    )
}

private fun formatTime(epochMillis: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(epochMillis))

private suspend fun findSchedule(
    rawId: String,
    caller: Bot,
    botRepository: PersonaBotRepository,
    scheduleRepository: BotScheduleRepository,
): BotSchedule? {
    scheduleRepository.getSchedule(rawId)?.let { return it }
    if (rawId.length < 8) return null
    val scope = if (caller.isMainBot) botRepository.listBots() else listOf(caller)
    scope.forEach { bot ->
        scheduleRepository.observeForBot(bot.id).first()
            .firstOrNull { it.id.startsWith(rawId) }
            ?.let { return it }
    }
    return null
}

private const val MAX_TOOL_CHARS = 8_000
