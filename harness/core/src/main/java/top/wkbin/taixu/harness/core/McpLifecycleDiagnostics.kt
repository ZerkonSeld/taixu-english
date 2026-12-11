package top.wkbin.taixu.harness.core

/**
 * Structured MCP lifecycle phase attribution & degraded-mode reporting
 * inspired by claw-code's `mcp_lifecycle_hardened.rs` and `plugin_lifecycle.rs`.
 */
enum class McpLifecyclePhase(val wireName: String) {
    CONFIG_VALIDATION("config_validation"),
    INSTALL_PREFLIGHT("install_preflight"),
    OAUTH_AUTHENTICATION("oauth_authentication"),
    COOLDOWN_BACKOFF("cooldown_backoff"),
    SPAWN_CONNECT("spawn_connect"),
    INITIALIZE_HANDSHAKE("initialize_handshake"),
    TOOL_DISCOVERY("tool_discovery"),
    INVOCATION("invocation"),
}

data class McpFailureDiagnosis(
    val phase: McpLifecyclePhase,
    val recoverable: Boolean,
    val actionKind: String,
    val guidance: String,
)

data class McpDegradedServerEntry(
    val serverId: String,
    val serverName: String,
    val diagnosis: McpFailureDiagnosis,
    val rawError: String?,
)

object McpLifecycleDiagnostics {

    fun diagnoseError(rawError: String?): McpFailureDiagnosis {
        val text = rawError.orEmpty().lowercase()
        return when {
            "Backing off" in text || "cooldown" in text || " until automatic retry" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.COOLDOWN_BACKOFF,
                recoverable = true,
                actionKind = "wait_mcp_cooldown",
                guidance = "The target MCP service is in a consecutive-failure backoff window; do not retry intensively before the cooldown ends, use other capabilities first or try again later.",
            )
            "oauth" in text || "401" in text || "403" in text || "unauthorized" in text || "Not authorized" in text || "Authorize" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.OAUTH_AUTHENTICATION,
                recoverable = false,
                actionKind = "mcp_reauth_required",
                guidance = "MCP service authentication failed or the token has expired; do not call the same Tool repeatedly, ask the user to complete authorization in \"Settings → MCP\" or check the request headers.",
            )
            "Not installed" in text || "install" in text || "probe" in text || "Not found" in text && "Command" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.INSTALL_PREFLIGHT,
                recoverable = false,
                actionKind = "mcp_install_missing",
                guidance = "The MCP service runtime package is not ready yet or has been uninstalled; use built-in Tools instead or ask the user to install the service in MCP Settings.",
            )
            "initialize" in text || "Handshake" in text || "protocol" in text || "json-rpc" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.INITIALIZE_HANDSHAKE,
                recoverable = true,
                actionKind = "mcp_handshake_failed",
                guidance = "MCP protocol initialize handshake failed; the server may be polluting stdout or the version is incompatible, check the service configuration or use a fallback.",
            )
            "Tool discovery timed out" in text || "discover" in text || "tools/list" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.TOOL_DISCOVERY,
                recoverable = true,
                actionKind = "mcp_discovery_timeout",
                guidance = "MCP Tool discovery timed out; the Sandbox or remote connection may be busy, retry once later or fall back to existing built-in capabilities.",
            )
            "Config" in text || "Decryption failed" in text || "url" in text && "Invalid" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.CONFIG_VALIDATION,
                recoverable = false,
                actionKind = "mcp_config_invalid",
                guidance = "MCP service configuration or credential validation failed; retrying cannot recover it, ask the user to fix the configuration in Settings.",
            )
            "eof" in text || "broken pipe" in text || "connection refused" in text || "Process exited" in text || "Failed to start" in text -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.SPAWN_CONNECT,
                recoverable = true,
                actionKind = "mcp_spawn_connect_failed",
                guidance = "MCP service connection or subprocess startup was interrupted; verify the execution environment and try calling once more, and give up on this service if it keeps failing.",
            )
            else -> McpFailureDiagnosis(
                phase = McpLifecyclePhase.INVOCATION,
                recoverable = true,
                actionKind = "mcp_invocation_failed",
                guidance = "MCP Tool call failed during execution; check the inspect parameter contract and the error message, fix the parameters, then decide whether to continue.",
            )
        }
    }

    fun renderDegradedBanner(
        healthyCount: Int,
        degraded: List<McpDegradedServerEntry>,
    ): String? {
        if (degraded.isEmpty()) return null
        return buildString {
            append("[MCP degraded status report: ").append(healthyCount).append(" services ready, ")
            append(degraded.size).append(" services abnormal]")
            for (entry in degraded) {
                append("\n- ").append(entry.serverId)
                append(" (phase=").append(entry.diagnosis.phase.wireName)
                append(", recoverable=").append(entry.diagnosis.recoverable).append("): ")
                append(entry.rawError?.take(120) ?: entry.diagnosis.guidance)
            }
        }
    }
}
