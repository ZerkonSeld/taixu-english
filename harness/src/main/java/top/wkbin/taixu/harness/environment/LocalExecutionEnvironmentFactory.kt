package top.wkbin.taixu.harness.environment

import java.util.UUID
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.database.BuildScriptRepository
import top.wkbin.taixu.core.network.FileDownloader
import top.wkbin.taixu.harness.HarnessPathResolver
import top.wkbin.taixu.harness.WorkspaceFileAccess
import top.wkbin.taixu.harness.core.SessionResourceScope
import top.wkbin.taixu.runtime.LinuxEnvironmentManager
import top.wkbin.taixu.runtime.LinuxRuntime
import top.wkbin.taixu.runtime.environment.*
import top.wkbin.taixu.runtime.shell.*

/** The only production composition point for files and processes. Replace this factory as a whole. */
class LocalExecutionEnvironmentFactory(
    private val runtime: LinuxRuntime,
    private val files: WorkspaceFileAccess,
    private val paths: HarnessPathResolver,
    private val downloader: FileDownloader? = null,
    private val buildScripts: BuildScriptRepository? = null,
    private val variables: LinuxEnvironmentManager? = null,
) : ExecutionEnvironmentFactory {
    override suspend fun open(owner: String, workspace: String, distribution: String?): ExecutionEnvironment {
        val cwd = workspace.ifBlank { "/workspace" }
        require(cwd == "/workspace" || cwd.startsWith("/workspace/") || !cwd.startsWith('/')) {
            "File Workspace must be under /workspace"
        }
        require(cwd.split('/').none { it == ".." } && '\u0000' !in cwd) { "Invalid Workspace path" }
        val distro = (distribution?.takeIf { it.isNotBlank() } ?: runtime.activeDistroId.value).trim().lowercase()
        val root = runtime.workspacePath().canonicalFile
        require(files.workspaceLockKey() == root.absolutePath) { "Workspace root differs between the file system and command Runtime" }
        val operations = files.withBase(cwd)
        val guestCwd = paths.resolveWorkingDirectory(null, cwd)
        val expected = java.io.File(root, guestCwd.removePrefix("/workspace").trimStart('/')).canonicalFile
        require(operations.workspaceLockKey() == expected.absolutePath) { "Workspace mapping out of bounds or unavailable" }
        val commands = BoundLinuxCommands(runtime, distro, "agent-process:${UUID.randomUUID()}:")
        return LocalEnvironment(
            ExecutionEnvironmentId("local-proot", distro, guestCwd, owner),
            operations, commands, runtime, paths, downloader?.let { LocalExecutionDownloads(it, operations) },
            buildScripts?.let(::LocalExecutionBuildBindings),
            variables,
        )
    }
}

private class LocalEnvironment(
    override val id: ExecutionEnvironmentId,
    override val files: WorkspaceFileAccess,
    private val commands: BoundLinuxCommands,
    private val runtime: LinuxRuntime,
    private val paths: HarnessPathResolver,
    override val downloads: ExecutionDownloads?,
    override val buildBindings: ExecutionBuildBindings?,
    private val variables: LinuxEnvironmentManager?,
) : ExecutionEnvironment, LocalTerminalLaunch {
    override val artifacts = LocalExecutionArtifacts(files)
    private val resources = SessionResourceScope()
    private val background = LocalBackgroundProcesses(commands, resources)
    override suspend fun outputSecrets() = resources.activity { variables?.redactionSecrets(id.distribution).orEmpty() }
    override val supportsSharedLocalServices get() = runtime.activeDistroId.value == id.distribution
    override fun workingDirectory(explicit: String?) = paths.resolveWorkingDirectory(explicit, id.workspace)
    override suspend fun execute(command: ShellCommand) = resources.activity {
        withContext(ExecutionEnvironmentContext(this@LocalEnvironment, resources::own)) { commands.execute(command) }
    }
    override suspend fun startBackground(id: String, command: ShellCommand) = background.start(id, command)
    override suspend fun stopBackground(id: String) = background.stop(id)
    override fun listBackground() = commands.listBackground()
    override fun getBackgroundLogs(id: String) = commands.getBackgroundLogs(id)
    override suspend fun openSession(config: SessionConfig) = resources.activity {
        OwnedLinuxSession.open(resources) { runtime.startSession(config, id.distribution) }
    }
    override suspend fun openTerminal(config: SessionConfig) = openSession(config)
    override suspend fun terminalLaunch(config: SessionConfig) = resources.activity {
        runtime.buildInteractiveLaunch(config, id.distribution)
    }
    override suspend fun close() = resources.close()
}
