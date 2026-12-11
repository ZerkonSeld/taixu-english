package top.wkbin.taixu.harness.approval

/** Trusted, compiled policy. Model output and MCP annotations cannot lower classifications. */
internal object TrustedToolRiskPolicy {
    data class Rule(val level: String, val reason: String, val readOnly: Boolean = false, val assistedAuto: Boolean = false)
    private const val HOST_REASON = "The command will modify the real Android Host via Shizuku or Root and may change system settings, or disable or uninstall apps."

    private fun MutableMap<String, Rule>.register(rule: Rule, vararg names: String) {
        names.forEach { check(put(it, rule) == null) { "Duplicate trusted tool risk rule: $it" } }
    }
    val hostRules: Map<String, Rule> = buildMap {
        register(Rule("low", "", readOnly = true),
            "status", "settings_get", "package_list", "app_list", "logcat", "device_status", "screen_observe", "notifications_inbox", "reminder_list")
        register(Rule("high", "The operation will control the real Android screen or launch apps.", assistedAuto = true),
            "screen_click", "screen_swipe", "screen_input_text", "screen_key", "app_launch")
        register(Rule("high", HOST_REASON, assistedAuto = true),
            "screen_double_click", "screen_long_press", "screen_scroll", "paste_text",
            "virtual_screen_task", "virtual_screen_click", "virtual_screen_double_click", "virtual_screen_long_press",
            "virtual_screen_swipe", "virtual_screen_scroll", "virtual_screen_key", "virtual_screen_back",
            "virtual_screen_input_text", "virtual_screen_screenshot")
        register(Rule("critical", HOST_REASON), "exec")
        register(Rule("critical", "The operation will uninstall an app for the specified Android user; system apps can usually be restored with install-existing, but their data may be lost."), "package_uninstall_user")
        register(Rule("high", "The operation will modify real Android system settings."), "settings_put")
        register(Rule("medium", "The operation will create or cancel a local reminder alarm.", assistedAuto = true), "reminder_manage")
        register(Rule("high", "The operation will change the enabled state of a real Android app."), "package_disable", "package_enable", "app_freeze", "app_unfreeze")
        register(Rule("high", "The operation will grant permissions to a real Android app."), "app_grant_permission")
        register(Rule("high", "The operation will write real Android screen content to the specified file."), "screen_capture")
        register(Rule("high", HOST_REASON), "virtual_screen_ensure", "virtual_screen_launch", "virtual_screen_set_text",
            "virtual_screen_wait", "virtual_screen_close", "virtual_screen_show", "virtual_screen_hide")
    }
    val readOnlyHostActions = hostRules.filterValues { it.readOnly }.keys
    val assistedHostActions = hostRules.filterValues { it.assistedAuto }.keys
    fun host(action: String): Rule = hostRules[action] ?: Rule("high", HOST_REASON)

    val browserRules: Map<String, Rule> = buildMap {
        register(Rule("low", "", readOnly = true),
            "browser_back", "browser_forward", "browser_refresh", "browser_list_tabs", "browser_close_tab",
            "browser_snapshot", "browser_scroll", "browser_screenshot", "browser_current_url", "browser_title",
            "browser_console_list", "browser_network_list")
        register(Rule("medium", "The browser operation will change page state or open a new Session."),
            "browser_open", "browser_navigate", "browser_page_source", "browser_console_clear", "browser_local_keys", "browser_session_keys")
        register(Rule("high", "The browser operation will modify page content or write to local storage."),
            "browser_click", "browser_type", "browser_press", "browser_cookies_set", "browser_cookies_delete",
            "browser_local_get", "browser_local_set", "browser_local_delete", "browser_session_get", "browser_session_set", "browser_session_delete")
        register(Rule("critical", "The browser operation involves code execution or reading sensitive data (cookies/page source)."), "browser_evaluate", "browser_cookies_get")
    }
}
