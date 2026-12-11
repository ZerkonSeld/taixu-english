package top.wkbin.taixu.harness.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.harness.bot.BotModelManager

/** All members can inspect saved models and change only their own binding. Identity comes from storage. */
internal fun botModelTools(bots: PersonaBotRepository, manager: BotModelManager?): List<PluginTool> = listOf(
    PluginTool(
        id = "list-models",
        description = "Page through added Providers; pass profile_id to page through all concrete Models of that profile. Available to all members; credentials are not returned.",
        schema = pluginObjectSchema(emptyList(), mapOf(
            "profile_id" to pluginStringProperty("Optional Provider profile ID; omit to list Providers, set to list that profile's Models"),
            "offset" to pluginIntegerProperty("Page offset, default 0", 0, 100_000),
            "limit" to pluginIntegerProperty("Max items per page, default 20", 1, 50),
        )),
    ) { request ->
        val bot = bots.getBotBySessionId(request.sessionId)
            ?: return@PluginTool PluginToolOutput(false, "The current Session does not belong to a team member")
        val service = manager ?: return@PluginTool PluginToolOutput(false, "Model manager not initialized")
        val rows = service.catalog()
        val profileId = request.arguments["profile_id"]?.jsonPrimitive?.contentOrNull
        val profile = profileId?.let { id -> rows.firstOrNull { it.id == id } }
        if (profileId != null && profile == null) return@PluginTool PluginToolOutput(false, "Provider profile does not exist")
        val offset = (request.arguments["offset"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, 100_000)
        val limit = (request.arguments["limit"]?.jsonPrimitive?.intOrNull ?: 20).coerceIn(1, 50)
        val lines = if (profile != null) {
            profile.model.split(',').map(String::trim).filter(String::isNotBlank).distinct().map { "model=$it" }
        } else rows.map { item ->
            val variants = item.model.split(',').map(String::trim).filter(String::isNotBlank)
            "profile_id=${item.id} · ${item.name} · provider=${item.provider} · models=${variants.take(5).joinToString()} · model_count=${variants.size}"
        }
        PluginToolOutput(true, buildString {
            appendLine("Current member: ${bot.name}; profile_id=${bot.modelId ?: "default"}; model=${bot.modelVariant ?: "profile default"}")
            appendLine(if (bot.allowModelSelection) "Self-switching Models is allowed; changes affect your own private chats, all group chats and independent Tasks." else "Model is locked; only the user can allow self-switching in member details.")
            if (profile != null) appendLine("Provider profile: ${profile.id} · ${profile.name} · ${profile.provider}")
            var consumed = 0
            for (line in lines.drop(offset).take(limit)) {
                if (length + line.length > BOT_TOOL_MAX_CHARS - 250) break
                appendLine(line)
                consumed++
            }
            appendLine("offset=$offset · total=${lines.size}")
            if (offset + consumed < lines.size) {
                appendLine(if (consumed == 0) "This entry is too long to show in full; view it in member settings" else "next_offset=${offset + consumed}")
            }
            if (profile == null) appendLine("Pass profile_id to see all Models of that Provider; when there is more than one page pass next_offset to continue.")
        })
    },
    PluginTool(
        id = "select-model",
        description = "Only after the user enables self-switching: choose a Model for yourself, effective from the next request; affects your own private chats, all group chats and independent Tasks. Omit profile_id to follow the global default. Does not change other members or the globally active Model.",
        schema = pluginObjectSchema(emptyList(), mapOf(
            "profile_id" to pluginStringProperty("Provider profile ID returned by list-models; omit to restore default"),
            "model" to pluginStringProperty("Concrete Model name added under that profile; omit to use the profile's default Model"),
        )),
    ) { request ->
        val bot = bots.getBotBySessionId(request.sessionId)
            ?: return@PluginTool PluginToolOutput(false, "The current Session does not belong to a team member")
        val service = manager ?: return@PluginTool PluginToolOutput(false, "Model manager not initialized")
        try {
            val selected = service.select(bot.id, request.arguments["profile_id"]?.jsonPrimitive?.contentOrNull,
                request.arguments["model"]?.jsonPrimitive?.contentOrNull)
            PluginToolOutput(true, "Selected ${selected.modelId ?: "default"} / ${selected.modelVariant ?: "profile default"} for ${selected.name}; effective from the next Model request")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PluginToolOutput(false, "Model selection failed: ${failure.message}")
        }
    },
)
