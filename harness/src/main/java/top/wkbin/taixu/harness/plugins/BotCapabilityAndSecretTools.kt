package top.wkbin.taixu.harness.plugins

import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.database.repository.BotSecretRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.BotInboxSource
import top.wkbin.taixu.harness.bot.BotCapabilityScope
import top.wkbin.taixu.harness.bot.inbox.BotInboxProjection
import top.wkbin.taixu.harness.mcp.McpManager

/**
 * 借鉴 DS-Bot 的能力包按需装卸与无明文密钥请求卡：
 * - `use-pack` / `drop-pack`：将处于清单（Catalog）档位的 MCP 能力包按会话挂载或卸载，避免常驻消耗上下文；
 * - `request-secret` / `list-secrets`：向用户发起安全填卡请求，凭据经环境变量 `$TAIXU_SECRET_<NAME>` 注入，模型永不可见明文。
 */
internal fun botCapabilityAndSecretTools(
    botRepository: PersonaBotRepository,
    capabilityScope: BotCapabilityScope?,
    mcpManager: McpManager?,
    secretRepository: BotSecretRepository?,
    inbox: BotInboxProjection?,
): List<PluginTool> {
    val packSchema = pluginObjectSchema(
        required = listOf("pack"),
        properties = mapOf(
            "pack" to pluginStringProperty("ID of the MCP capability pack to mount or unmount (from the capability manifest)"),
        ),
    )
    val secretReqSchema = pluginObjectSchema(
        required = listOf("name", "purpose"),
        properties = mapOf(
            "name" to pluginStringProperty("Uppercase environment variable suffix, e.g. GITHUB_TOKEN (automatically injected as TAIXU_SECRET_GITHUB_TOKEN)"),
            "purpose" to pluginStringProperty("Explain to the user the purpose and scope of this credential"),
            "only_this_bot" to pluginBooleanProperty("Whether to authorize only the current Bot (forced to true for private Bots)"),
        ),
    )
    return listOf(
        PluginTool(
            id = "use-pack",
            description = "Mount an MCP capability pack from the Catalog into the current session so its tools are available next round.",
            schema = packSchema,
        ) { request ->
            val scope = capabilityScope ?: return@PluginTool PluginToolOutput(false, "Capability scope not initialized")
            val pack = request.arguments["pack"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (pack.isEmpty()) return@PluginTool PluginToolOutput(false, "Please provide the pack name")
            val allowed = scope.allowedMcpServers(request.sessionId)
            if (allowed != null && pack.lowercase() !in allowed) {
                return@PluginTool PluginToolOutput(false, "The current Bot is not authorized to use capability pack \"$pack\"")
            }
            scope.mountCatalogPack(request.sessionId, pack)
            val cached = mcpManager?.cachedToolsOf(pack).orEmpty().ifEmpty {
                runCatching { mcpManager?.discoverServerTools(pack).orEmpty() }.getOrDefault(emptyList())
            }
            val names = cached.map { it.name }.take(24)
            val suffix = if (names.isEmpty()) "(Can continue calling via use_capability call)" else ", tools: ${names.joinToString(", ")}"
            PluginToolOutput(true, "✅ Mounted capability pack \"$pack\" in the current session$suffix")
        },
        PluginTool(
            id = "drop-pack",
            description = "Unmount a capability pack previously mounted via use-pack from the current session to free context budget.",
            schema = packSchema,
        ) { request ->
            val scope = capabilityScope ?: return@PluginTool PluginToolOutput(false, "Capability scope not initialized")
            val pack = request.arguments["pack"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (pack.isEmpty()) return@PluginTool PluginToolOutput(false, "Please provide the pack name")
            scope.unmountCatalogPack(request.sessionId, pack)
            PluginToolOutput(true, "✅ Unmounted capability pack \"$pack\" from the current session")
        },
        PluginTool(
            id = "request-secret",
            description = "When a task needs a third-party API Key / Token / passphrase, send the user a secure secret request card. Never ask for plaintext passwords in normal messages.",
            schema = secretReqSchema,
        ) { request ->
            val secrets = secretRepository ?: return@PluginTool PluginToolOutput(false, "Secret service not enabled")
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Only Bot sessions can request secrets")
            val rawName = request.arguments["name"]?.jsonPrimitive?.content.orEmpty()
            val purpose = request.arguments["purpose"]?.jsonPrimitive?.content.orEmpty()
            val privateOnly = caller.isPrivate || (request.arguments["only_this_bot"]?.jsonPrimitive?.booleanOrNull == true)
            runCatching {
                secrets.requestSecret(
                    name = rawName,
                    purpose = purpose,
                    requestedByBotId = caller.id,
                    privateOnly = privateOnly,
                )
            }.fold(
                onSuccess = { meta ->
                    val envVar = "${BotSecretRepository.ENV_PREFIX}${meta.name}"
                    if (meta.hasValue && (meta.scopeBotId == null && !caller.isPrivate || meta.scopeBotId == caller.id)) {
                        PluginToolOutput(
                            true,
                            "✅ Secret `$envVar` is ready and automatically injected into your command environment; read `\$$envVar` directly in the Shell, and never try to print or encode the plaintext.",
                        )
                    } else {
                        inbox?.admit(
                            botId = caller.id,
                            sourceKind = BotInboxSource.SECRET_REQUEST,
                            sourceId = meta.name,
                            reason = "Requesting secret ${meta.name}: ${meta.purpose}",
                            sessionId = request.sessionId,
                            priority = 2,
                        )
                        PluginToolOutput(
                            true,
                            "🔐 Sent a secret request card to the \"Pending\" inbox and the Bot details page (environment variable: `$envVar`). Ask the user to fill it in and save it in the secure card before continuing with the related commands.",
                        )
                    }
                },
                onFailure = { PluginToolOutput(false, "Secret request failed: ${it.message}") },
            )
        },
        PluginTool(
            id = "list-secrets",
            description = "List the secret environment variable names available to or requested by the current Bot and their status (no plaintext values included).",
            schema = pluginObjectSchema(emptyList(), emptyMap()),
        ) { request ->
            val secrets = secretRepository ?: return@PluginTool PluginToolOutput(false, "Secret service not enabled")
            val caller = botRepository.getBotBySessionId(request.sessionId)
                ?: return@PluginTool PluginToolOutput(false, "Only Bot sessions can view the secret list")
            val items = secrets.listForBot(caller.id, caller.isPrivate)
            if (items.isEmpty()) {
                PluginToolOutput(true, "(No secrets available yet; call request-secret when needed)")
            } else {
                val lines = items.joinToString("\n") { meta ->
                    val status = if (meta.hasValue) "Ready" else "Awaiting user input"
                    val scope = if (meta.scopeBotId != null) "This Bot only" else "Shared with public team"
                    "- ${BotSecretRepository.ENV_PREFIX}${meta.name} · $status · $scope · Purpose: ${meta.purpose}"
                }
                PluginToolOutput(true, lines)
            }
        },
    )
}
