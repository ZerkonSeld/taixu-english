package top.wkbin.taixu.core.model.workflow

/** Missing means unlimited. Explicit invalid values must never become unlimited. */
object WorkflowApprovalTimeout {
    const val CONFIG_KEY = "timeoutSeconds"

    fun validationError(raw: String?): String? =
        if (raw == null || raw.toLongOrNull()?.let { it in 1L..3600L } == true) null
        else "Approval wait limit must be an integer of 1–3600 seconds; to remove the time limit, remove the timeoutSeconds config"

    fun milliseconds(raw: String?): Long? {
        require(validationError(raw) == null) { validationError(raw).orEmpty() }
        return raw?.toLong()?.times(1000L)
    }
}
