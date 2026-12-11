package top.wkbin.taixu.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import top.wkbin.taixu.core.datastore.RemoteServerRepository
import top.wkbin.taixu.core.model.RemoteServer
import top.wkbin.taixu.runtime.environment.ExecutionFileEntry
import top.wkbin.taixu.runtime.remote.RemoteSystemService

data class SessionWorkspaceCatalogState(val projects: List<WorkspaceProject> = emptyList(), val loading: Boolean = true,
    val error: String? = null, val server: RemoteServer? = null, val selectionId: String? = null)

/** The new-session picker uses the same selected profile and SFTP root as the remote workshop. */
class SessionWorkspaceCatalog(private val servers: RemoteServerRepository,
    private val localProjects: () -> Flow<List<WorkspaceProject>>,
    private val remoteProjects: suspend (RemoteServer) -> List<ExecutionFileEntry>) {
    constructor(servers: RemoteServerRepository, remote: RemoteSystemService, local: WorkspaceManager) :
        this(servers, local::observeProjects, { target -> remote.projects(target.id, target) })
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<SessionWorkspaceCatalogState> = combine(servers.activeId, servers.servers) { id, profiles ->
        id to profiles.firstOrNull { it.id == id }
    }.distinctUntilChanged().flatMapLatest { (id, profile) ->
        when {
            id == null -> localProjects().map { SessionWorkspaceCatalogState(it, loading = false) }
            profile == null -> flowOf(SessionWorkspaceCatalogState(loading = false, error = "Connection profile unavailable", selectionId = id))
            else -> observeRemote(profile, id)
        }
    }

    /** List SFTP projects for an explicit connection profile without changing global primary. */
    fun observeServer(serverId: String): Flow<SessionWorkspaceCatalogState> = servers.servers.map { profiles ->
        profiles.firstOrNull { it.id == serverId }
    }.distinctUntilChanged().flatMapLatest { profile ->
        if (profile == null) flowOf(SessionWorkspaceCatalogState(loading = false, error = "Server configuration removed", selectionId = serverId))
        else observeRemote(profile, serverId)
    }

    private fun observeRemote(profile: RemoteServer, selectionId: String) = flow {
        emit(SessionWorkspaceCatalogState(server = profile, selectionId = selectionId))
        while (true) {
            try {
                val projects = remoteProjects(profile).map { entry ->
                    WorkspaceProject(
                        entry.name,
                        "${profile.workspace.trimEnd('/')}/${entry.name}",
                        "/workspace/${entry.name}",
                        0,
                        ownsDirectory = false,
                    )
                }
                emit(SessionWorkspaceCatalogState(projects, false, server = profile, selectionId = selectionId))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emit(
                    SessionWorkspaceCatalogState(
                        loading = false,
                        error = "Unable to read server projects; check the connection and working directory. Phone projects will not be used",
                        server = profile,
                        selectionId = selectionId,
                    ),
                )
            }
            delay(15_000)
        }
    }

    fun validate(state: SessionWorkspaceCatalogState, workspace: String) {
        check(state.selectionId == servers.activeId.value && state.server == servers.servers.value.firstOrNull { it.id == state.selectionId }) {
            "Execution environment has changed; refresh projects and recreate the Session"
        }
        if (workspace.isNotBlank()) check(!state.loading && state.error == null) { state.error ?: "Project list is loading, please retry shortly" }
        require(workspace.isBlank() || state.projects.any { it.linuxPath == workspace }) { "Selected project does not belong to the current execution environment" }
    }

    fun validateRemote(state: SessionWorkspaceCatalogState, serverId: String, workspace: String) {
        check(state.selectionId == serverId && state.server?.id == serverId &&
            state.server == servers.servers.value.firstOrNull { it.id == serverId }) {
            "Connection profile has changed; refresh projects and recreate the Session"
        }
        if (workspace.isNotBlank()) check(!state.loading && state.error == null) { state.error ?: "Project list is loading, please retry shortly" }
        require(workspace.isBlank() || workspace == "/workspace" || state.projects.any { it.linuxPath == workspace }) {
            "Selected project does not belong to this server"
        }
    }
}
