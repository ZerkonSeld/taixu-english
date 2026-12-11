package top.wkbin.taixu.harness.environment

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.database.HarnessSessionRepository
import top.wkbin.taixu.core.datastore.RemoteServerRepository
import top.wkbin.taixu.core.model.SessionExecutionTarget

/** Persist before allocation. Children resolve the parent's durable identity, never today's default. */
class SessionExecutionTargets(
    private val servers: RemoteServerRepository,
    private val sessions: HarnessSessionRepository? = null,
    private val localDistribution: suspend () -> String = { "debian" },
) {
    private val mutex = Mutex()
    private val transient = mutableMapOf<String, SessionExecutionTarget>()
    suspend fun capture(workspace: String): String = Json.encodeToString(SessionExecutionTarget.serializer(), selection(workspace, null))
    suspend fun capture(workspace: String, distribution: String?): String =
        Json.encodeToString(SessionExecutionTarget.serializer(), selection(workspace, distribution))
    suspend fun restore(owner: String, workspace: String, targetJson: String) = mutex.withLock {
        require(owner.startsWith("terminal:") && "::" !in owner) { "Only a standalone Terminal can restore this execution target" }
        val target = Json.decodeFromString(SessionExecutionTarget.serializer(), targetJson)
        target.validate()
        check(target.workspace == workspace) { "Terminal Workspace does not match the record" }
        check(transient[owner] == null || transient[owner] == target) { "Terminal is bound to another execution environment" }
        transient[owner] = target
    }
    private suspend fun selection(workspace: String, inherited: String?): SessionExecutionTarget {
        val distribution = inherited ?: servers.activeId.value?.let { "ssh:$it" } ?: localDistribution()
        val remote = if (distribution.startsWith("ssh:")) servers.servers.value.singleOrNull { it.distributionId == distribution }
            ?: error("The bound remote server is unavailable; please choose an execution environment explicitly") else null
        return SessionExecutionTarget(distribution, workspace, remote).also { it.validate() }
    }

    suspend fun resolve(owner: String, workspace: String, inherited: String? = null): SessionExecutionTarget = mutex.withLock {
        val root = owner.substringBefore("::")
        val session = sessions?.findById(root)
        check(sessions == null || session != null || root.startsWith("mcp:") || root.startsWith("anonymous:") || root.startsWith("terminal:")) {
            "Session removed or not yet saved; refusing to create an execution environment"
        }
        val saved = session?.executionTargetJson
        check(saved != "restore-required") { "The imported Session has no recorded execution environment; start a new Session to choose a system explicitly" }
        val target = saved?.takeUnless { it == "unbound" }?.let { Json.decodeFromString(SessionExecutionTarget.serializer(), it) }
            ?: transient[root] ?: run {
                // Before SSH existed all historical chats ran locally. Never use today's remote default.
                val selected = selection(workspace, if (saved == "unbound") localDistribution() else inherited)
                if (session != null) {
                    val encoded = Json.encodeToString(SessionExecutionTarget.serializer(), selected)
                    val stored = sessions!!.bindExecutionTarget(root, encoded) ?: error("Session removed; refusing to bind an execution environment")
                    Json.decodeFromString(SessionExecutionTarget.serializer(), stored)
                } else selected.also { transient[root] = it }
            }
        target.validate()
        check(target.workspace == workspace) { "Session is bound to another Workspace; please start a new Session" }
        check(inherited == null || inherited == target.distribution) { "Subtask and parent Session execution targets differ" }
        target
    }
}
