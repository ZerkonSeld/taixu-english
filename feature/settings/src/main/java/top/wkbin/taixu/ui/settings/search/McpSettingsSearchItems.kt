package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

internal val mcpProtocolSearchItems = listOf(
    SettingsSearchItem(
        id = "agent_mcp_builtin_servers",
        title = "Built-in SQLite / Git / Fetch MCP Server",
        subtitle = "Manage the lightweight built-in data and network request MCP servers inside the Sandbox",
        category = SettingsSearchCategory.AGENT,
        target = SettingsSearchTarget.MCP_SETTINGS,
        icon = RuntimeIconName.Server,
        keywords = listOf("sqlite", "git", "fetch", "filesystem", "built-in services", "mcp server"),
        breadcrumb = "Agents & AI Models > MCP Protocol > Built-in services",
    ),
    SettingsSearchItem(
        id = "agent_mcp_host_action_policy",
        title = "Host action policy (CEL-lite)",
        subtitle = "Browser Tool deny/allow rules; take effect on save and persist across launches",
        category = SettingsSearchCategory.AGENT,
        target = SettingsSearchTarget.MCP_SETTINGS,
        icon = RuntimeIconName.Shield,
        keywords = listOf(
            "cel", "policy", "deny", "allow", "host", "browser policy",
            "host policy", "action policy", "allowlist", "denylist", "cel-lite",
        ),
        breadcrumb = "Agents & AI Models > MCP Protocol > Host action policy",
    ),
)
