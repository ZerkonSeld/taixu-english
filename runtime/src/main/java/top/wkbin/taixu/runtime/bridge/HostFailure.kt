package top.wkbin.taixu.runtime.bridge

/**
 * 宿主桥接失败分类。
 *
 * 沙箱 CLI 把它映射成进程退出码，agent 据此区分"我参数写错了"（改参数）、
 * "没授权"（请用户处理）、"通道没开"（换通道）和"真超时"（缩范围），
 * 而不是看到一个布尔失败就原样重试。
 */
enum class HostFailure(val wire: String, val exitCode: Int, val hint: String) {
    USAGE("usage", 2, "Invalid arguments: fix the arguments and retry"),
    NOT_FOUND("not_found", 66, "Target not found: check the path or package name first, do not repeat the same request"),
    PERMISSION_DENIED("permission_denied", 126, "Host refused or not authorized: do not retry the same operation; the user must authorize it in Settings"),
    UNAVAILABLE("unavailable", 69, "Host channel unavailable: ask the user to enable Wireless debugging or Shizuku/Root"),
    TIMEOUT("timeout", 124, "Execution timed out: narrow the scope or split into shorter commands"),
    INTERNAL("internal", 1, "Host internal error: try a different approach, or report the error to the user"),
    ;

    companion object {
        fun ofHttpStatus(status: Int): HostFailure? = when (status) {
            400, 422 -> USAGE
            401, 403 -> PERMISSION_DENIED
            404 -> NOT_FOUND
            408, 504 -> TIMEOUT
            in 500..599 -> INTERNAL
            else -> null
        }

        /** 宿主 shell 通道的退出码 → 分类；126/127 是 shell 约定的"不可执行/找不到"。 */
        fun ofShellExit(exitCode: Int, stderr: String): HostFailure? {
            if (exitCode == 0) return null
            val text = stderr.lowercase()
            return when {
                exitCode == 126 || "permission denied" in text -> PERMISSION_DENIED
                exitCode == 127 || "inaccessible or not found" in text -> NOT_FOUND
                exitCode == 124 -> TIMEOUT
                "not connected" in text || "offline" in text || "device unauthorized" in text -> UNAVAILABLE
                else -> INTERNAL
            }
        }
    }
}
