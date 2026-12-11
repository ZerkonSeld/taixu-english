package top.wkbin.taixu.harness

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 主屏 GUI 默认拒绝：防止模型用 app_launch/screen_* 抢走真机前台。
 * 仅当显式 main_screen=true（用户要求操作当前真机）时放行。
 */
internal fun refuseMainScreenSteal(
    args: JsonObject,
    action: String,
    virtualScreenEnabled: Boolean = true,
): Pair<Boolean, String>? {
    if (!virtualScreenEnabled) return null
    val allow = args["main_screen"]?.jsonPrimitive?.content
        ?.equals("true", ignoreCase = true) == true
    if (allow) return null
    return false to (
        "Blocked main-screen $action: it would steal the user's foreground and interrupt TaiXu." +
            "For multi-step phone operations use host(action=\\\"virtual_screen_task\\\", goal=\\\"one actionable goal sentence\\\", " +
            "ack=\\\"On it\\\", allow=[\\\"send\\\"|\\\"delete\\\"] as needed, package=\\\"…optional\\\");" +
            "The clone only acts when you call it; don't describe tap steps." +
            "Only retry with main_screen=true when the user explicitly asks to operate the real device's current screen."
        )
}
