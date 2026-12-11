package top.wkbin.taixu.harness.directory

import kotlinx.serialization.json.JsonObject
import top.wkbin.taixu.core.model.McpConnectionState
import top.wkbin.taixu.core.model.McpToolAnnotations
import top.wkbin.taixu.harness.JsonArgs
import top.wkbin.taixu.harness.bot.BotCapabilityScope
import top.wkbin.taixu.harness.bot.BotCookieSlotManager
import top.wkbin.taixu.harness.core.CapabilitySearchRanker
import top.wkbin.taixu.harness.core.McpLifecycleDiagnostics
import top.wkbin.taixu.harness.mcp.McpManager
import top.wkbin.taixu.harness.mcp.McpToolCallPolicy
import top.wkbin.taixu.harness.plugins.HarnessPluginRegistry
import top.wkbin.taixu.harness.plugins.PluginToolRequest

/**
 * use_capability 统一代理的分发器（自 ToolExecutor 零增长迁出，对齐 Reasonix 的代理入口）：
 * - list：列出已启用的 MCP 服务与内置宿主能力域，**不启动任何服务器进程**；
 * - inspect：server="host" 返回目录清单（零进程、零缓存依赖）；其余服务查看工具清单与参数
 *   （缓存为空时按需发现一次——模型必须拿到完整清单才能构造 call）；
 * - call：server="host" 走 [HostCapabilityDirectory] 展平后进入与直接 host 调用完全相同的
 *   执行路径（审批已在 ToolExecutor 入口按同一矩阵完成）；其余按 (server, tool) 交给
 *   MCP 管理器执行（未连接的服务在此按需启动并发现）；
 * - decline：模型显式放弃某能力，确认即回。
 *
 * 宿主域调用不依赖 MCP 管理器：目录是纯静态事实源，inspect/call 全部本地完成。
 */
class CapabilityToolRouter(
    private val mcpManager: McpManager?,
    /** 嵌套记录脱敏（调用方注入 SecretRedactor；目录层保持纯净）。 */
    private val argRedactor: (String) -> String = { it },
    private val plugins: HarnessPluginRegistry? = null,
    /** 按工具策略过滤模型可见面并在执行前拒绝已禁用工具。 */
    private val toolPolicy: McpToolCallPolicy? = null,
    /** Bot 级能力白名单：设置后非白名单 MCP 服务在 list/inspect/call 一律拒绝。 */
    private val capabilityScope: BotCapabilityScope? = null,
    private val cookieSlotManager: BotCookieSlotManager? = null,
    private val virtualScreenEnabled: suspend () -> Boolean = { true },
    /** 宿主执行通道：与直接 host 调用共用同一 executeHost（含输出上限与截图 metadata 附带）。 */
    private val hostExecutor: suspend (JsonObject, String?, String, MutableMap<String, String>) -> Pair<Boolean, String>,
) {
    suspend fun execute(
        args: JsonObject,
        workspace: String,
        parentToolCallId: String?,
        operationId: String?,
        sessionId: String,
        metadata: MutableMap<String, String>,
        scriptCall: (suspend (String, String, JsonObject) -> Pair<Boolean, String>)? = null,
    ): Pair<Boolean, String> {
        val action = args.stringArg("action")?.lowercase().orEmpty()
        return when (action) {
            "list" -> listCapabilities(args, sessionId)
            "inspect" -> inspect(args, sessionId)
            "call" -> call(args, workspace, parentToolCallId, operationId, sessionId, metadata)
            "decline" -> {
                val serverId = args.stringArg("server").orEmpty().trim()
                val tool = args.stringArg("tool").orEmpty().trim()
                true to "Noted: will no longer try ${if (serverId.isNotBlank()) "$serverId." else ""}$tool. Complete the task another way or explain the obstacle to the user."
            }
            "script" -> script(args, scriptCall)
            else -> false to "action must be one of list / inspect / call / decline / script"
        }
    }

    /**
     * codemode 脚本动作：模型写 JS，脚本内 capability.call(server, tool, args) 批量/循环/条件
     * 调用能力域。每条内层调用经调用方注入的受控入口走完整校验、审批、
     * 嵌套留痕与脱敏——脚本是编排层，不是绕过审批的通道。
     */
    private suspend fun script(
        args: JsonObject,
        scriptCall: (suspend (String, String, JsonObject) -> Pair<Boolean, String>)?,
    ): Pair<Boolean, String> {
        val dispatch = scriptCall ?: return false to "Controlled script execution entry not initialized; this call was not executed."
        val code = args.stringArg("code").orEmpty()
        if (code.isBlank()) return false to "script requires a code parameter (JS script; global object capability.call(server, tool, args) returns {ok, output})"
        val timeoutMs = args.stringArg("timeout_seconds")?.trim()?.toLongOrNull()
            ?.coerceIn(1, CapabilityScriptRunner.MAX_TIMEOUT_SECONDS)?.times(1000)
            ?: CapabilityScriptRunner.DEFAULT_TIMEOUT_MS
        val runner = CapabilityScriptRunner(argRedactor, dispatch)
        return runner.execute(code, timeoutMs)
    }

    private suspend fun listCapabilities(args: JsonObject, sessionId: String): Pair<Boolean, String> {
        // Bot 能力白名单：只列出该 Bot 可用的 MCP 服务，让模型一开始就看到正确的可用面。
        val allowed = capabilityScope?.allowedMcpServers(sessionId)
        val summaries = mcpManager?.enabledServerSummaries().orEmpty()
            .filter { allowed == null || it.id.lowercase() in allowed || it.name.lowercase() in allowed }
            .map { summary ->
                val allowedTools = capabilityScope?.allowedMcpTools(sessionId, summary.id)
                if (allowedTools == null) summary else {
                    val cached = mcpManager?.cachedToolsOf(summary.id).orEmpty()
                    val enabled = toolPolicy?.filterEnabled(summary.id, cached) ?: cached
                    summary.copy(cachedToolCount = enabled.count { it.name in allowedTools })
                }
            }
        val query = args.stringArg("query")
        if (query != null) {
            val maxResults = JsonArgs.optionalLong(
                args, "max_results",
                CapabilitySearchRanker.DEFAULT_MAX_RESULTS.toLong(), 1L,
                CapabilitySearchRanker.MAX_RESULTS_CAP.toLong(),
            ).toInt()
            return true to CapabilityDiscoverySearch.searchAcrossDomains(
                query, maxResults, sessionId, summaries, mcpManager, plugins, toolPolicy, capabilityScope,
            )
        }
        val hostLine = HostCapabilityDirectory.listSummaryLine(virtualScreenEnabled())
        val pluginLines = plugins?.summaries().orEmpty()
        if (summaries.isEmpty()) {
            return true to buildString {
                appendLine("Available capability domains:")
                appendLine(hostLine)
                if (pluginLines.isNotEmpty()) appendLine(pluginLines)
                append("No MCP services enabled. Enable built-in capabilities or add custom services in \"Settings → MCP Plugins & Protocol Ecosystem\".")
            }
        }
        val degradedBanner = CapabilityDiscoverySearch.buildDegradedBanner(summaries, mcpManager)
        return true to buildString {
            appendLine("Available capability domains (MCP services not yet connected start automatically and discover Tools on the first call):")
            appendLine(hostLine)
            if (pluginLines.isNotEmpty()) appendLine(pluginLines)
            summaries.forEach { summary ->
                appendLine(
                    "- ${summary.id} · ${summary.name} · ${summary.cachedToolCount} Tools cached · " +
                        when (summary.processState) {
                            McpConnectionState.SLEEPING -> "Ready (sleeping)"
                            McpConnectionState.WAKING -> "Waking up"
                            McpConnectionState.OFFLINE -> "process offline"
                            else -> if (summary.connected) "Tool directory ready" else "no Tools discovered"
                        },
                )
            }
            if (degradedBanner != null) appendLine(degradedBanner)
            append("Use inspect to view a capability domain's Tool list and params (optionally with query to filter by keyword), and call to invoke.")
        }
    }

    private suspend fun inspect(args: JsonObject, sessionId: String): Pair<Boolean, String> {
        val serverId = args.stringArg("server")?.trim().orEmpty()
        if (serverId.isBlank()) return false to "inspect requires a server parameter (use list first to see available capability domain ids)"
        if (serverId.startsWith("plugin.")) return plugins?.inspect(serverId, sessionId) ?: (false to "Plugin directory not initialized")
        if (serverId.lowercase() == HostCapabilityDirectory.SERVER_ID) {
            return true to HostCapabilityDirectory.inspectListing(virtualScreenEnabled())
        }
        capabilityDenied(sessionId, serverId)?.let { return false to it }
        val manager = mcpManager ?: return false to "MCP manager not initialized"
        // 缓存为空 = 服务尚未连接过：按需发现一次（唯一会拉起进程的 inspect 场景——
        // 模型无从得知未连接服务的工具名，必须给它完整清单才能构造 call）
        var tools = manager.cachedToolsOf(serverId)
        if (tools.isEmpty()) {
            tools = manager.discoverServerTools(serverId)
        }
        if (tools.isEmpty()) {
            val lastError = manager.lastErrorForCall(serverId)
            val diagnosis = McpLifecycleDiagnostics.diagnoseError(lastError)
            return false to "MCP[$serverId] Tool discovery failed or service unavailable [phase=${diagnosis.phase.wireName}, recoverable=${diagnosis.recoverable}]" +
                "${lastError?.let { ": $it" } ?: " (not enabled or does not exist)"}. ${diagnosis.guidance}"
        }
        val visibleTools = (toolPolicy?.filterEnabled(serverId, tools) ?: tools).filter {
            capabilityScope?.allowsTool(sessionId, serverId, it.name) != false
        }
        if (visibleTools.isEmpty()) {
            return false to "MCP[$serverId] has no Tools that are enabled and authorized for the current Bot; check MCP settings and the Bot capability library."
        }
        val query = args.stringArg("query")
        val maxResults = JsonArgs.optionalLong(
            args, "max_results",
            CapabilitySearchRanker.MAX_RESULTS_CAP.toLong(), 1L,
            CapabilitySearchRanker.MAX_RESULTS_CAP.toLong(),
        ).toInt()
        val matchedTools = CapabilityDiscoverySearch.filterInspectTools(visibleTools, query, maxResults)
        if (matchedTools.isEmpty()) {
            return true to "MCP[$serverId] has ${visibleTools.size} Tools enabled, but none match keyword \"$query\"; remove query to see the full list."
        }
        val rendered = matchedTools.joinToString("\n\n") { tool ->
            buildString {
                appendLine("### ${tool.name}")
                if (tool.description.isNotBlank()) appendLine(tool.description.trim().take(400))
                if (tool.parametersJson.isNotBlank() && tool.parametersJson != "{}") {
                    appendLine("Params: ${tool.parametersJson.take(1200)}")
                }
            }
        }
        val body = if (rendered.length > MAX_INSPECT_CHARS) {
            rendered.take(MAX_INSPECT_CHARS) + "\n…[list too long, truncated; call directly by known Tool name]"
        } else {
            rendered
        }
        val countNote = if (query != null) "${matchedTools.size}/${visibleTools.size} matched" else "${visibleTools.size}"
        return true to "MCP[$serverId] Tool list ($countNote):\n$body"
    }

    /**
     * call：内层工具经 [NestedCalls] 留下有界审计记录（参数/错误脱敏后入库 metadata，
     * 结果正文不重复存储）。被目录拒绝的尝试记为 blocked——"试图做什么"本身就是审计事实。
     */
    private suspend fun call(
        args: JsonObject,
        workspace: String,
        parentToolCallId: String?,
        operationId: String?,
        sessionId: String,
        metadata: MutableMap<String, String>,
    ): Pair<Boolean, String> {
        val serverId = args.stringArg("server")?.trim().orEmpty()
        val tool = args.stringArg("tool")?.trim().orEmpty()
        if (serverId.isBlank() || tool.isBlank()) {
            return false to "call requires server and tool parameters (inspect first to see available Tool names and params)"
        }
        val callArgs = args["arguments"] as? JsonObject ?: JsonObject(emptyMap())
        return invokeCapability(serverId, tool, callArgs, workspace, parentToolCallId, operationId, sessionId, metadata)
    }

    /**
     * 内层能力调用核心：host deferred 校验 / MCP 分派 + 有界嵌套留痕。
     * 直接 call 与 codemode 脚本共用——审批与留痕语义不因编排形态改变。
     */
    internal suspend fun invokeCapability(
        serverId: String,
        tool: String,
        callArgs: JsonObject,
        workspace: String,
        parentToolCallId: String?,
        operationId: String?,
        sessionId: String,
        metadata: MutableMap<String, String>,
    ): Pair<Boolean, String> {
        val logicalName = "${serverId.lowercase()}.$tool"
        val startedAt = System.currentTimeMillis()

        val outcome: Pair<Boolean, String> = if (serverId.lowercase() == HostCapabilityDirectory.SERVER_ID) {
            val deferred = HostCapabilityDirectory.deferredAction(tool)
            val blockedByToggle = HostCapabilityDirectory.isVirtualScreenAction(tool) && !virtualScreenEnabled()
            if (deferred == null || HostCapabilityDirectory.isHidden(tool) || blockedByToggle) {
                val reason = when {
                    blockedByToggle -> "Virtual display clone is disabled in Settings; enable it in Settings → Phone operation Model and try again."
                    HostCapabilityDirectory.isHidden(tool) -> "Tool \"$tool\" is disabled in the current build."
                    else -> "The Host capability domain has no Tool \"$tool\". Use inspect to view the host domain's available list; " +
                        "For high-frequency query actions (status/logcat/screen_click etc.), call the host tool directly."
                }
                NestedCalls.append(
                    metadata, parentToolCallId, logicalName, NestedCalls.STATUS_BLOCKED,
                    System.currentTimeMillis() - startedAt, callArgs.toString(), reason, argRedactor,
                )
                return false to reason
            }
            hostExecutor(HostCapabilityDirectory.flattenHostArgs(tool, callArgs), operationId, sessionId, metadata)
        } else if (serverId.startsWith("plugin.")) {
            plugins?.call(serverId, tool, PluginToolRequest(callArgs, sessionId, workspace, operationId))
                ?: (false to "Plugin directory not initialized")
        } else {
            val manager = mcpManager ?: run {
                val reason = "MCP manager not initialized"
                NestedCalls.append(
                    metadata, parentToolCallId, logicalName, NestedCalls.STATUS_BLOCKED,
                    System.currentTimeMillis() - startedAt, callArgs.toString(), reason, argRedactor,
                )
                return false to reason
            }
            capabilityDenied(sessionId, serverId, tool)?.let { reason ->
                NestedCalls.append(
                    metadata, parentToolCallId, logicalName, NestedCalls.STATUS_BLOCKED,
                    System.currentTimeMillis() - startedAt, callArgs.toString(), reason, argRedactor,
                )
                return false to reason
            }
            if (toolPolicy?.policyFor(serverId, tool)?.enabled == false) {
                val reason = "MCP[$serverId] tool \"$tool\" is disabled in Settings; this call was not executed. Use another capability or ask the user to re-enable it."
                NestedCalls.append(
                    metadata, parentToolCallId, logicalName, NestedCalls.STATUS_BLOCKED,
                    System.currentTimeMillis() - startedAt, callArgs.toString(), reason, argRedactor,
                )
                return false to reason
            }
            val execCall: suspend () -> Pair<Boolean, String> = {
                manager.executeCapabilityTool(serverId, tool, callArgs, workspace) { resolved ->
                    capabilityScope?.allowsTool(sessionId, resolved.serverId, resolved.name) != false
                }
            }
            if (cookieSlotManager != null) {
                cookieSlotManager.withSessionBrowserSlot(sessionId, serverId, callArgs, execCall)
            } else {
                execCall()
            }
        }

        NestedCalls.append(
            metadata = metadata,
            parentToolCallId = parentToolCallId,
            name = logicalName,
            status = if (outcome.first) NestedCalls.STATUS_OK else NestedCalls.STATUS_ERROR,
            durationMs = System.currentTimeMillis() - startedAt,
            arguments = callArgs.toString(),
            error = if (outcome.first) null else outcome.second,
            redact = argRedactor,
        )
        return outcome
    }

    /** Bot 能力白名单判定：非 null 返回值即拒绝原因。宿主与插件域不受白名单约束。 */
    private suspend fun capabilityDenied(sessionId: String, serverId: String, tool: String? = null): String? {
        if (tool != null && capabilityScope?.allowsTool(sessionId, serverId, tool) == false) {
            return "MCP[$serverId] tool \"$tool\" is not within the current Bot's effective authorization; this call was not executed."
        }
        val allowed = capabilityScope?.allowedMcpServers(sessionId) ?: return null
        if (serverId.lowercase() in allowed) return null
        return "MCP[$serverId] is not in the current Bot's capability whitelist; this call was not executed." +
            "First use list to see available capability domains; if this service is needed, ask the user to add it in the capability library on the Bot details page."
    }
}

/** 本文件内共享的字符串参数读取：复用 [JsonArgs]，去首尾空白，空串视作缺省。 */
private fun JsonObject.stringArg(key: String): String? =
    JsonArgs.optionalString(this, key)?.trim()?.takeIf { it.isNotEmpty() }

/** inspect 清单输出上限：超出截断并指引直接 call。 */
private const val MAX_INSPECT_CHARS = 16_000

/**
 * 从 MCP 缓存解析审批注解：use_capability(call) 按 (server, tool) 查缓存；
 * legacy mcp__<server>__<tool> 直接名按名段解析。未缓存（服务尚未连接）或解析
 * 失败一律返回 null——保守不升级，绝不臆造注解。
 */
suspend fun McpManager?.annotationsForCall(args: JsonObject, rawToolName: String?): McpToolAnnotations? {
    val manager = this ?: return null
    val server: String
    val tool: String
    if (rawToolName == "use_capability") {
        if (args.stringArg("action")?.lowercase() != "call") return null
        server = args.stringArg("server")?.trim().orEmpty()
        tool = args.stringArg("tool")?.trim().orEmpty()
    } else {
        // legacy 兼容路径：mcp__<server 段>__<tool>（编码名含 hash 尾段，取中段足够）
        val parts = rawToolName?.split("__").orEmpty()
        if (parts.size < 3 || parts[0] != "mcp") return null
        server = parts[1]
        tool = parts[2]
    }
    if (server.isBlank() || tool.isBlank()) return null
    return manager.cachedToolsOf(server).firstOrNull { it.name == tool }?.annotations
}
