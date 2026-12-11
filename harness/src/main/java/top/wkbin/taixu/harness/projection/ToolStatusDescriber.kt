package top.wkbin.taixu.harness.projection

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.harness.HarnessTool
import top.wkbin.taixu.harness.text.HashlineEditArgs
/** 会话抽屉 / 状态点所展示的"正在执行什么"动作描述。 */
object ToolStatusDescriber {
    const val MAX_STATUS_ARG_LENGTH = 60

    private fun arg(args: JsonObject, name: String): String? =
        runCatching { args[name]?.jsonPrimitive?.content }.getOrNull()?.takeIf { it.isNotBlank() }

    fun describe(tool: HarnessTool, args: JsonObject, rawToolName: String? = null): String = when (tool) {
        HarnessTool.BASE -> {
            val command = arg(args, "command")?.lineSequence()?.first()?.trim().orEmpty()
            if (command.isEmpty()) "Run command" else "Run command: ${command.take(MAX_STATUS_ARG_LENGTH)}"
        }
        HarnessTool.PROCESS -> "Manage background process: ${arg(args, "action") ?: "process"}${arg(args, "id")?.let { " · ${it.take(MAX_STATUS_ARG_LENGTH)}" }.orEmpty()}"
        HarnessTool.HOST -> {
            val action = arg(args, "action") ?: "host"
            when (action) {
                "screen_observe" -> "Sensing screen controls and foreground app…"
                "screen_click" -> "Simulating tap at screen coordinates (${arg(args, "x")}, ${arg(args, "y")})…"
                "screen_double_click" -> "Double-tapping screen coordinates (${arg(args, "x")}, ${arg(args, "y")})…"
                "screen_long_press" -> "Long-pressing screen coordinates (${arg(args, "x")}, ${arg(args, "y")})…"
                "screen_swipe" -> "Swiping screen (${arg(args, "x1")}, ${arg(args, "y1")}) ➔ (${arg(args, "x2")}, ${arg(args, "y2")})…"
                "screen_scroll" -> "Scrolling screen (${arg(args, "direction")})…"
                "paste_text" -> "Pasting text into the focused control…"
                "screen_input_text" -> "Typing into the current input field: ${arg(args, "text")?.take(20)}…"
                "screen_key" -> "Triggering system key: ${arg(args, "key")}…"
                "app_launch" -> "Launching Host app: ${arg(args, "package")}…"
                "screen_capture" -> "Capturing the screen…"
                "virtual_screen_screenshot" -> "Viewing the clone screen…"
                "virtual_screen_click" -> "Tapping virtual screen relative coordinates (${arg(args, "x")}, ${arg(args, "y")})…"
                "virtual_screen_input_text" -> "Typing on virtual screen: ${arg(args, "text")?.take(20)}…"
                "virtual_screen_task" -> {
                    val spoken = arg(args, "ack") ?: arg(args, "goal")
                    if (spoken.isNullOrBlank()) "Starting clone task…"
                    else "Clone task: ${spoken.take(MAX_STATUS_ARG_LENGTH)}…"
                }
                else -> "Using Host privileges: $action${arg(args, "command")?.let { " · ${it.take(MAX_STATUS_ARG_LENGTH)}" }.orEmpty()}"
            }
        }
        HarnessTool.DOWNLOAD -> arg(args, "destination")?.let { "Downloading file: ${it.takeLast(MAX_STATUS_ARG_LENGTH)}" } ?: "Downloading file"
        HarnessTool.SEARCH_WEB -> "Searching the web: ${arg(args, "query")?.take(MAX_STATUS_ARG_LENGTH).orEmpty()}"
        HarnessTool.READ -> arg(args, "path")?.let { "Reading file: ${it.takeLast(MAX_STATUS_ARG_LENGTH)}" } ?: "Reading file"
        HarnessTool.WRITE -> arg(args, "path")?.let { "Writing file: ${it.takeLast(MAX_STATUS_ARG_LENGTH)}" } ?: "Writing file"
        HarnessTool.EDIT -> {
            val path = arg(args, "path")?.takeLast(MAX_STATUS_ARG_LENGTH)
            val hashline = HashlineEditArgs.opsLabel(args)
            when {
                path != null && hashline != null -> "Editing file: $path · $hashline"
                path != null -> "Editing file: $path"
                hashline != null -> "Editing file · $hashline"
                else -> "Editing file"
            }
        }
        HarnessTool.MEMORY -> "Accessing long-term memory: ${arg(args, "key") ?: arg(args, "action") ?: "memory"}"
        HarnessTool.PLAN -> "Updating Task execution plan: ${arg(args, "goal") ?: arg(args, "action") ?: "plan"}"
        HarnessTool.SCRATCHPAD -> "Writing scratchpad note: ${arg(args, "key") ?: arg(args, "action") ?: "scratchpad"}"
        HarnessTool.HISTORY_SEARCH -> "Searching message history: ${arg(args, "query")?.take(MAX_STATUS_ARG_LENGTH).orEmpty()}"
        HarnessTool.HISTORY_READ -> "Reading message history: ${arg(args, "message_id") ?: arg(args, "index") ?: "history"}"
        HarnessTool.BUILD_SCRIPT -> "Managing Build script: ${arg(args, "action") ?: "build_script"}${arg(args, "name")?.let { " · $it" }.orEmpty()}"
        HarnessTool.SUBAGENT -> "Dispatching and running sub-Agent collaborative tasks…"
        HarnessTool.MCP -> "Calling MCP Plugin Tool: ${rawToolName ?: "mcp"}…"
        HarnessTool.LOAD_RULE -> "Loading rule block: ${arg(args, "rule") ?: "load_rule"}…"
        HarnessTool.LOAD_SKILL -> "Loading Skill: ${arg(args, "name") ?: "load_skill"}…"
        HarnessTool.COMPRESS -> "Compacting Session history…"
        HarnessTool.ASK_USER -> "Asking you a question…"
        HarnessTool.RENDER_SURFACE -> "Generating A2UI native UI: ${arg(args, "title") ?: arg(args, "surfaceId") ?: "surface"}"
    }
}
