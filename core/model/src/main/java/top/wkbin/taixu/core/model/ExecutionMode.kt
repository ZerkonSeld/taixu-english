package top.wkbin.taixu.core.model

/**
 * 太墟支持的系统运行与特权模式。
 */
enum class ExecutionMode(
    val id: String,
    val shortLabel: String,
    val title: String,
    val summary: String,
    val requiredPrivilege: String,
    val capabilities: List<String>,
) {
    PROOT(
        id = "PROOT",
        shortLabel = "PRoot",
        title = "PRoot User-Space Sandbox (default)",
        summary = "No special permissions needed, works out of the box. Emulates a Linux user-space environment via PRoot.",
        requiredPrivilege = "None (normal app permissions)",
        capabilities = listOf(
            "Run full Debian / Ubuntu 100% without Root",
            "Supports APT / APK package ecosystems",
            "Supports PTY interactive Terminal and Agent toolchain",
        ),
    ),
    SHIZUKU(
        id = "SHIZUKU",
        shortLabel = "Shizuku",
        title = "Shizuku / ADB Elevated Mode",
        summary = "Gains ADB permissions via the Shizuku service, lifting Android system restrictions and enabling full-device automation.",
        requiredPrivilege = "Shizuku service authorization (UID 2000 shell)",
        capabilities = listOf(
            "Lifts the Android 12+ 32 phantom process limit (Phantom Process Killer)",
            "Deep background keep-alive whitelist exemption",
            "Agent Host automation control (input / screenshots / logcat)",
            "Bypasses /sdcard/Android/data file access restrictions",
        ),
    ),
    ROOT(
        id = "ROOT",
        shortLabel = "Root",
        title = "Root Native Performance Mode",
        summary = "Requests SU permission to unleash all (100%) hardware performance, fully avoiding PRoot syscall interception overhead.",
        requiredPrivilege = "Root permission (Magisk / KernelSU / APatch / UID 0)",
        capabilities = listOf(
            "Fully native (100%) Linux performance (zero syscall interception overhead)",
            "Native ext4 semantics (fully fixes perl/dpkg hard link issues)",
            "Supports running Docker / Podman containers and images",
            "Direct access to GPU/NPU nodes (/dev/kgsl-3d0 etc.) for hardware acceleration",
            "Supports listening on privileged ports 80/443 and iptables",
        ),
    );

    companion object {
        /** 兼容历史持久化值：已下线的 ADB 等未知 id 会安全回落到 PROOT。 */
        fun fromId(id: String): ExecutionMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PROOT
    }
}
