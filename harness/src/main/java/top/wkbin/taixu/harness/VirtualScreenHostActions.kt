package top.wkbin.taixu.harness

import java.io.File
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.wkbin.taixu.core.datastore.AgentPreferences
import top.wkbin.taixu.harness.skill.PhoneSkillCoordinator
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.runtime.gui.GuiKey
import top.wkbin.taixu.runtime.gui.GuiPrimitive
import top.wkbin.taixu.runtime.gui.ScrollDirection
import top.wkbin.taixu.runtime.virtualdisplay.TwinPhonePresence
import top.wkbin.taixu.runtime.virtualdisplay.VirtualDisplayCoordinator
import top.wkbin.taixu.runtime.virtualdisplay.VirtualScreenToolkit
import kotlinx.coroutines.delay

/**
 * host 工具里 virtual_screen_* 的执行体。从 [ToolExecutor] 拆出来，避免那个文件继续涨过行数棘轮。
 */
internal class VirtualScreenHostActions(
    private val coordinator: VirtualDisplayCoordinator?,
    private val toolkit: VirtualScreenToolkit?,
    private val packageNamePattern: Regex,
    private val requireHostIdentifier: (JsonObject, String, Regex) -> String,
    private val requireString: (JsonObject, String) -> String,
    private val requireInt: (JsonObject, String) -> Int,
    private val optionalLong: (JsonObject, String, Long, Long, Long) -> Long,
    private val optionalSession: (JsonObject) -> String,
    private val providerClient: ProviderClient? = null,
    private val preferences: AgentPreferences? = null,
    private val attachImage: (String) -> Unit = {},
    private val services: PhoneAgentServices? = null,
    private val canInject: () -> Boolean = { true },
    private val fallbackMainModel: (suspend () -> ModelConfig)? = null,
    private val phoneSkillCoordinator: PhoneSkillCoordinator? = null,
) {
    suspend fun execute(action: String, args: JsonObject): Pair<Boolean, String> = when (action) {
        "virtual_screen_ensure" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            val displayId = coordinator.ensureVirtualDisplay(session)
            if (displayId == null) {
                false to coordinator.creationFailure(session)
            } else {
                coordinator.reveal(session, "Waiting to open app")
                true to "Virtual screen ready: session=$session displayId=$displayId." +
                    "The chat \"Clone\" page is open; a newly created screen may be black if no app is on it." +
                    "The screen will show content after you open an app with virtual_screen_launch." +
                    "Hand multi-step operations to virtual_screen_task; take screenshots only when you need to see the screen yourself." +
                    "Tap coordinates are 0–1000 relative positions; type with virtual_screen_input_text"
            }
        }
        "virtual_screen_launch" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            val packageName = requireHostIdentifier(args, "package", packageNamePattern)
            if (!canInject()) return false to "Operation aborted: the virtual screen task was paused or manually taken over"
            if (coordinator.getDisplayId(session) == null &&
                coordinator.ensureVirtualDisplay(session) == null
            ) {
                return false to coordinator.creationFailure(session)
            }
            if (!canInject()) return false to "App launch aborted: the task was paused or manually taken over"
            val res = coordinator.launchApp(session, packageName)
            if (res) {
                coordinator.reveal(session, "Launch $packageName")
                true to "App launched on virtual screen: $packageName (session=$session " +
                    "displayId=${coordinator.getDisplayId(session)})." +
                    "View the screen on the chat \"Clone\" page; step progress is shown in the system notification."
            } else {
                coordinator.reveal(session, "Launch failed $packageName")
                false to "Virtual screen failed to launch app: $packageName (check that the package name is an installed app)"
            }
        }
        "virtual_screen_screenshot" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            if (coordinator.getDisplayId(session) == null) {
                return false to "Virtual screen not created (session=$session): call virtual_screen_ensure first"
            }
            val hiddenShot = coordinator.reveal(session, "Taking screenshot")
            val shot = coordinator.requestScreenshot(session)
                ?: return false to "Virtual screen screenshot failed (session=$session): both screencap/Binder channels unavailable; see the [Shower] logs in runtime.log"
            val (width, height) = imageDimensions(shot)
            val mime = imageMimeType(shot)
            val dataUrl = "data:$mime;base64," + Base64.getEncoder().encodeToString(shot)
            attachImage(ImagePayloadCompressor.downscaleDataUrl(dataUrl))
            val saved = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().takeIf { it.isNotEmpty() }?.let { targetPath ->
                runCatching {
                    val file = File(targetPath)
                    file.parentFile?.mkdirs()
                    file.writeBytes(shot)
                    targetPath
                }.getOrNull()
            }
            true to buildString {
                append("Virtual screen screenshot attached to this result")
                if (width > 0 && height > 0) append(", physical resolution ${width}×${height}")
                append(", ${shot.size} bytes ($mime).")
                append("Use 0–1000 relative coordinates for tap, double-tap, long-press and swipe; the top-left is 0,0. Do not use pixels, and do not rescale based on the screenshot.")
                append("Use virtual_screen_input_text to type text. paste_text and screen_input_text type into the main screen focus and will switch the app away from the virtual screen.")
                if (saved != null) append(" File copy: $saved.")
                hiddenShot?.let { append(' ').append(it) }
            }
        }
        "virtual_screen_input_text", "virtual_screen_set_text" -> {
            val toolkit = toolkit ?: return false to "Virtual screen Tool not initialized"
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            if (coordinator.getDisplayId(session) == null) {
                return false to "Virtual screen not created (session=$session): call virtual_screen_ensure first"
            }
            val text = requireString(args, "text")
            val result = if (action == "virtual_screen_set_text") toolkit.setText(session, text, canInject)
                else toolkit.execute(session, GuiPrimitive.PasteText(text), canInject)
            val hiddenStep = coordinator.reveal(session, result.message)
            result.success to if (hiddenStep == null) result.message else "${result.message} $hiddenStep"
        }
        "virtual_screen_type_secret" -> {
            val toolkit = toolkit ?: return false to "Virtual screen Tool not initialized"
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            if (coordinator.getDisplayId(session) == null) {
                return false to "Virtual screen not created (session=$session): call virtual_screen_ensure first"
            }
            val secretId = requireString(args, "secret_id").trim()
            val secret = services?.secretVault?.resolveSecret(secretId)
                ?: return false to "Credential ID \"$secretId\" not found; add it first in Settings → Phone operation model → Zero-plaintext credential vault"
            val result = toolkit.typeSecret(session, secret, canInject)
            val hiddenStep = coordinator.reveal(session, "Fill in credential $secretId")
            result.success to if (hiddenStep == null) "${result.message} (id=$secretId)" else "${result.message} (id=$secretId) $hiddenStep"
        }
        "virtual_screen_observe" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            if (coordinator.getDisplayId(session) == null) {
                return false to "Virtual screen not created (session=$session): call virtual_screen_ensure first"
            }
            val obs = coordinator.observeDisplayTree(session, onlyInteractive = true)
                ?: return false to "Could not read the virtual screen accessibility node tree (the Accessibility service may not be enabled yet, or the screen is custom-drawn); fall back to virtual_screen_screenshot"
            val size = coordinator.getVideoSize(session) ?: (1080 to 2400)
            true to top.wkbin.taixu.runtime.gui.AccessibilityNodeTreeReader.formatIndexedForPhoneAgent(obs, size.first, size.second, maxNodes = 80)
        }
        "virtual_screen_click",
        "virtual_screen_double_click",
        "virtual_screen_long_press",
        "virtual_screen_swipe",
        "virtual_screen_scroll",
        "virtual_screen_key",
        -> {
            val toolkit = toolkit ?: return false to "Virtual screen Tool not initialized"
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            val primitive = when (action) {
                "virtual_screen_click" -> {
                    val (x, y) = relativePoint(session, requireInt(args, "x"), requireInt(args, "y"))
                        ?: return false to relativePointUnavailable(session)
                    GuiPrimitive.Tap(x, y)
                }
                "virtual_screen_double_click" -> {
                    val (x, y) = relativePoint(session, requireInt(args, "x"), requireInt(args, "y"))
                        ?: return false to relativePointUnavailable(session)
                    GuiPrimitive.DoubleTap(x, y)
                }
                "virtual_screen_long_press" -> {
                    val (x, y) = relativePoint(session, requireInt(args, "x"), requireInt(args, "y"))
                        ?: return false to relativePointUnavailable(session)
                    GuiPrimitive.LongPress(
                        x = x,
                        y = y,
                        durationMs = optionalLong(args, "duration_ms", 800L, 200L, 5_000L),
                    )
                }
                "virtual_screen_swipe" -> {
                    val (x1, y1) = relativePoint(session, requireInt(args, "x1"), requireInt(args, "y1"))
                        ?: return false to relativePointUnavailable(session)
                    val (x2, y2) = relativePoint(session, requireInt(args, "x2"), requireInt(args, "y2"))
                        ?: return false to relativePointUnavailable(session)
                    GuiPrimitive.Swipe(
                        x1 = x1,
                        y1 = y1,
                        x2 = x2,
                        y2 = y2,
                        durationMs = optionalLong(args, "duration_ms", 300L, 50L, 5_000L),
                    )
                }
                "virtual_screen_scroll" -> GuiPrimitive.Scroll(
                    direction = when (args["direction"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                        "up" -> ScrollDirection.UP
                        "down" -> ScrollDirection.DOWN
                        "left" -> ScrollDirection.LEFT
                        "right" -> ScrollDirection.RIGHT
                        else -> return false to "screen_scroll requires direction: up/down/left/right"
                    },
                    distanceRatio = args["distance_ratio"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0.45f,
                    durationMs = optionalLong(args, "duration_ms", 350L, 50L, 5_000L),
                )
                else -> {
                    val key = GuiKey.parse(requireString(args, "key"))
                        ?: return false to "Unknown key: supported are back/home/recents/enter/delete/paste/power"
                    GuiPrimitive.Key(key)
                }
            }
            val result = toolkit.execute(session, primitive, canInject)
            val hiddenStep = coordinator.reveal(session, result.message)
            result.success to if (hiddenStep == null) result.message else "${result.message} $hiddenStep"
        }
        "virtual_screen_close" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            coordinator.closeSession(session)
            TwinPhonePresence.unpinMini()
            true to "Closed virtual screen Session: $session"
        }
        "virtual_screen_show" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            if (coordinator.getDisplayId(session) == null &&
                coordinator.ensureVirtualDisplay(session) == null
            ) {
                return false to coordinator.creationFailure(session)
            }
            coordinator.showOverlay(session)
            coordinator.reveal(session, "Showing screen")
            true to "Opened the chat \"Clone\" page (session=$session): the screen is in the Tab, progress goes through system notifications; the user can intervene by touch."
        }
        "virtual_screen_task" -> {
            val client = providerClient ?: return false to "The phone operation model isn't connected yet."
            val prefs = preferences ?: return false to "The phone operation model isn't connected yet."
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val toolkit = toolkit ?: return false to "Virtual screen Tool not initialized"
            // 任务强制走 default：预览 Surface 只挂这一路，避免多 session 建第二块 VD 抢黑。
            val session = VirtualDisplayCoordinator.DEFAULT_SESSION_ID
            val goal = requireString(args, "goal")
            val packageName = args["package"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            // 外卖/多页表单常超 12 步；默认 20、上限 30，避免中途被硬截断。
            val maxSteps = optionalLong(args, "max_steps", 20L, 1L, 30L).toInt()
            val workflowName = args["workflow_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(100)
            val ack = args["ack"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(80)
            val allow = parseTaskAllow(args["allow"])
            // 入口处先请求打开分身，避免 ensure/launch 期间 UI 还停在聊天页。
            TwinPhonePresence.requestOpen()
            coordinator.setPhoneTaskTitle(goal.take(40))
            coordinator.publishPhoneTaskProgress((ack.ifBlank { "Preparing to run" }).take(40), stepIndex = 0)
            val result = PhoneAgentPilot(client, prefs, coordinator, toolkit, services, fallbackMainModel, phoneSkillCoordinator)
                .run(session, goal, packageName, maxSteps, workflowName, allow)
            // 失败时先回失败原因，避免导出里只剩「对用户说」像成功。
            when {
                ack.isBlank() -> result
                result.first -> true to "Tell the user: $ack\n${result.second}"
                else -> false to "${result.second}\n(User informed: $ack)"
            }
        }
        "virtual_screen_back" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            val session = optionalSession(args)
            if (coordinator.getDisplayId(session) == null) {
                return false to "Virtual screen not created (session=$session): call virtual_screen_ensure first"
            }
            TwinPhonePresence.pinMini()
            val ok = coordinator.injectKey(session, android.view.KeyEvent.KEYCODE_BACK)
            ok to if (ok) "Back key injected into virtual screen" else "Failed to inject back key"
        }
        "virtual_screen_wait" -> {
            val millis = optionalLong(args, "duration_ms", 1000L, 0L, 600_000L)
            delay(millis)
            true to "Waited ${millis}ms"
        }
        "virtual_screen_hide" -> {
            val coordinator = coordinator ?: return false to "Virtual screen coordinator not initialized"
            coordinator.hideOverlay()
            TwinPhonePresence.unpinMini()
            true to "Clone Task notification collapsed (the virtual screen Session and Clone Tab are unaffected and can still be operated)"
        }
        else -> error("virtual_screen action not registered: $action")
    }

    /**
     * 虚拟屏指针坐标是 0–1000 的相对位置，和模型看到的缩放截图无关。
     * 尺寸未知时返回 null，避免把相对坐标当成物理像素打偏。
     */
    private fun relativePoint(session: String, x: Int, y: Int): Pair<Int, Int>? {
        require(x in 0..1000 && y in 0..1000) { "Virtual screen coordinates must be within 0–1000" }
        val size = coordinator?.getVideoSize(session) ?: return null
        return phoneAgentPoint(x, size.first) to phoneAgentPoint(y, size.second)
    }

    private fun relativePointUnavailable(session: String): String =
        "Virtual screen size unknown (session=$session), cannot convert 0–1000 coordinates to pixels. Run virtual_screen_ensure first and operate after the screen appears."

        private fun parseTaskAllow(raw: kotlinx.serialization.json.JsonElement?): Set<String> {
        val allowed = setOf("send", "delete")
        return when (raw) {
            is JsonArray -> raw.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase() }
                .filter { it in allowed }
                .toSet()
            is JsonPrimitive -> raw.contentOrNull.orEmpty()
                .split(',', ' ', ';')
                .map { it.trim().lowercase() }
                .filter { it in allowed }
                .toSet()
            else -> emptySet()
        }
    }

    companion object {
        fun handles(action: String): Boolean = action in ACTIONS
        internal fun imageMimeType(bytes: ByteArray): String = ScreenImageHeaders.imageMimeType(bytes)
        internal fun imageDimensions(bytes: ByteArray): Pair<Int, Int> = ScreenImageHeaders.imageDimensions(bytes)
        internal fun pngDimensions(png: ByteArray): Pair<Int, Int> = ScreenImageHeaders.pngDimensions(png)
        internal fun jpegDimensions(jpeg: ByteArray): Pair<Int, Int> = ScreenImageHeaders.jpegDimensions(jpeg)

        private val ACTIONS = setOf(
            "virtual_screen_ensure",
            "virtual_screen_launch",
            "virtual_screen_screenshot",
            "virtual_screen_observe",
            "virtual_screen_click",
            "virtual_screen_double_click",
            "virtual_screen_long_press",
            "virtual_screen_swipe",
            "virtual_screen_scroll",
            "virtual_screen_key",
            "virtual_screen_input_text",
            "virtual_screen_set_text",
            "virtual_screen_type_secret",
            "virtual_screen_wait",
            "virtual_screen_close",
            "virtual_screen_show",
            "virtual_screen_hide",
            "virtual_screen_back",
            "virtual_screen_task",
        )
    }
}
