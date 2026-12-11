package top.wkbin.taixu.ui.settings.search

import top.wkbin.taixu.ui.components.RuntimeIconName

internal val openSourceLicenseSearchItem = SettingsSearchItem(
    id = "about_licenses",
    title = "Open source & third-party licenses",
    subtitle = "View the full text of this app's GPL-3.0 license and bundled third-party component licenses",
    category = SettingsSearchCategory.ABOUT,
    target = SettingsSearchTarget.ABOUT_LICENSES,
    icon = RuntimeIconName.Document,
    keywords = listOf(
        "license", "licences", "gpl", "apache", "oss", "open source",
        "open source license", "open source agreement", "license", "third-party", "xuke", "xieyi",
    ),
    breadcrumb = "About & Official Community > Open source licenses",
)
