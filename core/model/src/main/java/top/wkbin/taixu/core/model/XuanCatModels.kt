package top.wkbin.taixu.core.model

/** 太墟·小玄猫情绪枚举。 */
enum class XuanCatMood(val label: String) {
    IDLE("Idle"),
    THINKING("Thinking"),
    WORKING("Executing"),
    LISTENING("Listening"),
    HAPPY("Happy"),
    ALERT("Alert"),
    SLEEPING("Napping"),
}

/** 悬浮小玄猫呈现形态。 */
enum class XuanCatDisplayMode(val id: String, val label: String) {
    ISLAND("island", "Top Dynamic Island"),
    PET("pet", "Edge-docked desktop pet"),
    BOTH("both", "2-in-1 (Dynamic Island + desktop pet)"),
    ;

    companion object {
        fun fromId(id: String?): XuanCatDisplayMode =
            entries.firstOrNull { it.id == id?.trim()?.lowercase() } ?: ISLAND
    }
}

/** 驱动小玄猫视觉与胶囊文本的统一快照。 */
data class XuanCatState(
    val mood: XuanCatMood,
    val statusText: String,
    val detailText: String = "",
    val active: Boolean = false,
    val hiddenForCapture: Boolean = false,
)

/**
 * 纯函数映射全局任务 / 对话 / VAD / 撸猫反馈到小玄猫情绪与文案。
 */
fun resolveXuanCatState(
    workflowActive: Boolean,
    workflowPhaseName: String?,
    workflowStepLabel: String?,
    workflowOverlayVisible: Boolean,
    agentRunning: Boolean,
    agentThinking: Boolean,
    agentStatus: String?,
    vadSpeaking: Boolean,
    pettingBoost: Boolean,
    hideDuringCapture: Boolean,
    hourOfDay: Int,
    pendingApprovalsCount: Int = 0,
): XuanCatState {
    val hiddenForCapture = hideDuringCapture && !workflowOverlayVisible
    val step = workflowStepLabel?.trim().orEmpty()
    val status = agentStatus?.trim().orEmpty()
    val phase = workflowPhaseName?.trim()?.uppercase().orEmpty()

    return when {
        vadSpeaking -> XuanCatState(
            mood = XuanCatMood.LISTENING,
            statusText = "Little black cat is listening",
            detailText = "Voice activity detection captured speech",
            active = true,
            hiddenForCapture = hiddenForCapture,
        )
        pendingApprovalsCount > 0 -> XuanCatState(
            mood = XuanCatMood.ALERT,
            statusText = if (pendingApprovalsCount == 1) "Waiting for your approval, meow" else "$pendingApprovalsCount items awaiting approval",
            detailText = "Tap to return to TaiXu to review and approve",
            active = true,
            hiddenForCapture = hiddenForCapture,
        )
        workflowActive || phase == "FAILED" || phase == "CANCELLED" || phase == "SUCCESS" -> when (phase) {
            "FAILED" -> XuanCatState(
                mood = XuanCatMood.ALERT,
                statusText = "Task blocked, meow",
                detailText = step.ifEmpty { "Please return to TaiXu to see execution details" },
                active = false,
                hiddenForCapture = hiddenForCapture,
            )
            "CANCELLED" -> XuanCatState(
                mood = XuanCatMood.ALERT,
                statusText = "Task aborted",
                detailText = step,
                active = false,
                hiddenForCapture = hiddenForCapture,
            )
            "SUCCESS" -> XuanCatState(
                mood = XuanCatMood.HAPPY,
                statusText = "Task completed successfully",
                detailText = step,
                active = false,
                hiddenForCapture = hiddenForCapture,
            )
            "ACTING" -> XuanCatState(
                mood = XuanCatMood.WORKING,
                statusText = step.ifEmpty { "Performing screen actions…" },
                detailText = status,
                active = true,
                hiddenForCapture = hiddenForCapture,
            )
            else -> XuanCatState(
                mood = XuanCatMood.THINKING,
                statusText = step.ifEmpty { "TaiXu is reasoning…" },
                detailText = status,
                active = true,
                hiddenForCapture = hiddenForCapture,
            )
        }
        agentThinking -> XuanCatState(
            mood = XuanCatMood.THINKING,
            statusText = status.ifEmpty { "Little black cat is thinking deeply…" },
            active = true,
            hiddenForCapture = hiddenForCapture,
        )
        agentRunning -> XuanCatState(
            mood = XuanCatMood.WORKING,
            statusText = status.ifEmpty { "Advancing the Task…" },
            active = true,
            hiddenForCapture = hiddenForCapture,
        )
        pettingBoost -> XuanCatState(
            mood = XuanCatMood.HAPPY,
            statusText = "Meow~",
            detailText = "Ready to help you anytime",
            active = false,
            hiddenForCapture = hiddenForCapture,
        )
        hourOfDay in 0..5 -> XuanCatState(
            mood = XuanCatMood.SLEEPING,
            statusText = "It's late, little black cat is napping on standby…",
            active = false,
            hiddenForCapture = hiddenForCapture,
        )
        else -> XuanCatState(
            mood = XuanCatMood.IDLE,
            statusText = "Standing by",
            active = false,
            hiddenForCapture = hiddenForCapture,
        )
    }
}
