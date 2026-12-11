package top.wkbin.taixu.harness.mcp

import top.wkbin.taixu.core.model.McpServerConfig
import top.wkbin.taixu.runtime.environment.ExecutionEnvironment

/** Map the supported workspace argument only; arbitrary user arguments stay explicit. */
internal fun mcpExecutionConfig(server: McpServerConfig, environment: ExecutionEnvironment?): McpServerConfig {
    if (environment?.id?.backend != "ssh") return server
    val args = server.args.toMutableList()
    val index = args.indexOf("--repository") + 1
    if (index > 0 && index < args.size) {
        val path = args[index]
        if (path == "/workspace") args[index] = environment.workingDirectory()
        else if (path.startsWith("/workspace/")) {
            require(path == environment.logicalWorkspace || path.startsWith("${environment.logicalWorkspace}/")) {
                "MCP project path is not in the current session's Workspace; use the actual server path"
            }
            args[index] = environment.workingDirectory(path)
        }
    }
    return server.copy(args = args)
}
