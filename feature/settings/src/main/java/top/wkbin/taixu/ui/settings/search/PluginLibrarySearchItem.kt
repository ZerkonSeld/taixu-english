package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

internal val pluginLibrarySearchItem = SettingsSearchItem(
    id = "plugin_library", title = "Download Plugins & updates",
    subtitle = "Download Plugins, check for updates and switch between GitHub / Gitee repository sources",
    category = SettingsSearchCategory.CORE_FEATURE, target = SettingsSearchTarget.PLUGIN_LIBRARY,
    icon = RuntimeIconName.Download,
    keywords = listOf("plugin", "plugin repository", "repository", "Download", "Install", "Update", "switch source", "github", "gitee", "plugin", "library"),
    breadcrumb = "Settings > Plugin Center > Download Plugins",
)
