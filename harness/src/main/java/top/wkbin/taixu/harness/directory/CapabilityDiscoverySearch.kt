package top.wkbin.taixu.harness.directory

import top.wkbin.taixu.core.model.McpConnectionState
import top.wkbin.taixu.core.model.McpToolInfo
import top.wkbin.taixu.harness.bot.BotCapabilityScope
import top.wkbin.taixu.harness.core.CapabilitySearchRanker
import top.wkbin.taixu.harness.core.McpDegradedServerEntry
import top.wkbin.taixu.harness.core.McpLifecycleDiagnostics
import top.wkbin.taixu.harness.core.SearchableCapabilityItem
import top.wkbin.taixu.harness.mcp.EnabledServerSummary
import top.wkbin.taixu.harness.mcp.McpManager
import top.wkbin.taixu.harness.mcp.McpToolCallPolicy
import top.wkbin.taixu.harness.plugins.HarnessPluginRegistry

internal object CapabilityDiscoverySearch {

    suspend fun searchAcrossDomains(
        query: String,
        maxResults: Int,
        sessionId: String,
        summaries: List<EnabledServerSummary>,
        mcpManager: McpManager?,
        plugins: HarnessPluginRegistry?,
        toolPolicy: McpToolCallPolicy?,
        capabilityScope: BotCapabilityScope?,
    ): String {
        val candidates = ArrayList<SearchableCapabilityItem<String>>()

        // 1. Host deferred actions
        HostCapabilityDirectory.DEFERRED_ACTIONS
            .filter { !HostCapabilityDirectory.isHidden(it.name) }
            .forEach { action ->
                candidates += SearchableCapabilityItem(
                    serverId = HostCapabilityDirectory.SERVER_ID,
                    name = action.name,
                    description = action.description,
                    payload = "Params: ${action.params.joinToString(", ").ifEmpty { "none" }}",
                )
            }

        // 2. Compiled/packaged HarnessPlugin tools
        plugins?.searchableTools()?.forEach { (server, name, description) ->
            candidates += SearchableCapabilityItem(
                serverId = server,
                name = name,
                description = description,
                payload = "Use inspect(server=\"$server\") to see detailed parameters",
            )
        }

        // 3. Cached MCP tools from allowed enabled servers (never wakes sleeping servers)
        for (summary in summaries) {
            val cached = mcpManager?.cachedToolsOf(summary.id).orEmpty()
            val enabled = (toolPolicy?.filterEnabled(summary.id, cached) ?: cached).filter {
                capabilityScope?.allowsTool(sessionId, summary.id, it.name) != false
            }
            for (tool in enabled) {
                candidates += SearchableCapabilityItem(
                    serverId = summary.id,
                    name = tool.name,
                    description = tool.description,
                    payload = if (tool.parametersJson.isNotBlank() && tool.parametersJson != "{}") {
                        "Params Schema: ${tool.parametersJson.take(360)}"
                    } else {
                        "No required params, or use inspect to view"
                    },
                )
            }
        }

        val hits = CapabilitySearchRanker.search(query, candidates, maxResults)
        val uncachedServers = summaries.filter { it.cachedToolCount == 0 }.map { it.id }
        if (hits.isEmpty()) {
            return buildString {
                append("No Tool matching \"$query\" was found in the cached capability directory.")
                if (uncachedServers.isNotEmpty()) {
                    append("\nTip: these enabled MCP services have no cached Tool directory yet: ${uncachedServers.joinToString(", ")}; run inspect on them to discover on demand.")
                }
            }
        }
        return buildString {
            appendLine("Capability search \"$query\" matched ${hits.size} items (inspect or call directly):")
            for (hit in hits) {
                append("- server=\"").append(hit.serverId).append("\" tool=\"").append(hit.name).append("\": ")
                appendLine(hit.description.trim().take(200))
                append("  ").appendLine(hit.payload)
            }
            if (uncachedServers.isNotEmpty()) {
                append("Note: MCP services without a connected cache (${uncachedServers.joinToString(", ")}) were not included in the local search; inspect them directly if needed.")
            }
        }.trimEnd()
    }

    fun filterInspectTools(
        tools: List<McpToolInfo>,
        query: String?,
        maxResults: Int,
    ): List<McpToolInfo> {
        val q = query?.trim().orEmpty()
        if (q.isEmpty()) return tools
        val items = tools.map {
            SearchableCapabilityItem(serverId = it.serverId, name = it.name, description = it.description, payload = it)
        }
        return CapabilitySearchRanker.search(q, items, maxResults).map { it.payload }
    }

    fun buildDegradedBanner(
        summaries: List<EnabledServerSummary>,
        mcpManager: McpManager?,
    ): String? {
        val degraded = summaries.filter { it.processState == McpConnectionState.OFFLINE }.map { summary ->
            val rawErr = mcpManager?.getLastError(summary.id)
            McpDegradedServerEntry(
                serverId = summary.id,
                serverName = summary.name,
                diagnosis = McpLifecycleDiagnostics.diagnoseError(rawErr),
                rawError = rawErr,
            )
        }
        if (degraded.isEmpty()) return null
        val healthyCount = (summaries.size - degraded.size).coerceAtLeast(0)
        return McpLifecycleDiagnostics.renderDegradedBanner(healthyCount, degraded)
    }
}
