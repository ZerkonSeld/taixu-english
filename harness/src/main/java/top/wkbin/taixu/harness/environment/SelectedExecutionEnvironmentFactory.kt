package top.wkbin.taixu.harness.environment

import top.wkbin.taixu.core.datastore.RemoteServerRepository
import top.wkbin.taixu.runtime.environment.*
import top.wkbin.taixu.runtime.remote.SshConnector
import top.wkbin.taixu.runtime.remote.remoteConnectionScope

/** Explicit inherited distributions take precedence over the current global selection. */
class SelectedExecutionEnvironmentFactory(
    private val local: ExecutionEnvironmentFactory,
    private val servers: RemoteServerRepository,
    private val connector: SshConnector,
    private val targets: SessionExecutionTargets = SessionExecutionTargets(servers),
) : ExecutionEnvironmentFactory {
    override suspend fun capture(workspace: String) = targets.capture(workspace)
    override suspend fun capture(workspace: String, distribution: String?) = targets.capture(workspace, distribution)
    override suspend fun restore(owner: String, workspace: String, targetJson: String) = targets.restore(owner, workspace, targetJson)
    override suspend fun bind(owner: String, workspace: String) { targets.resolve(owner, workspace) }
    override suspend fun open(owner: String, workspace: String, distribution: String?): ExecutionEnvironment {
        val target = targets.resolve(owner, workspace, distribution)
        val standaloneScope = owner.takeIf { it.startsWith("mcp:") }?.substringAfter("@environment:", "").orEmpty()
        if (standaloneScope.isNotEmpty()) check((target.remote?.let { remoteConnectionScope(it) }
                ?: "local:${target.distribution}") == standaloneScope) {
            "The current server has changed; please test the MCP connection again"
        }
        val expected = target.remote ?: return local.open(owner, workspace, target.distribution)
        val (server, credentials) = servers.connection(expected.id)
        check(server == expected) { "The bound connection profile has changed; please start a new Session. It will not switch to another server" }
        // Project identifiers map beneath the configured remote root; phone absolute paths never cross over.
        val relative = workspace.removePrefix("/workspace").trim('/')
        require(!workspace.startsWith('/') || workspace == "/workspace" || workspace.startsWith("/workspace/")) { "Invalid remote project path" }
        require(relative.split('/').none { it == ".." } && '\u0000' !in relative)
        val cwd = server.workspace.trimEnd('/') + relative.takeIf { it.isNotBlank() }?.let { "/$it" }.orEmpty()
        return connector.openEnvironment(server, credentials, ExecutionEnvironmentId("ssh", target.distribution, cwd, owner), workspace.ifBlank { "/workspace" })
    }
}
