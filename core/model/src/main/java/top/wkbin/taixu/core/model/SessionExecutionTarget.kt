package top.wkbin.taixu.core.model

import kotlinx.serialization.Serializable

/** Durable execution identity; authentication material stays in the encrypted credential store. */
@Serializable
data class SessionExecutionTarget(val distribution: String, val workspace: String, val remote: RemoteServer? = null) {
    fun validate() {
        require(distribution.isNotBlank()) { "Invalid Session execution environment" }
        require((remote != null) == distribution.startsWith("ssh:")) { "Session execution environment type mismatch" }
        remote?.let { it.validate(); require(it.distributionId == distribution) }
    }
}
