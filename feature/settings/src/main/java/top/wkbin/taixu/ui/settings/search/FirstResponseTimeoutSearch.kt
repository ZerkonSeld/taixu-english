package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

internal val firstResponseTimeoutSearchItem = SettingsSearchItem(
    id = "agent_first_response_timeout",
    title = "Wait for Model's first response",
    subtitle = "Defaults to 90 seconds when enabled, can be increased. A timeout does not mean an upstream error",
    category = SettingsSearchCategory.AGENT,
    target = SettingsSearchTarget.AGENT_EXECUTION,
    icon = RuntimeIconName.Alarm,
    keywords = listOf("timeout", "first response", "90", "first response", "timeout", "xiangying"),
    breadcrumb = "Agents & AI Models > Agent execution parameters > First response timeout",
)
