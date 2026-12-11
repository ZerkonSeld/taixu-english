package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

internal val hashlineSearchItem = SettingsSearchItem(
    id = "agent_hashline",
    title = "Hashline anchor editing",
    subtitle = "read line anchors, edit ops, legacy oldText gate and cross-launch cumulative counts",
    category = SettingsSearchCategory.AGENT,
    target = SettingsSearchTarget.AGENT_EXECUTION,
    icon = RuntimeIconName.Code,
    keywords = listOf(
        "hashline", "anchor", "ops", "oldText", "edit", "str_replace", "legacy",
        "line anchor", "anchor", "hash edit", "text replace", "observability", "maodian", "bianji",
    ),
    breadcrumb = "Agents & AI Models > Agent execution parameters > Hashline editing",
)
