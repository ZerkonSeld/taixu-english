package top.wkbin.taixu.runtime.remote

internal const val SSH_FAILURE_HOST_KEY = "Server host fingerprint changed; connection refused"
internal const val SSH_FAILURE_TIMEOUT = "TCP connection timed out: couldn't reach the SSH port in time. If a VPN or per-app proxy is on, LAN traffic may be routed into the tunnel"
internal const val SSH_FAILURE_REFUSED = "TCP connection refused: the target port isn't accepting connections"
internal const val SSH_FAILURE_UNREACHABLE = "TCP can't reach the target host: make sure you're on the same network as the server"
internal const val SSH_FAILURE_CLOSED = "TCP connection closed: SSH handshake not completed; the connection may have been interrupted by a proxy"
internal const val SSH_FAILURE_AUTH = "Authentication failed: check the username, password or private key"
internal const val SSH_FAILURE_SFTP = "SFTP or remote working directory unavailable: make sure the SFTP subsystem is enabled and the working directory exists and is a directory"
internal const val SSH_FAILURE_GENERIC = "Connection failed: check the network, credentials, host fingerprint and remote directory"
internal const val SSH_FAILURE_LOCAL_NETWORK = "Unable to access the LAN. ${LocalNetworkAccess.USER_HINT}"

private val LAN_HINT_STAGES = setOf(
    SSH_FAILURE_TIMEOUT,
    SSH_FAILURE_REFUSED,
    SSH_FAILURE_UNREACHABLE,
    SSH_FAILURE_CLOSED,
    SSH_FAILURE_GENERIC,
)

/**
 * Maps a failed connection test to a fixed stage message.
 * The original exception text is never copied: JSch and the network stack can echo key material.
 * LAN targets also mention the Android 17 nearby-devices permission.
 */
internal fun sshTestFailure(error: Throwable, host: String? = null): SshConnectionException {
    val lan = host != null && LocalNetworkAccess.isLanLiteral(host)
    val base = classifySshFailure(error, lan)
    val message = if (lan && base in LAN_HINT_STAGES) "$base. ${LocalNetworkAccess.USER_HINT}" else base
    return SshConnectionException(message)
}

private fun classifySshFailure(error: Throwable, lan: Boolean): String {
    val chain = generateSequence(error) { it.cause }.toList()
    val names = chain.joinToString(" ") { it.javaClass.name }
    val text = chain.joinToString("\n") { it.message.orEmpty() }
    return when {
        chain.any { it is IllegalStateException && it.message?.contains("指纹") == true } ||
            text.contains("HostKey") -> SSH_FAILURE_HOST_KEY
        names.contains("SocketTimeoutException") || text.contains("timed out") || text.contains("timeout:") ->
            SSH_FAILURE_TIMEOUT
        names.contains("ConnectException") || text.contains("Connection refused") -> SSH_FAILURE_REFUSED
        names.contains("NoRouteToHostException") || names.contains("PortUnreachableException") ||
            text.contains("No route to host") || text.contains("Network is unreachable") -> SSH_FAILURE_UNREACHABLE
        names.contains("EOFException") || text.contains("connection is closed", ignoreCase = true) ||
            text.contains("Connection reset") || text.contains("Broken pipe") ||
            text.contains("closed by foreign host") -> SSH_FAILURE_CLOSED
        text.contains("Auth fail") || text.contains("Auth cancel") || text.contains("USERAUTH") ||
            text.contains("invalid privatekey") -> SSH_FAILURE_AUTH
        chain.any { it.javaClass.simpleName == "SftpException" } || text.contains("Remote working directory") ||
            text.contains("sftp", ignoreCase = true) || text.contains("channel is not opened") -> SSH_FAILURE_SFTP
        lan && isLocalNetworkDenial(names, text) -> SSH_FAILURE_LOCAL_NETWORK
        else -> SSH_FAILURE_GENERIC
    }
}

private fun isLocalNetworkDenial(names: String, text: String): Boolean =
    names.contains("SecurityException") || text.contains("EACCES") || text.contains("Permission denied")
