package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

internal val chatTopToolbarSearchItem = SettingsSearchItem(
    id = "appearance_chat_top_toolbar",
    title = "Chat top shortcut buttons",
    subtitle = "Customize the pinned entries at the top right of the Hub, up to 3; \"More\" is always kept",
    category = SettingsSearchCategory.APPEARANCE,
    target = SettingsSearchTarget.APPEARANCE_SETTINGS,
    icon = RuntimeIconName.More,
    keywords = listOf("toolbar", "pin", "shortcut", "top buttons", "shortcut buttons", "pinned", "more", "workbench", "dingbu", "kuaijie"),
    breadcrumb = "Appearance & Experience > Chat top shortcut buttons",
)
