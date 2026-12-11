package top.wkbin.taixu.runtime.environment

import kotlinx.coroutines.currentCoroutineContext

/** Protect legacy local consumers that have not yet been converted to the environment port. */
internal suspend fun boundLocalDistribution(explicit: String?, fallback: String): String {
    val requested = explicit?.lowercase()?.trim()?.takeIf { it.isNotBlank() }
    val bound = currentCoroutineContext()[ExecutionEnvironmentContext]?.environment?.id
        ?: return requested ?: fallback
    require(bound.backend == "local-proot") { "The current execution environment cannot call the phone's local Linux Runtime" }
    require(requested == null || requested == bound.distribution) { "Cannot execute across the bound distro" }
    return bound.distribution
}
