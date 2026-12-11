package top.wkbin.taixu.harness

/** 明确的失败预算，不把连续无效操作留给提示词自行约束。 */
internal class PhoneAgentProgress {
    private var previousAction: PhoneAgentAction? = null
    private var previousFrame: String? = null
    private var repeated = 0
    private var waits = 0
    private var failures = 0

    fun beforeAction(action: PhoneAgentAction, frame: String): String? {
        if (action is PhoneAgentAction.TakeOver) return null
        if (action is PhoneAgentAction.Finish && failures > 0) return "The previous step failed; the task cannot be reported as complete."
        waits = if (action is PhoneAgentAction.Wait) waits + 1 else 0
        if (waits > 3) return "Still not recovered after waiting three times in a row; please check the page or network manually."
        repeated = if (action == previousAction && frame == previousFrame) repeated + 1 else 0
        previousAction = action
        previousFrame = frame
        if (action !is PhoneAgentAction.Wait && repeated >= 2) return "Repeated the same action consecutively with no screen change; stopped to avoid mis-operation."
        return null
    }

    fun afterAction(success: Boolean): String? {
        failures = if (success) 0 else failures + 1
        return if (failures >= 2) "Input or launch failed twice in a row; stopped. Please check the virtual screen service." else null
    }
}
