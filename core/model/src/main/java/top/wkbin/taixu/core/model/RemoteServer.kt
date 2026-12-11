package top.wkbin.taixu.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SshAuthentication { PASSWORD, PRIVATE_KEY }

@Serializable
data class RemoteServer(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val authentication: SshAuthentication = SshAuthentication.PASSWORD,
    val workspace: String = "/home",
    val fingerprint: String = "",
) {
    fun validate() {
        require(id.matches(Regex("[A-Za-z0-9-]{1,80}"))) { "Invalid server identifier" }
        require(name.isNotBlank() && name.length <= 100) { "Please enter a server name" }
        require(host.isNotBlank() && host.length <= 253 && host.none { it.isWhitespace() || it == '\u0000' }) { "Please enter a valid host address" }
        require(port in 1..65535) { "Port must be 1–65535" }
        require(username.isNotBlank() && username.none { it.isWhitespace() || it == '\u0000' }) { "Please enter a valid username" }
        require(workspace.startsWith('/') && workspace != "/" && workspace.split('/').none { it == ".." } && '\u0000' !in workspace) { "Workspace must be an absolute directory on the server and cannot be the root directory" }
    }
    val distributionId get() = "ssh:$id"
}

/** Never include credentials in data-class generated toString, saved UI state or model context. */
@Serializable
class SshCredentials(val secret: String, val passphrase: String = "") {
    override fun toString() = "SshCredentials([redacted])"
}
