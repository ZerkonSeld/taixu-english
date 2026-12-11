package top.wkbin.taixu.core.model.workflow

/** Privilege floor required by a host workflow action. */
enum class HostWorkflowPrivilege {
    /** App Context / HostBridge only — works without Shizuku/Root. */
    NONE,
    /** Needs Shizuku or Root effective mode. */
    PRIVILEGED,
}

data class HostWorkflowField(
    val key: String,
    val label: String,
    val hint: String = "",
    val required: Boolean = false,
    val multiline: Boolean = false,
)

data class HostWorkflowActionDef(
    val id: String,
    val label: String,
    val category: String,
    val privilege: HostWorkflowPrivilege,
    val description: String = "",
    val fields: List<HostWorkflowField> = emptyList(),
)

/**
 * Catalog of first-class host actions exposed by workflow [HOST_ACTION] nodes.
 * Keep IDs stable — they are persisted in node config.
 */
object HostWorkflowActions {
    val all: List<HostWorkflowActionDef> = listOf(
        HostWorkflowActionDef(
            id = "status",
            label = "Permission status",
            category = "Diagnose",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Report the currently active PRoot / Shizuku / Root mode and authorization status",
        ),
        HostWorkflowActionDef(
            id = "health",
            label = "Host bridge health check",
            category = "Diagnose",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Probe taixu-host bridge and wireless ADB health",
        ),
        HostWorkflowActionDef(
            id = "device_status",
            label = "Device status snapshot",
            category = "Diagnose",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Battery / network / foreground Activity / storage summary",
        ),
        HostWorkflowActionDef(
            id = "logcat",
            label = "Capture Logcat",
            category = "Diagnose",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Capture recent system logs (filterable by tag)",
            fields = listOf(
                HostWorkflowField("tag", "Tag (optional)", "e.g. TaiXu"),
                HostWorkflowField("tail_lines", "Lines", "Default 200"),
            ),
        ),
        HostWorkflowActionDef(
            id = "install-apk",
            label = "Install APK",
            category = "Apps",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Install APK via host bridge (wireless ADB or system installer)",
            fields = listOf(
                HostWorkflowField("artifactFrom", "Artifact source node ID", "Leave empty to use variable APK_PATH"),
            ),
        ),
        HostWorkflowActionDef(
            id = "app_launch",
            label = "Open app",
            category = "Apps",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Launch app by package name; falls back to monkey if no launcher entry",
            fields = listOf(HostWorkflowField("package", "Package name", "e.g. com.android.settings", required = true)),
        ),
        HostWorkflowActionDef(
            id = "app_force_stop",
            label = "Force stop app",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "am force-stop the given package",
            fields = listOf(HostWorkflowField("package", "Package name", required = true)),
        ),
        HostWorkflowActionDef(
            id = "app_clear_data",
            label = "Clear app data",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "pm clear (destructive, manual approval recommended)",
            fields = listOf(HostWorkflowField("package", "Package name", required = true)),
        ),
        HostWorkflowActionDef(
            id = "app_freeze",
            label = "Freeze / disable app",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "pm disable-user",
            fields = listOf(
                HostWorkflowField("package", "Package name", required = true),
                HostWorkflowField("user", "User ID", "Default 0"),
            ),
        ),
        HostWorkflowActionDef(
            id = "app_unfreeze",
            label = "Unfreeze / enable app",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "pm enable",
            fields = listOf(
                HostWorkflowField("package", "Package name", required = true),
                HostWorkflowField("user", "User ID", "Default 0"),
            ),
        ),
        HostWorkflowActionDef(
            id = "app_grant_permission",
            label = "Grant runtime permission",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "pm grant the given permission",
            fields = listOf(
                HostWorkflowField("package", "Package name", required = true),
                HostWorkflowField("permission", "Permission name", "e.g. android.permission.CAMERA", required = true),
            ),
        ),
        HostWorkflowActionDef(
            id = "app_revoke_permission",
            label = "Revoke runtime permission",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "pm revoke the given permission",
            fields = listOf(
                HostWorkflowField("package", "Package name", required = true),
                HostWorkflowField("permission", "Permission name", required = true),
            ),
        ),
        HostWorkflowActionDef(
            id = "wait_foreground",
            label = "Wait for foreground app",
            category = "Apps",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Poll until the given package is in the foreground or timeout",
            fields = listOf(
                HostWorkflowField("package", "Package name", required = true),
                HostWorkflowField("timeoutSeconds", "Timeout (seconds)", "Default 15"),
            ),
        ),
        HostWorkflowActionDef(
            id = "send_broadcast",
            label = "Send broadcast",
            category = "Intent",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Send explicit/implicit broadcast; protected broadcasts automatically use privileged am broadcast",
            fields = listOf(
                HostWorkflowField("intentAction", "Action", "e.g. android.intent.action.BOOT_COMPLETED", required = true),
                HostWorkflowField("package", "Target package (optional)"),
                HostWorkflowField("component", "Component (optional)", "pkg/.Receiver"),
                HostWorkflowField("extras", "Extras (multi-line key=value)", "flag:bool=true\ncount:int=1", multiline = true),
                HostWorkflowField("preferShell", "Force privileged shell", "true/false, default auto"),
            ),
        ),
        HostWorkflowActionDef(
            id = "start_activity",
            label = "Start Activity",
            category = "Intent",
            privilege = HostWorkflowPrivilege.NONE,
            description = "am start / startActivity: component, Action, Data URI, Extras",
            fields = listOf(
                HostWorkflowField("component", "Component", "pkg/.Activity"),
                HostWorkflowField("intentAction", "Action", "e.g. android.intent.action.VIEW"),
                HostWorkflowField("dataUri", "Data URI", "https://… or content://…"),
                HostWorkflowField("mimeType", "MIME (optional)"),
                HostWorkflowField("extras", "Extras (multi-line)", multiline = true),
                HostWorkflowField("preferShell", "Force privileged shell", "true/false"),
            ),
        ),
        HostWorkflowActionDef(
            id = "start_service",
            label = "Start Service",
            category = "Intent",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "am startservice / start-foreground-service",
            fields = listOf(
                HostWorkflowField("component", "Component", "pkg/.Service", required = true),
                HostWorkflowField("intentAction", "Action (optional)"),
                HostWorkflowField("extras", "Extras (multi-line)", multiline = true),
                HostWorkflowField("foreground", "Foreground service", "true/false, default false"),
            ),
        ),
        HostWorkflowActionDef(
            id = "settings_get",
            label = "Read system setting",
            category = "System",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "settings get system/secure/global",
            fields = listOf(
                HostWorkflowField("namespace", "Namespace", "system / secure / global", required = true),
                HostWorkflowField("key", "Key", required = true),
                HostWorkflowField("outputVariable", "Output variable name", "Default SETTINGS_VALUE"),
            ),
        ),
        HostWorkflowActionDef(
            id = "settings_put",
            label = "Write system setting",
            category = "System",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "settings put; system namespace prefers ContentResolver",
            fields = listOf(
                HostWorkflowField("namespace", "Namespace", "system / secure / global", required = true),
                HostWorkflowField("key", "Key", required = true),
                HostWorkflowField("value", "Value", required = true),
            ),
        ),
        HostWorkflowActionDef(
            id = "airplane_mode",
            label = "Airplane mode",
            category = "System",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Toggle airplane mode and broadcast the state change",
            fields = listOf(HostWorkflowField("enabled", "Enable", "true / false", required = true)),
        ),
        HostWorkflowActionDef(
            id = "wifi_set",
            label = "Wi‑Fi toggle",
            category = "System",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "cmd wifi set-wifi-enabled",
            fields = listOf(HostWorkflowField("enabled", "Enable", "true / false", required = true)),
        ),
        HostWorkflowActionDef(
            id = "volume_set",
            label = "Adjust media volume",
            category = "System",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Set STREAM_MUSIC volume (commonly 0–15)",
            fields = listOf(HostWorkflowField("value", "Volume", "e.g. 8", required = true)),
        ),
        HostWorkflowActionDef(
            id = "screen_observe",
            label = "Observe screen",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "uiautomator dump: foreground app + view tree summary",
            fields = listOf(HostWorkflowField("onlyInteractive", "Interactive nodes only", "true/false, default true")),
        ),
        HostWorkflowActionDef(
            id = "screen_click",
            label = "Tap coordinates",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Fallback: accessibility gesture → cmd input → bin input",
            fields = listOf(
                HostWorkflowField("x", "X", required = true),
                HostWorkflowField("y", "Y", required = true),
            ),
        ),
        HostWorkflowActionDef(
            id = "screen_double_click",
            label = "Double-tap coordinates",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            fields = listOf(
                HostWorkflowField("x", "X", required = true),
                HostWorkflowField("y", "Y", required = true),
            ),
        ),
        HostWorkflowActionDef(
            id = "screen_long_press",
            label = "Long-press coordinates",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            fields = listOf(
                HostWorkflowField("x", "X", required = true),
                HostWorkflowField("y", "Y", required = true),
                HostWorkflowField("durationMs", "Duration ms", "Default 800"),
            ),
        ),
        HostWorkflowActionDef(
            id = "screen_swipe",
            label = "Swipe screen",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            fields = listOf(
                HostWorkflowField("x1", "Start X", required = true),
                HostWorkflowField("y1", "Start Y", required = true),
                HostWorkflowField("x2", "End X", required = true),
                HostWorkflowField("y2", "End Y", required = true),
                HostWorkflowField("durationMs", "Duration ms", "Default 300"),
            ),
        ),
        HostWorkflowActionDef(
            id = "screen_scroll",
            label = "Scroll screen",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Scroll by direction (up/down/left/right), mapped internally to a swipe",
            fields = listOf(
                HostWorkflowField("direction", "Direction", "up / down / left / right", required = true),
                HostWorkflowField("distanceRatio", "Amount", "0.15–0.8, default 0.45"),
                HostWorkflowField("durationMs", "Duration ms", "Default 350"),
            ),
        ),
        HostWorkflowActionDef(
            id = "screen_input_text",
            label = "Paste/input text",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "CJK goes via clipboard+paste; auto fallback to Ctrl+V / ASCII input text",
            fields = listOf(HostWorkflowField("text", "Text", required = true)),
        ),
        HostWorkflowActionDef(
            id = "screen_key",
            label = "Send key",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "back/home/recents prefer accessibility global actions, then fall back to keyevent",
            fields = listOf(HostWorkflowField("key", "Key", "back/home/recents/enter/delete/paste/power", required = true)),
        ),
        HostWorkflowActionDef(
            id = "screen_capture",
            label = "Take screenshot",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            fields = listOf(HostWorkflowField("path", "Save path", "/sdcard/Download/taixu-screen.png", required = true)),
        ),
        HostWorkflowActionDef(
            id = "gui_pilot",
            label = "Agent GUI test-flight loop",
            category = "GUI",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Local loop: observe screen → Model outputs one JSON step → tap/input. Does not use the chat sub-Agent Lane.",
            fields = listOf(
                HostWorkflowField("goal", "Goal", "Optional, defaults to variable GUI_GOAL"),
                HostWorkflowField("package", "Target package", "Optional, defaults to TARGET_PACKAGE"),
                HostWorkflowField("maxSteps", "Max steps", "Default 18"),
            ),
        ),
        HostWorkflowActionDef(
            id = "toast",
            label = "Show Toast",
            category = "Interaction",
            privilege = HostWorkflowPrivilege.NONE,
            fields = listOf(HostWorkflowField("text", "Content", required = true)),
        ),
        HostWorkflowActionDef(
            id = "vibrate",
            label = "Vibrate",
            category = "Interaction",
            privilege = HostWorkflowPrivilege.NONE,
            fields = listOf(HostWorkflowField("durationMs", "Duration ms", "Default 200")),
        ),
        HostWorkflowActionDef(
            id = "clipboard_set",
            label = "Write clipboard",
            category = "Interaction",
            privilege = HostWorkflowPrivilege.NONE,
            fields = listOf(HostWorkflowField("text", "Text", required = true)),
        ),
        HostWorkflowActionDef(
            id = "clipboard_get",
            label = "Read clipboard",
            category = "Interaction",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Write the result to the CLIPBOARD variable",
        ),
        HostWorkflowActionDef(
            id = "notification",
            label = "Send notification",
            category = "Interaction",
            privilege = HostWorkflowPrivilege.NONE,
            description = "Post a TaiXu workflow notification in the notification shade",
            fields = listOf(
                HostWorkflowField("title", "Title", required = true),
                HostWorkflowField("text", "Body", required = true),
            ),
        ),
        HostWorkflowActionDef(
            id = "shell",
            label = "Privileged Shell",
            category = "Advanced",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Run arbitrary host shell under Shizuku/Root (high risk)",
            fields = listOf(HostWorkflowField("command", "Command", "e.g. dumpsys window | head", required = true, multiline = true)),
        ),
        HostWorkflowActionDef(
            id = "cmd",
            label = "cmd service call",
            category = "Advanced",
            privilege = HostWorkflowPrivilege.PRIVILEGED,
            description = "Run /system/bin/cmd <service> …",
            fields = listOf(
                HostWorkflowField("service", "Service name", "e.g. wifi / activity / package", required = true),
                HostWorkflowField("args", "Arguments", "set-wifi-enabled enabled", multiline = true),
            ),
        ),
    ) + VirtualScreenWorkflowActions.all

    fun find(id: String): HostWorkflowActionDef? = all.firstOrNull { it.id == id }

    fun grouped(): Map<String, List<HostWorkflowActionDef>> = all.groupBy { it.category }
}
