package top.wkbin.taixu.core.browser

/**
 * 设置页一键填入的 CEL-lite 策略草稿（仍需用户点保存才持久化/生效）。
 */
data class HostActionPolicyPreset(
    val id: String,
    val title: String,
    val description: String,
    val document: ActionPolicyDocument,
)

object HostActionPolicyPresets {
    val DEFAULT = HostActionPolicyPreset(
        id = "default",
        title = "Factory default",
        description = "deny empty + allow true",
        document = ActionPolicyDocument.DEFAULT,
    )

    val BLOCK_UNATTENDED_NAV = HostActionPolicyPreset(
        id = "block_unattended_nav",
        title = "Deny unattended navigation",
        description = "Schedules/delegations/workflows may not browser.navigate / open",
        document = ActionPolicyDocument(
            deny = listOf(
                "initiator.kind == 'schedule' && (tool.name == 'browser.navigate' || tool.name == 'browser.open')",
                "initiator.kind == 'handoff' && (tool.name == 'browser.navigate' || tool.name == 'browser.open')",
                "initiator.kind == 'workflow' && (tool.name == 'browser.navigate' || tool.name == 'browser.open')",
            ),
            allow = listOf("true"),
        ),
    )

    val ALLOWLIST_EXAMPLE = HostActionPolicyPreset(
        id = "allowlist_example",
        title = "Only allow example.com",
        description = "Tools without a url are evaluated against the current tab host; denied when the host cannot be determined",
        document = ActionPolicyDocument(
            deny = listOf(
                "page.host != '' && page.host != 'example.com' && !contains(page.host, 'example.com')",
            ),
            allow = listOf("true"),
        ),
    )

    val ALL = listOf(DEFAULT, BLOCK_UNATTENDED_NAV, ALLOWLIST_EXAMPLE)
}
