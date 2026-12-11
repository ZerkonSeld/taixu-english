package top.wkbin.taixu.harness.directory

import kotlinx.serialization.json.Json as SerializationJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import top.wkbin.taixu.harness.ApiFunctionDefinition
import top.wkbin.taixu.harness.ApiToolDefinition
import top.wkbin.taixu.harness.approval.TrustedToolRiskPolicy

/**
 * 宿主能力目录 —— host 工具 direct / deferred 拆分与动作分类的唯一事实源。
 *
 * 借鉴 pi 的工具暴露分级（exposure）：
 * - DIRECT：高频动作保留在 provider 工具面的 host 声明里，schema 与审批矩阵不变；
 * - DEFERRED：低频管理动作与虚拟屏原语不进每轮工具声明（消除巨型 action 枚举与
 *   上千字说明的 prompt 负担），由模型经 use_capability(list/inspect/call, server="host")
 *   按需发现与调用；inspect 结果是普通工具结果，天然随分支回放，无需额外激活状态；
 * - HIDDEN：从 inspect 清单移除，且在调用入口真正拒绝执行——不只是提示词摘除。
 *
 * 审批语义保证：deferred 调用经 [flattenToHostArgs] 展平后套用与直接 host 调用
 * 完全一致的风险矩阵（ApprovalPolicyEngine 委派），ASSISTED 的 GUI 放行、
 * PLAN 的只读约束、critical 判定均不因路由改变。
 *
 * 不变量（由 HostCapabilityDirectoryTest 锁定）：DIRECT ∪ DEFERRED 覆盖宿主执行器
 * 支持的全部动作，且两个集合不相交。
 */
object HostCapabilityDirectory {

    /** use_capability 中指向本域的 server id（内置能力域，与 MCP 服务器 id 共用同一代理入口）。 */
    const val SERVER_ID = "host"

    /** 必须是本 object 的首个属性：PARAM_POOL 等后续初始化器会经由 jsonObj() 读到它。 */
    private val Json = SerializationJson

    /** 保留在 provider 工具面的高频动作。 */
    val DIRECT_ACTIONS: List<String> = listOf(
        "status", "exec", "settings_get", "package_list", "app_list", "logcat", "device_status", "notifications_inbox", "reminder_list",
        "screen_observe", "screen_click", "screen_double_click", "screen_long_press",
        "screen_swipe", "screen_scroll", "screen_input_text", "paste_text", "screen_key", "app_launch",
        // 多步手机 GUI 必须走分身虚拟屏，放进 direct 以免模型只会点主屏 screen_*/app_launch。
        "virtual_screen_task",
    )

    /** 迁入按需发现域的低频管理动作与虚拟屏原语。 */
    data class DeferredAction(
        val name: String,
        val description: String,
        val params: List<String>,
        val required: List<String> = emptyList(),
    )

    val DEFERRED_ACTIONS: List<DeferredAction> = listOf(
        DeferredAction(
            "settings_put", "Modify real Android system settings (requires Shizuku or Root, needs approval).", listOf("namespace", "key", "value"), listOf("key", "value"),
        ),
        DeferredAction("package_disable", "Disable a real Android app (requires Shizuku or Root).", listOf("package"), listOf("package")),
        DeferredAction("package_enable", "Re-enable a disabled real Android app (requires Shizuku or Root).", listOf("package"), listOf("package")),
        DeferredAction(
            "package_uninstall_user", "Uninstall an app for a specific Android user; system apps can usually be restored with install-existing, but their data may be lost (critical).", listOf("package", "user"), listOf("package"),
        ),
        DeferredAction("app_freeze", "Freeze a real Android app (requires Shizuku or Root).", listOf("package"), listOf("package")),
        DeferredAction("app_unfreeze", "Unfreeze a real Android app (requires Shizuku or Root).", listOf("package"), listOf("package")),
        DeferredAction("app_grant_permission", "Grant a runtime permission to a real Android app (requires Shizuku or Root).", listOf("package", "permission"), listOf("package", "permission")),
        DeferredAction(
            "reminder_manage",
            "Create or cancel an offline exact alarm reminder (create needs text + delay_minutes or local_date/local_time; cancel needs id).",
            listOf("op", "text", "local_date", "local_time", "delay_minutes", "zone_id", "id"),
            listOf("op"),
        ),
        DeferredAction(
            "screen_capture", "Write a real home-screen screenshot to the given path (requires Shizuku or Root).", listOf("path"), listOf("path"),
        ),
        DeferredAction(
            "virtual_screen_ensure",
            "Set up a session on a separate Shower virtual screen (requires Shizuku or Root, does not affect the main screen at all)." +
                "Opens the chat \"Clone\" page to show the screen, with progress via system notifications; does not rely on \"Display over other apps\".",
            listOf("session"),
        ),
        DeferredAction("virtual_screen_launch", "Launch the target app on the virtual screen (create the screen with virtual_screen_ensure first).", listOf("package", "session"), listOf("package")),
        DeferredAction(
            "virtual_screen_screenshot",
            "Capture the virtual screen. Without path, the image is attached directly to the tool result, no need to read it; use only when the main model needs to see the screen itself.",
            listOf("path", "session"),
        ),
        DeferredAction(
            "virtual_screen_click", "Tap the virtual screen. Coordinates are 0–1000 relative positions (top-left 0,0), not pixels; do not rescale from the screenshot.", listOf("x", "y", "session"), listOf("x", "y"),
        ),
        DeferredAction(
            "virtual_screen_double_click", "Double-tap the virtual screen. Coordinates are 0–1000 relative positions, not pixels.", listOf("x", "y", "session"), listOf("x", "y"),
        ),
        DeferredAction(
            "virtual_screen_long_press", "Long-press the virtual screen. Coordinates are 0–1000 relative positions, not pixels.", listOf("x", "y", "duration_ms", "session"), listOf("x", "y"),
        ),
        DeferredAction(
            "virtual_screen_swipe", "Swipe on the virtual screen. Start and end points are 0–1000 relative coordinates, not pixels.", listOf("x1", "y1", "x2", "y2", "duration_ms", "session"), listOf("x1", "y1", "x2", "y2"),
        ),
        DeferredAction("virtual_screen_scroll", "Scroll on the virtual screen.", listOf("direction", "distance_ratio", "duration_ms", "session"), listOf("direction")),
        DeferredAction("virtual_screen_key", "Send a key to the virtual screen (back/home/recents/enter/delete/paste/power).", listOf("key", "session"), listOf("key")),
        DeferredAction("virtual_screen_back", "Inject the back key into the virtual screen (equivalent to virtual_screen_key key=back).", listOf("session")),
        DeferredAction(
            "virtual_screen_input_text",
            "Type text into the virtual screen (Chinese goes via clipboard paste). Typing on the virtual screen must use this action; paste_text and screen_input_text type into the main screen's focus and will switch away the app on the virtual screen.",
            listOf("text", "session"), listOf("text"),
        ),
        DeferredAction("virtual_screen_set_text", "Replace the virtual screen input field text (empty text clears it).", listOf("text", "session"), listOf("text")),
        DeferredAction("virtual_screen_wait", "Wait for the virtual screen UI to settle; duration_ms may be 0.", listOf("duration_ms", "session"), listOf("duration_ms")),
        DeferredAction("virtual_screen_close", "Release the virtual screen; call after a round of virtual screen operations is done.", listOf("session")),
        DeferredAction("virtual_screen_show", "Open the chat \"Clone\" page to view the virtual screen.", listOf("session")),
        DeferredAction("virtual_screen_hide", "Dismiss the Clone task progress notification. Do not call this action unless the user explicitly asks.", listOf("session")),
    )

    /** 目录级隐藏：inspect 不列出，调用入口拒绝。当前为空，作为 hidden 暴露级别的执行位。 */
    private val HIDDEN_ACTIONS: Set<String> = emptySet()

    /** PLAN 只读门禁引用的宿主只读动作（自 ApprovalPolicyEngine 迁入，动作分类统一归目录）。 */
    val READ_ONLY_ACTIONS: Set<String> = TrustedToolRiskPolicy.readOnlyHostActions

    /** ASSISTED 自动放行动作与审批引擎使用同一可信策略目录。 */
    val GUI_ASSISTED_ACTIONS: Set<String> = TrustedToolRiskPolicy.assistedHostActions

    fun isDeferred(action: String): Boolean = deferredNames.contains(action)
    fun isHidden(action: String): Boolean = action in HIDDEN_ACTIONS
    fun isVirtualScreenAction(action: String): Boolean = action.startsWith("virtual_screen_")
    fun deferredAction(action: String): DeferredAction? = DEFERRED_ACTIONS.firstOrNull { it.name == action }

    /** use_capability(args) 是否为指向本域的 call（rawToolName 必须是 use_capability 代理）。 */
    fun isCapabilityCall(args: JsonObject, rawToolName: String?): Boolean {
        if (rawToolName != "use_capability") return false
        if (args.stringOf("action")?.lowercase() != "call") return false
        return args.stringOf("server")?.trim()?.lowercase() == SERVER_ID
    }

    /** 把 use_capability(call, server="host") 参数展平为等价的 host 工具参数：arguments + action=tool。 */
    fun flattenToHostArgs(args: JsonObject): JsonObject =
        flattenHostArgs(
            tool = args.stringOf("tool")?.trim().orEmpty(),
            callArgs = args["arguments"] as? JsonObject ?: JsonObject(emptyMap()),
        )

    /** 把直接给出的调用参数展平为 host 参数（codemode 脚本与 use_capability call 共用）。 */
    fun flattenHostArgs(tool: String, callArgs: JsonObject): JsonObject {
        val flattened = LinkedHashMap(callArgs)
        flattened["action"] = JsonPrimitive(tool)
        return JsonObject(flattened)
    }

    /** direct 动作列表（virtual_screen_task 按开关裁剪）。 */
    fun directActions(includeVirtualScreen: Boolean = true): List<String> =
        if (includeVirtualScreen) DIRECT_ACTIONS else DIRECT_ACTIONS.filterNot(::isVirtualScreenAction)

    /** provider 工具面里 host 声明的 action 枚举 JSON 片段（逐字节稳定）。 */
    fun directActionsJson(includeVirtualScreen: Boolean = true): String =
        directActions(includeVirtualScreen).joinToString(",") { "\"$it\"" }

    /**
     * 执行器实际接受的参数校验 schema（direct ∪ deferred 并集）。
     * 参数校验必须反映**执行器接受面**而非 provider 声明面：旧会话的直接
     * `host + virtual_screen_*` 调用（重放、沙箱直调、模型历史模仿）在校验层
     * 仍然合法，由审批矩阵按原语义把关；provider 声明面只宣告 direct 用于
     * prompt 减负，不能作为校验依据。
     */
    fun validationSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            put(
                "action",
                buildJsonObject {
                    put("type", "string")
                    put(
                        "enum",
                        JsonArray(
                            (DIRECT_ACTIONS + DEFERRED_ACTIONS.map { it.name }).map { JsonPrimitive(it) },
                        ),
                    )
                },
            )
            PARAM_POOL.forEach { (key, schema) -> put(key, schema) }
        }
        put("required", JsonArray(listOf(JsonPrimitive("action"))))
    }

    /** use_capability list 中本域的摘要行。 */
    /** use_capability list 中本域的摘要行。 */
    fun listSummaryLine(includeVirtualScreen: Boolean = true): String {
        val count = DEFERRED_ACTIONS.count {
            it.name !in HIDDEN_ACTIONS && (includeVirtualScreen || !isVirtualScreenAction(it.name))
        }
        return "- $SERVER_ID · Host low-frequency capability domain (built-in) · $count tools · always available"
    }

    /** use_capability inspect 清单（HIDDEN 与已关闭的虚拟屏动作不出现在清单中）。 */
    fun inspectListing(includeVirtualScreen: Boolean = true): String {
        val visible = DEFERRED_ACTIONS.filter {
            it.name !in HIDDEN_ACTIONS && (includeVirtualScreen || !isVirtualScreenAction(it.name))
        }
        val rendered = visible.joinToString("\n\n") { action ->
            buildString {
                appendLine("### ${action.name}")
                appendLine(action.description)
                appendLine("Parameters: ${schemaFor(action.name).toString().take(1200)}")
            }
        }
        return "Host low-frequency capability domain (server=\"$SERVER_ID\") tool list (${visible.size}):\n" +
            "Usage: use_capability(action=\"call\", server=\"$SERVER_ID\", tool=\"<tool name>\", arguments={...})." +
            "Approval and privilege requirements are the same as direct host calls; read-only query actions are available directly on the host tool without going through this domain.\n$rendered"
    }

    /** 单个 deferred 动作的参数 schema（从共享参数池按动作选择）。 */
    fun schemaFor(action: String): JsonObject {
        val deferred = deferredAction(action) ?: return JsonObject(emptyMap())
        return buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                deferred.params.forEach { key -> PARAM_POOL[key]?.let { put(key, it) } }
            }
            if (deferred.required.isNotEmpty()) {
                put("required", JsonArray(deferred.required.map { JsonPrimitive(it) }))
            }
        }
    }

    /**
     * 保留在 provider 工具面的 host 工具声明（自 ProviderClient 迁入）：
     * 高频查询/特权命令/主屏 GUI 直接可用；[includeVirtualScreen]=false 时完全剔除虚拟屏提示词与参数。
     */
    fun directHostTool(includeVirtualScreen: Boolean = true): ApiToolDefinition = ApiToolDefinition(
        function = ApiFunctionDefinition(
            name = "host",
            description = top.wkbin.taixu.harness.prompt.PromptResourceLoader.read(
                if (includeVirtualScreen) "prompts/tools/host-virtual-screen.txt" else "prompts/tools/host-main-screen.txt",
            ),
            parameters = Json.parseToJsonElement(
                buildDirectHostSchemaJson(includeVirtualScreen),
            ).jsonObject,
        ),
    )

    private fun buildDirectHostSchemaJson(includeVirtualScreen: Boolean): String {
        val baseProps =
            """"action":{"type":"string","enum":[${directActionsJson(includeVirtualScreen)}]},""" +
                """"command":{"type":"string","description":"Raw Host command, used only by exec"},""" +
                """"namespace":{"type":"string","enum":["system","secure","global"],"description":"Settings namespace for settings_get/settings_put"},""" +
                """"key":{"type":"string","description":"System settings key name, or the key name for screen_key (back/home/recents/enter/delete/paste/power)"},""" +
                """"value":{"type":"string","description":"Value for settings_put"},""" +
                """"text":{"type":"string","description":"Text that screen_input_text/paste_text types into the main screen focus"},""" +
                """"x":{"type":"integer","description":"Physical pixel X for main-screen tap/double-tap/long-press"},""" +
                """"y":{"type":"integer","description":"Physical pixel Y for main-screen tap/double-tap/long-press"},""" +
                """"x1":{"type":"integer","description":"swipe start physical pixel X"},""" +
                """"y1":{"type":"integer","description":"swipe start physical pixel Y"},""" +
                """"x2":{"type":"integer","description":"swipe end physical pixel X"},""" +
                """"y2":{"type":"integer","description":"swipe end physical pixel Y"},""" +
                """"duration_ms":{"type":"integer","description":"swipe/long_press/scroll duration in milliseconds"},""" +
                """"direction":{"type":"string","enum":["up","down","left","right"],"description":"screen_scroll direction"},""" +
                """"distance_ratio":{"type":"number","description":"screen_scroll amount 0.15-0.8"},""" +
                """"package":{"type":"string","description":"Android package name for app operations or logcat PID filtering (e.g. com.tencent.mm)"},""" +
                """"query":{"type":"string","description":"Package or app name search term for app_list"},""" +
                """"include_system":{"type":"boolean","description":"Whether app_list shows system apps, default false"},""" +
                """"limit":{"type":"integer","minimum":1,"maximum":200,"description":"Number of app_list results, default 50"},""" +
                """"filter":{"type":"string","description":"Optional literal filter term for package_list"},""" +
                """"tail_lines":{"type":"integer","minimum":1,"maximum":2000,"description":"Number of logcat lines returned, default 200"},""" +
                """"tag":{"type":"string","description":"Optional logcat tag"},""" +
                """"priority":{"type":"string","enum":["V","D","I","W","E","F"],"description":"Minimum logcat priority, default V"},""" +
                """"keyword":{"type":"string","description":"Optional logcat keyword (case-insensitive)"},""" +
                """"port":{"type":"integer","minimum":1,"maximum":65535,"description":"Wireless ADB port (e.g. 12345), optionally specified explicitly for logcat"}"""
        val vsProps = if (!includeVirtualScreen) "" else {
            ""","goal":{"type":"string","description":"virtual_screen_task: one clear, complete, directly actionable task goal"},""" +
                """"ack":{"type":"string","description":"virtual_screen_task: one natural sentence telling the user you are on it"},""" +
                """"allow":{"type":"array","items":{"type":"string","enum":["send","delete"]},"description":"Actions the user explicitly requested in this message that may run in the App without further confirmation: send for sending messages/replies/comments/posts, delete for deleting/cleaning up; omit or use an empty array if the user did not explicitly ask"},""" +
                """"workflow_name":{"type":"string","description":"virtual_screen_task: Workflow name to save when it succeeds without manual intervention"},""" +
                """"max_steps":{"type":"integer","minimum":1,"maximum":30,"description":"Maximum steps for virtual_screen_task, default 20"},""" +
                """"session":{"type":"string","description":"Virtual screen session ID, default default"},""" +
                """"main_screen":{"type":"boolean","description":"Pass true for app_launch/screen_* only when the user explicitly asks to operate the current screen of the real device; by default taking over the main screen foreground is forbidden"}"""
        }
        return """{"type":"object","properties":{$baseProps$vsProps},"required":["action"]}"""
    }

    /** 共享参数池：与原 host 工具 schema 同源，按动作在 [schemaFor] 中选取。 */
    private val PARAM_POOL: Map<String, JsonObject> = mapOf(
        "namespace" to jsonObj("""{"type":"string","enum":["system","secure","global"],"description":"Settings namespace"}"""),
        "key" to jsonObj("""{"type":"string","description":"Key name for screen_key (back/home/recents/enter/delete/paste/power)"}"""),
        "value" to jsonObj("""{"type":"string","description":"Value for settings_put"}"""),
        "op" to jsonObj("""{"type":"string","enum":["create","cancel"],"description":"reminder_manage operation type"}"""),
        "local_date" to jsonObj("""{"type":"string","description":"Local date YYYY-MM-DD (e.g. 2026-12-10)"}"""),
        "local_time" to jsonObj("""{"type":"string","description":"Local time HH:MM (e.g. 08:30)"}"""),
        "delay_minutes" to jsonObj("""{"type":"integer","minimum":1,"maximum":43200,"description":"Delay in minutes from now before triggering"}"""),
        "zone_id" to jsonObj("""{"type":"string","description":"Optional IANA time zone name (e.g. Asia/Shanghai)"}"""),
        "id" to jsonObj("""{"type":"string","description":"ID of the reminder to cancel"}"""),
        "text" to jsonObj("""{"type":"string","description":"Text to type/replace"}"""),
        "x" to jsonObj("""{"type":"integer","description":"Virtual screen tap X (0-1000 relative position, top-left 0,0)"}"""),
        "y" to jsonObj("""{"type":"integer","description":"Virtual screen tap Y (0-1000 relative position)"}"""),
        "x1" to jsonObj("""{"type":"integer","description":"Virtual screen swipe start X (0-1000 relative coordinate)"}"""),
        "y1" to jsonObj("""{"type":"integer","description":"Virtual screen swipe start Y (0-1000 relative coordinate)"}"""),
        "x2" to jsonObj("""{"type":"integer","description":"Virtual screen swipe end X (0-1000 relative coordinate)"}"""),
        "y2" to jsonObj("""{"type":"integer","description":"Virtual screen swipe end Y (0-1000 relative coordinate)"}"""),
        "duration_ms" to jsonObj("""{"type":"integer","description":"Duration in milliseconds"}"""),
        "direction" to jsonObj("""{"type":"string","enum":["up","down","left","right"],"description":"Scroll direction"}"""),
        "distance_ratio" to jsonObj("""{"type":"number","description":"Scroll amount 0.15-0.8"}"""),
        "package" to jsonObj("""{"type":"string","description":"Android package name (e.g. com.tencent.mm)"}"""),
        "path" to jsonObj("""{"type":"string","description":"Save path"}"""),
        "permission" to jsonObj("""{"type":"string","description":"Android permission name"}"""),
        "query" to jsonObj("""{"type":"string","description":"Search term"}"""),
        "include_system" to jsonObj("""{"type":"boolean","description":"Whether to show system apps"}"""),
        "limit" to jsonObj("""{"type":"integer","minimum":1,"maximum":200,"description":"Number of results"}"""),
        "user" to jsonObj("""{"type":"integer","minimum":0,"maximum":999,"description":"Android user ID, default 0"}"""),
        "filter" to jsonObj("""{"type":"string","description":"Optional literal filter term"}"""),
        "tail_lines" to jsonObj("""{"type":"integer","minimum":1,"maximum":2000,"description":"Number of lines to return"}"""),
        "tag" to jsonObj("""{"type":"string","description":"Optional tag"}"""),
        "priority" to jsonObj("""{"type":"string","enum":["V","D","I","W","E","F"],"description":"Minimum priority"}"""),
        "keyword" to jsonObj("""{"type":"string","description":"Optional keyword (case-insensitive)"}"""),
        "port" to jsonObj("""{"type":"integer","minimum":1,"maximum":65535,"description":"Wireless ADB port"}"""),
        "goal" to jsonObj("""{"type":"string","description":"One clear, complete, directly actionable Task goal"}"""),
        "ack" to jsonObj("""{"type":"string","description":"One natural sentence telling the user you're on it"}"""),
        "allow" to jsonObj(
            """{"type":"array","items":{"type":"string","enum":["send","delete"]},"description":"Actions the user explicitly asked to be done directly: send/delete"}""",
        ),
        "workflow_name" to jsonObj("""{"type":"string","description":"On success with no manual intervention, save as an editable Workflow with this name"}"""),
        "max_steps" to jsonObj("""{"type":"integer","minimum":1,"maximum":30,"description":"Maximum number of steps, default 20"}"""),
        "session" to jsonObj(
            """{"type":"string","description":"Virtual display Session ID, default default; different Sessions map to independent virtual displays, allowing multiple apps to be controlled in parallel"}""",
        ),
        "main_screen" to jsonObj(
            """{"type":"boolean","description":"Pass true for app_launch/screen_* only when the user explicitly asks to operate the real device's current screen"}""",
        ),
    )

    private val deferredNames: Set<String> = DEFERRED_ACTIONS.map { it.name }.toSet()

    private fun JsonObject.stringOf(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }

    private fun jsonObj(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject
}
