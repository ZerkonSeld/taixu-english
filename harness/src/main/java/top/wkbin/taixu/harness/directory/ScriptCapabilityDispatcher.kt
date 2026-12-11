package top.wkbin.taixu.harness.directory

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.wkbin.taixu.harness.HarnessTool
import top.wkbin.taixu.harness.ToolCall
import top.wkbin.taixu.harness.ToolResult
import top.wkbin.taixu.harness.bot.BotCapabilityScope
import top.wkbin.taixu.harness.mcp.McpManager
import top.wkbin.taixu.harness.mcp.McpToolApiName
import top.wkbin.taixu.harness.plugins.HarnessPluginRegistry
import top.wkbin.taixu.harness.validation.ToolSchemaValidator

/** Abort JS control flow without losing approval handoff flags. */
internal class ScriptCallInterrupted(val result: ToolResult) : RuntimeException()

/** A script is orchestration only. Each call re-enters ToolExecutor's policy/checkpoint boundary. */
internal class ScriptCapabilityDispatcher(
    private val parentToolCallId: String,
    private val metadata: MutableMap<String, String>,
    private val mcpManager: McpManager?,
    private val redact: (String) -> String,
    private val plugins: HarnessPluginRegistry? = null,
    private val capabilityScope: BotCapabilityScope? = null,
    private val sessionId: String = "",
    private val execute: suspend (ToolCall) -> ToolResult,
) {
    suspend fun call(server: String, tool: String, args: JsonObject): Pair<Boolean, String> {
        currentCoroutineContext().ensureActive()
        val started = System.nanoTime()
        val problems = validate(server, tool, args)
        currentCoroutineContext().ensureActive()
        if (problems.isNotEmpty()) {
            val output = "Capability parameter validation failed: ${problems.joinToString("; ")}"
            record(server, tool, args, NestedCalls.STATUS_BLOCKED, started, output)
            return false to output
        }
        // The pending request binds to the parent transcript call, but contains ONLY
        // this call's parameters. Approval replay never reruns earlier script effects.
        val call = ToolCall(parentToolCallId, System.currentTimeMillis(), HarnessTool.MCP,
            buildJsonObject {
                put("action", "call"); put("server", server); put("tool", tool); put("arguments", args)
                put(SCRIPT_CALL_KEY, true) // Approval replay provenance, never sent to the underlying tool.
            }, rawToolName = "use_capability")
        val result = execute(call)
        metadata.putAll(result.metadata.filterKeys { it != NestedCalls.METADATA_KEY })
        result.imageDataUrl?.let { metadata["image_payload"] = it }
        val interrupted = result.awaitingApproval || result.approvalDeferred
        record(server, tool, args, if (interrupted) NestedCalls.STATUS_BLOCKED
            else if (result.success) NestedCalls.STATUS_OK else NestedCalls.STATUS_ERROR,
            started, if (result.success) null else result.output)
        if (interrupted) {
            val image = metadata.remove("image_payload")
            throw ScriptCallInterrupted(result.copy(metadata = metadata.toMap(), imageDataUrl = image ?: result.imageDataUrl, output =
                "The script has stopped orchestrating; previously completed calls will not be replayed. After approval only the current call runs; continue the remaining Task based on the result.\n" + result.output))
        }
        currentCoroutineContext().ensureActive()
        return result.success to result.output
    }

    private suspend fun validate(server: String, tool: String, args: JsonObject): List<String> {
        if (server.isBlank() || tool.isBlank()) return listOf("server and tool cannot be empty")
        if (server.startsWith("plugin.")) return plugins?.problems(server, tool, args) ?: listOf("Plugin directory not initialized")
        if (server.lowercase() == HostCapabilityDirectory.SERVER_ID) {
            if (HostCapabilityDirectory.deferredAction(tool) == null || HostCapabilityDirectory.isHidden(tool)) {
                return listOf("The Host capability domain has no callable Tool \"$tool\"; run inspect and call according to the directory")
            }
            return ToolSchemaValidator.validate(HostCapabilityDirectory.schemaFor(tool), args)
        }
        if (capabilityScope?.allowsTool(sessionId, server, tool) == false) return listOf("MCP Tool is not within the current Bot's effective authorization")
        val manager = mcpManager ?: return listOf("MCP manager not initialized")
        val tools = manager.cachedToolsOf(server).ifEmpty { manager.discoverServerTools(server) }
        val info = tools.firstOrNull { it.name == tool } ?: return listOf("MCP[$server] has no callable Tool \"$tool\"")
        // Discover before policy evaluation so destructive/open-world annotations are available.
        return ToolSchemaValidator.problemsFor(McpToolApiName.encode(info), args, tools)
    }

    private fun record(server: String, tool: String, args: JsonObject, status: String, started: Long, error: String?) =
        NestedCalls.append(metadata, parentToolCallId, "${server.lowercase()}.$tool", status,
            (System.nanoTime() - started) / 1_000_000, args.toString(), error, redact)

    companion object {
        private const val SCRIPT_CALL_KEY = "script_call"

        fun replayResult(call: ToolCall, result: ToolResult): ToolResult =
            if (call.rawToolName == "use_capability" && call.args[SCRIPT_CALL_KEY]?.toString() == "true") {
                result.copy(output = "This result corresponds only to the one call awaiting approval when the script paused; the rest of the script did not continue. Continue the remaining Task based on the result and do not replay previously completed calls.\n" + result.output)
            } else result
    }
}
