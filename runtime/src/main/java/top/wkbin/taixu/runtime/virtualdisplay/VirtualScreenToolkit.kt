package top.wkbin.taixu.runtime.virtualdisplay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.wkbin.taixu.runtime.gui.GuiClipboardHelper
import top.wkbin.taixu.runtime.gui.GuiClipboardLock
import top.wkbin.taixu.runtime.gui.GuiBackendId
import top.wkbin.taixu.runtime.gui.GuiExecResult
import top.wkbin.taixu.runtime.gui.GuiKey
import top.wkbin.taixu.runtime.gui.GuiPrimitive
import top.wkbin.taixu.runtime.gui.toSwipe

/**
 * 虚拟屏 GUI 原语执行器：复用主屏的 [GuiPrimitive] 体系，把动作定向到
 * [VirtualDisplayCoordinator] 管理的 Shower 虚拟屏。
 *
 * 与主屏 [top.wkbin.taixu.runtime.gui.HostGuiToolkit] 的差异：
 * - 虚拟屏输入走 shower-server 的 Binder 注入（InputManager.injectInputEvent +
 *   setDisplayId），无多后端降级链——server 端自带拟人化抖动，成功率即可用性；
 * - PasteText 优先 UiAutomation ACTION_SET_TEXT；失败再回退剪贴板 + KEYCODE_PASTE。
 */
class VirtualScreenToolkit(
    private val context: Context,
    private val coordinator: VirtualDisplayCoordinator,
) {

    suspend fun execute(sessionId: String, action: GuiPrimitive, canInject: () -> Boolean = { true }): GuiExecResult =
        withContext(Dispatchers.IO) {
            val backend = GuiBackendId.SHOWER_VIRTUAL_DISPLAY
            val controller = coordinator.controller(sessionId)
            if (!canInject()) return@withContext GuiExecResult(false, "Task paused or screen no longer valid", backend)
            if (coordinator.getDisplayId(sessionId) == null) {
                return@withContext GuiExecResult(
                    false,
                    "Virtual screen not created (session=$sessionId): call virtual_screen_ensure first",
                    backend,
                )
            }
            when (action) {
                is GuiPrimitive.Tap -> {
                    if (controller.tap(action.x, action.y)) {
                        publishTrailTap(sessionId, action.x, action.y)
                        GuiExecResult(true, "Tapped on virtual screen (${action.x},${action.y})", backend)
                    } else {
                        GuiExecResult(false, "Virtual screen tap failed (${action.x},${action.y})", backend)
                    }
                }

                is GuiPrimitive.DoubleTap -> {
                    val first = controller.tap(action.x, action.y)
                    if (first) publishTrailTap(sessionId, action.x, action.y)
                    delay(action.gapMs.coerceIn(40L, 400L))
                    if (!canInject()) return@withContext GuiExecResult(false, "Double tap aborted: Task paused or screen no longer valid", backend)
                    val second = controller.tap(action.x, action.y)
                    if (second) publishTrailTap(sessionId, action.x, action.y)
                    if (first && second) {
                        GuiExecResult(true, "Double-tapped on virtual screen (${action.x},${action.y})", backend)
                    } else {
                        GuiExecResult(false, "Virtual screen double tap failed (${action.x},${action.y})", backend)
                    }
                }

                is GuiPrimitive.LongPress -> {
                    val hold = action.durationMs.coerceIn(200L, 5_000L)
                    // 用同点 swipe 在 server 端线程内原子完成长按：
                    // 若走 touchDown→delay→touchUp，协程在 delay 间被取消会让 touchUp
                    // 不再执行，虚拟屏上残留一个永不抬起的触点。
                    if (controller.swipe(action.x, action.y, action.x, action.y, hold)) {
                        publishTrailTap(sessionId, action.x, action.y)
                        GuiExecResult(true, "Long-pressed on virtual screen (${action.x},${action.y}) ${hold}ms", backend)
                    } else {
                        GuiExecResult(false, "Virtual screen long press failed (${action.x},${action.y})", backend)
                    }
                }

                is GuiPrimitive.Swipe -> {
                    val dur = action.durationMs.coerceIn(50L, 5_000L)
                    if (controller.swipe(action.x1, action.y1, action.x2, action.y2, dur)) {
                        publishTrailSwipe(sessionId, action.x1, action.y1, action.x2, action.y2)
                        GuiExecResult(
                            true,
                            "Swiped on virtual screen (${action.x1},${action.y1})→(${action.x2},${action.y2})",
                            backend,
                        )
                    } else {
                        GuiExecResult(false, "Virtual screen swipe failed", backend)
                    }
                }

                is GuiPrimitive.Scroll -> {
                    val size = coordinator.getVideoSize(sessionId)
                    if (size == null) {
                        return@withContext GuiExecResult(false, "Virtual screen size unknown (video stream not ready)", backend)
                    }
                    val (width, height) = size
                    val mapped = action.direction.toSwipe(
                        width = width,
                        height = height,
                        distanceRatio = action.distanceRatio,
                        durationMs = action.durationMs,
                        anchorX = action.anchorX,
                        anchorY = action.anchorY,
                    )
                    if (controller.swipe(mapped.x1, mapped.y1, mapped.x2, mapped.y2, mapped.durationMs)) {
                        publishTrailSwipe(sessionId, mapped.x1, mapped.y1, mapped.x2, mapped.y2)
                        GuiExecResult(
                            true,
                            "Scrolled on virtual screen ${action.direction.name.lowercase()}",
                            backend,
                        )
                    } else {
                        GuiExecResult(false, "Virtual screen scroll failed", backend)
                    }
                }

                is GuiPrimitive.Key -> {
                    if (controller.key(action.key.keyCode)) {
                        GuiExecResult(
                            true,
                            "Key triggered on virtual screen: ${action.key.name.lowercase()} (${action.key.keyCode})",
                            backend,
                        )
                    } else {
                        GuiExecResult(false, "Virtual screen key failed: ${action.key.name.lowercase()}", backend)
                    }
                }

                is GuiPrimitive.PasteText -> pasteText(sessionId, action.text, backend, canInject)
            }
        }

    /**
     * 虚拟屏文本输入：写入系统剪贴板（虚拟屏与主屏共享同一 ClipboardService）后
     * 注入 KEYCODE_PASTE。目标应用不响应 PASTE 键时失败——此时建议 AI 改用
     * 逐字符 key 注入或该应用自带的备选输入路径。
     */
    private suspend fun pasteText(
        sessionId: String,
        text: String,
        backend: GuiBackendId,
        canInject: () -> Boolean,
    ): GuiExecResult = GuiClipboardLock.use {
        pasteTextLocked(sessionId, text, backend, replace = false, canInject = canInject)
    }

    /** AutoGLM Type 的替换语义；普通 virtual_screen_input_text 继续保留追加语义。 */
    suspend fun setText(sessionId: String, text: String, canInject: () -> Boolean = { true }): GuiExecResult = withContext(Dispatchers.IO) {
        GuiClipboardLock.use {
            pasteTextLocked(sessionId, text, GuiBackendId.SHOWER_VIRTUAL_DISPLAY, replace = true, secret = false, canInject = canInject)
        }
    }

    /** 零明文凭据输入（`type_secret`）：优先 ACTION_SET_TEXT，回退剪贴板时标记敏感并立即清空，回执全掩码。 */
    suspend fun typeSecret(sessionId: String, secretValue: String, canInject: () -> Boolean = { true }): GuiExecResult = withContext(Dispatchers.IO) {
        GuiClipboardLock.use {
            pasteTextLocked(sessionId, secretValue, GuiBackendId.SHOWER_VIRTUAL_DISPLAY, replace = true, secret = true, canInject = canInject)
        }
    }

    private suspend fun pasteTextLocked(
        sessionId: String, text: String, backend: GuiBackendId, replace: Boolean, secret: Boolean = false, canInject: () -> Boolean = { true },
    ): GuiExecResult {
        val controller = coordinator.controller(sessionId)
        if (!canInject()) return GuiExecResult(false, "Task paused or screen no longer valid", backend)
        if (coordinator.getDisplayId(sessionId) == null) return GuiExecResult(false, "Virtual screen not created", backend)
        if (text.isEmpty() && !replace) {
            return GuiExecResult(false, "Paste text is empty", backend)
        }
        // 优先 UiAutomation ACTION_SET_TEXT（与 HostDisplay 一致）。
        if (canInject() && controller.setText(text, replace = replace)) {
            return GuiExecResult(
                true,
                if (secret) "Credential filled securely via accessibility (redacted)" else "Text ${if (replace) "written" else "appended"} directly via accessibility (${text.length} chars)",
                backend,
            )
        }
        // 回退：系统剪贴板 + KEYCODE_PASTE；敏感凭据标记 EXTRA_IS_SENSITIVE 并在 finally 清空剪贴板。
        val wrote = if (secret) GuiClipboardHelper.writeClip(context, text, secret = true) else (text.isEmpty() || writeClipboard(text))
        if (text.isNotEmpty() && !wrote) {
            return GuiExecResult(false, "Failed to write clipboard; virtual screen paste aborted", backend)
        }
        try {
            delay(PASTE_SETTLE_MS)
            if (!canInject()) return GuiExecResult(false, "Text input aborted: Task paused or screen no longer valid", backend)
            if (replace) {
                if (!controller.keyWithMeta(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON)) {
                    return GuiExecResult(false, "Select-all key injection failed; text replacement aborted", backend)
                }
                delay(80)
            }
            if (!canInject()) return GuiExecResult(false, "Text input aborted: Task paused or screen no longer valid", backend)
            val accepted = controller.key(if (text.isEmpty()) KeyEvent.KEYCODE_DEL else GuiKey.PASTE.keyCode)
            return if (accepted) {
                GuiExecResult(
                    true,
                    if (secret) "Credential filled securely via clipboard (clipboard cleared)" else "Sent ${if (replace) "replace" else "paste"} text keys (${text.length} chars); please verify in the next screenshot",
                    backend,
                )
            } else {
                GuiExecResult(false, "KEYCODE_PASTE injection failed: the target app may not respond to the paste key", backend)
            }
        } finally {
            if (secret) GuiClipboardHelper.clearClip(context)
        }
    }

    private fun publishTrailTap(sessionId: String, x: Int, y: Int) {
        val size = coordinator.getVideoSize(sessionId) ?: return
        TwinTouchTrailBus.publishTap(x, y, size.first, size.second)
    }

    private fun publishTrailSwipe(sessionId: String, x1: Int, y1: Int, x2: Int, y2: Int) {
        val size = coordinator.getVideoSize(sessionId) ?: return
        TwinTouchTrailBus.publishSwipe(x1, y1, x2, y2, size.first, size.second)
    }

    private suspend fun writeClipboard(text: String): Boolean = withContext(Dispatchers.Main) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("taixu-vscreen", text))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private companion object {
        const val PASTE_SETTLE_MS = 180L
    }
}
