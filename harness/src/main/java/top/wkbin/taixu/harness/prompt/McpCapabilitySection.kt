package top.wkbin.taixu.harness.prompt

import kotlinx.coroutines.flow.first
import top.wkbin.taixu.core.database.McpServerRepository
import top.wkbin.taixu.core.model.BuiltinMcpPresets
import top.wkbin.taixu.harness.ToolCallMode
import top.wkbin.taixu.core.model.withInstalledComponents

/**
 * MCP 能力引导章节（use_capability 代理形态）。
 *
 * 从 SystemPromptBuilder 抽出：该文件已触及架构棘轮基线，章节本身是「纯渲染」，
 * 只依赖设置库的启用服务清单，与宿主类的其余状态无耦合。
 *
 * - MCP 工具 schema 不在本轮 tools 列表里，模型经 use_capability 的
 *   list/inspect 发现能力、call 调用（未连接的服务在调用时自动启动）；
 * - 内置能力保留「使用时机」引导（何时该想到用某个能力）；
 * - 未启用 / 未安装的内置能力按「使用时机」引导请求授权或安装，在此之前不得绕过或模拟。
 *
 * 数据源是设置库的启用服务清单（零发现、零进程启动）——服务增删只在
 * 用户显式操作时变化，属于既定的缓存重置事件。
 */
internal suspend fun buildMcpCapabilitySection(
    mcpServerRepository: McpServerRepository,
    toolCallMode: ToolCallMode,
    installedComponentIds: Set<String>? = null,
): String {
    val servers = runCatching {
        mcpServerRepository.servers.first().map { it.withInstalledComponents(installedComponentIds) }
    }.getOrDefault(emptyList())
    val enabledServers = servers.filter { it.isEnabled }
    val enabledById = enabledServers.associateBy { it.id }
    val builtinIds = BuiltinMcpPresets.presets.map { it.id }.toSet()

    val builtinLines = BuiltinMcpPresets.presets.map { preset ->
        val enabled = preset.id in enabledById
        val ready = servers.firstOrNull { it.id == preset.id }?.installationReady
        val status = when {
            enabled -> "Enabled"
            preset.requiresInstall && ready == false -> "Not installed (no valid package in the current environment)"
            preset.requiresInstall && ready == null -> "Install status unconfirmed"
            else -> "Not enabled (off by default)"
        }
        val trigger = mcpUsageGuidance[preset.id]
        val triggerLine = if (!trigger.isNullOrBlank()) "When to use: $trigger." else ""
        val usage = when {
            enabled -> "Authorized and resident; if this turn already has this service's mcp__ Tools mounted, call them directly, otherwise call via use_capability(action=\"call\", server=\"${preset.id}\", tool=…)."
            // 未安装的能力不能靠"请求授权"解决：先要做一次安装动作，提示词必须区分这两件事，
            // 否则模型会反复请求用户开启一个开关（而开关在安装前是锁死的）。
            preset.requiresInstall && ready != true ->
                "Not installed: this capability was changed from built into the APK to install-on-demand. Once a Task matches the usage trigger above, " +
                    "explain this to the user and guide them to \"Settings → Tool Center → MCP Capability Repository\" to install the component; " +
                    "before installation, do not bypass it or simulate calls, and do not ask the user to merely flip a switch."
            else -> "Not authorized: once a Task matches the usage trigger above, first explain the capability to the user and ask them to enable it in \"Settings → MCP Plugins & Protocol Ecosystem\", then call it once authorized and resident; do not bypass or simulate it before authorization."
        }
        val desc = preset.description.replace(Regex("\\s+"), " ").trim()
        val brief = if (desc.length > 120) desc.take(117) + "…" else desc
        "- [${status}] ${preset.name} (server=\"${preset.id}\"): ${brief}.${triggerLine}${usage}"
    }
    // 自定义（非内置）已启用服务
    val customLines = enabledServers.filter { it.id !in builtinIds }.map { server ->
        "- [Enabled] ${server.name} (server=\"${server.id}\"): if this service's mcp__ Tools appear this turn, call them directly; otherwise use use_capability(action=\"inspect\", server=\"${server.id}\") to view the Tool list, then call."
    }
    if (builtinLines.isEmpty() && customLines.isEmpty()) return ""
    val textToolNote = if (toolCallMode == ToolCallMode.JSON_TEXT) {
        "(Currently using the text Tool protocol: use_capability call markers are also output per the Tool call protocol.)\n"
    } else ""
    val protocol = PromptResourceLoader.render(
        "prompts/system/mcp-capability-protocol.md",
        mapOf("TEXT_TOOL_NOTE" to textToolNote),
    )
    return "\n\n$protocol\n" + (builtinLines + customLines).joinToString("\n")
}

/**
 * 内置 MCP 的「使用时机」引导：让 harness 在任务发生前就知道该优先调用哪个系统核心能力，
 * 而不是等用户点名。key = 内置 MCP 的 serverId。
 */
internal val mcpUsageGuidance: Map<String, String> = mapOf(
    "mcp_codegraph" to "Code search, project refactoring, architecture analysis, symbol lookup, call chain and impact analysis (see the code-navigation rule block for the specific search strategy)",
    BuiltinMcpPresets.BROWSER_BUILTIN_ID to "Use when the user asks to open/browse a specific website (e.g. \"open Baidu\", \"go to GitHub and look at a repo\"), visually operate pages in a real browser (navigate, click, type, screenshot, read console), pull data from web APIs, or do browser script testing. Boundary with websearch: user names a website or wants to see \"what happens in the browser\" → use browser Tools for real navigation; only plain-text search results without visuals → use websearch. \"Open XX and search YY\" belongs to the former: open that site and search within the page",
    "mcp_websearch" to "Use only when you need text from the web (latest news, docs, external info); when the user explicitly asks to open a website, or to visually operate/scrape pages in a browser, use the built-in browser Tools instead",
    "mcp_git" to "Use for read-only analysis of Git commit history, branch topology, diffs and repo status; for actual repo changes (add/commit/push/checkout, etc.) run git commands via base instead",
    "mcp_sqlite" to "Use for interactive queries and schema analysis of SQLite databases; for scripted operations like bulk import/dump/migration use base instead",
    "mcp_apktool" to "Use for APK reverse engineering, manifest permission analysis, hard-coded credential extraction, and Smali sensitive code search",
)
