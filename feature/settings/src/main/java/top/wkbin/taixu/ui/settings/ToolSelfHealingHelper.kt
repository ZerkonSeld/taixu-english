package top.wkbin.taixu.ui.settings

/**
 * 工具安装/更新失败时，辅助生成 AI Agent 沙箱诊断与自愈 Prompt 的工具类
 */
object ToolSelfHealingHelper {
    fun buildHealingPrompt(
        toolId: String,
        toolName: String,
        errorLogs: List<String>,
    ): String = buildString {
        appendLine("[System Tool install failure diagnosis and Sandbox self-heal Task]")
        appendLine("- Target Tool: $toolName ($toolId)")
        appendLine("- Expected install path: /opt/taixu/tools/$toolId")
        appendLine("- Related specialty: @Linux Sandbox Ops Specialist")
        if (errorLogs.isNotEmpty()) {
            appendLine("- Failure context and log output:")
            appendLine("```")
            errorLogs.takeLast(25).forEach { appendLine(it) }
            appendLine("```")
        }
        appendLine()
        appendLine("[Agent self-heal goals and action guide]:")
        appendLine("1. Analyze the failure errors above inside the PRoot Sandbox (e.g. broken dpkg dependencies, leftover locks, blocked network downloads, missing commandLinks symlinks or missing environment);")
        appendLine("2. Directly call the base Tool to run targeted fix commands (e.g. clear /var/lib/dpkg locks, dpkg --configure -a, apt-get --fix-broken install, manually pull from a fallback source or restore symlinks);")
        appendLine("3. After fixing, verify the Tool command in the Terminal (e.g. run /opt/taixu/bin/$toolId or the corresponding binary), and report the root cause and self-healing result to me in this Session.")
    }
}
