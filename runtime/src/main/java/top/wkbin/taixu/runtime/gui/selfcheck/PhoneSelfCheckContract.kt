package top.wkbin.taixu.runtime.gui.selfcheck

import java.util.Locale

/**
 * 真机操控链路一键自检契约与诊断报告模型（借鉴 dsh-Go `TargetContract` / `PhoneSelfCheck`）。
 */
object PhoneSelfCheckContract {
    const val TARGET_ACTIVITY_CLASS = "top.wkbin.taixu.runtime.gui.selfcheck.PhoneSelfCheckTargetActivity"
    const val EXTRA_RUN_ID = "top.wkbin.taixu.selfcheck.RUN_ID"
    const val EXTRA_FULL_MODE = "top.wkbin.taixu.selfcheck.FULL_MODE"

    const val MARKER_ID_NAME = "taixu_selfcheck_marker"
    const val COUNTER_ID_NAME = "taixu_selfcheck_counter"
    const val BUTTON_ID_NAME = "taixu_selfcheck_button"
    const val EDIT_ID_NAME = "taixu_selfcheck_edit"

    const val ASCII_TEXT = "TaiXu check 42"
    const val ZH_TEXT = "自检通过四二"

    private val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun validRunId(runId: String?): Boolean = runId != null && UUID_REGEX.matches(runId)

    fun markerToken(runId: String): String = "taixu-selfcheck:$runId"

    fun viewId(packageName: String, idName: String): String = "${packageName.trim()}:id/$idName"
}

enum class PhoneSelfCheckMode(val label: String) {
    MAIN_SCREEN("Physical main screen"),
    VIRTUAL_DISPLAY("Clone virtual display"),
}

enum class PhoneSelfCheckProfile(val label: String) {
    QUICK("Quick pipeline self-check"),
    FULL("Full end-to-end self-check"),
}

enum class PhoneSelfCheckStage(val label: String) {
    PRIVILEGE_AND_SERVICE("Prerequisite permissions and services"),
    TARGET_LAUNCH("Local test target launch"),
    SCREENSHOT_CAPTURE("Screenshot capture and non-black frame"),
    UI_TREE_READ("View tree and identifier verification"),
    LOCAL_OCR_PROBE("On-device OCR probe"),
    TAP_INJECTION("Tap injection and counter loop"),
    TEXT_INPUT_ASCII("English text input and readback"),
    TEXT_INPUT_ZH("Chinese text input and readback"),
    CLEANUP("Test target cleanup"),
}

enum class StageStatus(val badge: String) {
    PASS("Pass"),
    WARN("Warning"),
    FAIL("Failed"),
    SKIPPED("跳过"),
}

data class PhoneSelfCheckItem(
    val stage: PhoneSelfCheckStage,
    val status: StageStatus,
    val detail: String,
    val durationMs: Long = 0L,
)

data class PhoneSelfCheckReport(
    val runId: String,
    val mode: PhoneSelfCheckMode,
    val profile: PhoneSelfCheckProfile,
    val overallPassed: Boolean,
    val totalDurationMs: Long,
    val items: List<PhoneSelfCheckItem>,
    val summary: String,
) {
    fun formatDiagnosticText(): String = buildString {
        appendLine("=== TaiXu phone control pipeline health report ===")
        appendLine("Mode: ${mode.label} · Profile: ${profile.label} · Overall: ${if (overallPassed) "Passed" else "Issues found"}")
        appendLine("Duration: ${totalDurationMs}ms · runId=${runId.take(8)}")
        appendLine("Conclusion: $summary")
        items.forEach { item ->
            appendLine(String.format(Locale.ROOT, "- [%s] %s (%dms): %s", item.status.badge, item.stage.label, item.durationMs, item.detail))
        }
    }.trimEnd()
}
