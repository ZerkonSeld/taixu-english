package top.wkbin.taixu.harness

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.datastore.AgentPreferences
import top.wkbin.taixu.harness.core.ToolBackend
import top.wkbin.taixu.harness.effects.safeTake
import top.wkbin.taixu.harness.workflow.WorkflowSignal
import top.wkbin.taixu.harness.workflow.WorkflowSignalBus
import top.wkbin.taixu.runtime.LinuxRuntime
import top.wkbin.taixu.runtime.shell.ShellCommand
import top.wkbin.taixu.runtime.shell.CommandResourcePolicy
import top.wkbin.taixu.runtime.shell.CommandOutputCapture
import top.wkbin.taixu.runtime.environment.BoundLinuxCommands
import top.wkbin.taixu.runtime.environment.ExecutionCommands
import top.wkbin.taixu.runtime.environment.ExecutionEnvironment
import top.wkbin.taixu.harness.bot.BotSecretEnvironmentResolver
import top.wkbin.taixu.harness.environment.SessionExecutionEnvironments
data class LinuxCommandRequest(
    val tool: HarnessTool,       // BASE 或 PROCESS
    val args: JsonObject,
    val workspace: String,
    val sessionId: String = "",
    val metadata: MutableMap<String, String>? = null,
)

/**
 * Agent 工具后端：PRoot 沙箱内前台命令（base）与后台进程生命周期管理（process）。
 *
 * 职责边界：
 * - 只负责运行时调用（LinuxRuntime.execute / startBackground / listBackground 等）。
 * - 不持有审批逻辑、脱敏、输出截断等横切关注点——这些由 ToolExecutor 管道层处理。
 */
class LinuxCommandToolBackend(
    private val linuxRuntime: LinuxRuntime,
    private val pathResolver: HarnessPathResolver,
    private val settingsDataStore: AgentPreferences? = null,
    private val workflowSignals: WorkflowSignalBus? = null,
    private val environments: SessionExecutionEnvironments? = null,
    private val fileRegistrar: WorkspaceFileRegistrar? = null,
    private val botSecrets: BotSecretEnvironmentResolver? = null,
) : ToolBackend<LinuxCommandRequest, Pair<Boolean, String>> {

    override suspend fun execute(request: LinuxCommandRequest): Pair<Boolean, String> {
        val environment = environments?.environment(request.sessionId, request.workspace)
        val commands = environment ?: BoundLinuxCommands(linuxRuntime, null, AGENT_PROCESS_PREFIX)
        val directory: (String?) -> String = { explicit -> environment?.workingDirectory(explicit)
            ?: pathResolver.resolveWorkingDirectory(explicit, request.workspace) }
        return when (request.tool) {
            HarnessTool.BASE -> executeBase(request.args, request.workspace, commands, directory, environment, request.metadata, request.sessionId)
            HarnessTool.PROCESS -> executeProcess(request.args, commands, directory, request.sessionId)
            else -> throw IllegalArgumentException("Unsupported tool: ${request.tool}")
        }
    }

    private suspend fun executeBase(args: JsonObject, workspace: String, commands: ExecutionCommands, directory: (String?) -> String,
        environment: ExecutionEnvironment?, metadata: MutableMap<String, String>?, sessionId: String = ""): Pair<Boolean, String> {
        val command = JsonArgs.requireString(args, "command")
        require(command.length <= MAX_COMMAND_LENGTH) { "Command too long (${command.length} characters, limit $MAX_COMMAND_LENGTH)" }
        val cwd = directory(args["cwd"]?.jsonPrimitive?.content)
        val observer = if (isLikelyBuildCommand(command) && environment != null) {
            val base = if (cwd == environment.id.workspace || cwd == environment.logicalWorkspace) "" else
                ToolFileArtifacts.relativePath(cwd, environment.id.workspace) ?: ToolFileArtifacts.relativePath(cwd, environment.logicalWorkspace)
            base?.let { BuildArtifactObserver(environment.files, it) }
        } else null
        val before = observer?.scan()
        val commandOutputCompressionEnabled = settingsDataStore?.let { prefs ->
            runCatching { prefs.commandOutputCompressionEnabled.first() }.getOrDefault(true)
        } ?: true
        val preparedCommand = RtkCommandOptimizer.prepare(command, commandOutputCompressionEnabled)
        val configuredTimeoutSeconds = settingsDataStore?.let { prefs ->
            runCatching { prefs.baseCommandTimeoutSeconds.first() }
                .getOrDefault(AgentPreferences.DEFAULT_BASE_COMMAND_TIMEOUT_SECONDS)
        } ?: AgentPreferences.DEFAULT_BASE_COMMAND_TIMEOUT_SECONDS
        val timeoutSeconds = JsonArgs.optionalLong(
            args = args,
            key = "timeout_seconds",
            default = configuredTimeoutSeconds.toLong(),
            min = MIN_BASE_TIMEOUT_SECONDS,
            max = MAX_BASE_TIMEOUT_SECONDS,
        )
        val botEnv = botSecrets?.environmentForSession(sessionId).orEmpty()
        val mergedEnv = if (botEnv.isEmpty()) preparedCommand.environment else botEnv + preparedCommand.environment
        val result = try {
            CommandOutputCapture().use { capture ->
                val executed = commands.execute(ShellCommand(preparedCommand.commandLine, cwd, mergedEnv,
                    timeoutSeconds * 1000L, outputCapture = capture, memoryHeavy = CommandResourcePolicy.isHeavy(command),
                    sessionId = sessionId.ifBlank { null }))
                capture.expand(executed)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (throwable: Throwable) {
            // 执行器异常（运行时未就绪/PRoot 无法启动等）≠ 命令失败：归因后用环境故障文案
            // 返回，避免模型把它当命令错误去盲目修正重试；未命中环境签名则保持原语义上抛。
            val environmentFailure = ExecutionEnvironmentClassifier.classify(throwable)
                ?: throw throwable
            return false to ExecutionEnvironmentClassifier.resultText(environmentFailure)
        }
        // PRoot 自身拒绝（rootfs 缺失等方言）同样先于命令失败反思文案归因
        ExecutionEnvironmentClassifier.classifyDenial(result)?.let {
            return false to ExecutionEnvironmentClassifier.resultText(it)
        }
        val stdout = result.stdout.trim()
        val stderr = result.stderr.trim()
        val isSuccess = result.isSuccess

        // 🌟 AI 场景感知：构建失败或 APK 产物生成时主动通知工作流总线
        val projectName = workspace.trim('/').substringAfterLast('/').ifBlank { "workspace" }
        if (!isSuccess && isLikelyBuildCommand(command)) {
            val buildError = (stderr.ifBlank { stdout }).safeTake(4000)
            workflowSignals?.emit(WorkflowSignal.BuildFailed(projectName, cwd, buildError))
        }
        if (observer != null && before != null) {
            val artifacts = observer.after(before, observer.scan(), System.currentTimeMillis())
            metadata?.set(ToolFileArtifacts.METADATA_KEY, ToolFileArtifacts.encode(artifacts.files, artifacts.complete))
            if (isSuccess) artifacts.files.filter { it.origin == FileArtifactOrigin.NEW_AFTER_COMMAND || it.origin == FileArtifactOrigin.CHANGED_AFTER_COMMAND }.forEach {
                workflowSignals?.emit(WorkflowSignal.ApkGenerated(projectName, cwd, "${environment!!.id.workspace.trimEnd('/')}/${it.path}", sha256 = it.sha256, sizeBytes = it.bytes))
                fileRegistrar?.recordArtifact(workspace, it.path, sessionId, "base:build",
                    top.wkbin.taixu.core.model.WorkspaceFileCategory.BUILD_ARTIFACT, "Build output artifacts", it.sha256, it.bytes)
            }
        } else if (isLikelyBuildCommand(command)) {
            metadata?.set(ToolFileArtifacts.METADATA_KEY, ToolFileArtifacts.encode(emptyList(), complete = false))
        }

        val body = buildString {
            append("exit ${result.exitCode} · ${result.durationMs} ms")
            if (result.resourceWaitMs > 0) append(" · resource queue ${result.resourceWaitMs} ms")
            if (stdout.isNotEmpty()) append("\n$stdout")
            if (stderr.isNotEmpty()) append("\n$stderr")
            if (!isSuccess && result.exitCode != 0) {
                append("\n\n[Failure reflection & correction requirements]")
                append("\nThe command returned a non-zero exit code (${result.exitCode}). Read the error output above carefully:")
                append("\n1. Never re-run the failed command unchanged;")
                append("\n2. Determine whether it is a misspelled argument, a missing path, a missing system dependency in the sandbox, or a syntax error;")
                append("\n3. Fix the command, install dependencies with the package manager, or switch to another tool before continuing.")
                BashismDetector.explain(command)?.let { append("\n\n").append(it) }
            }
        }
        return isSuccess to body
    }

    private suspend fun executeProcess(args: JsonObject, commands: ExecutionCommands, directory: (String?) -> String, sessionId: String = ""): Pair<Boolean, String> {
        val action = JsonArgs.requireString(args, "action").trim().lowercase()
        return when (action) {
            "start" -> {
                val externalId = requireProcessId(args)
                val command = JsonArgs.requireString(args, "command")
                require(command.length <= MAX_COMMAND_LENGTH) { "Command too long (${command.length} characters, limit $MAX_COMMAND_LENGTH)" }
                val cwd = directory(args["cwd"]?.jsonPrimitive?.content)
                val existing = commands.listBackground().firstOrNull { it.id == externalId && it.session.isAlive }
                require(existing == null) { "Background process $externalId is already running; query its status or stop it first" }
                val botEnv = botSecrets?.environmentForSession(sessionId).orEmpty()
                val managed = try {
                    commands.startBackground(
                        id = externalId,
                        command = ShellCommand(
                            commandLine = command,
                            workingDirectory = cwd,
                            environment = botEnv,
                            timeoutMs = Long.MAX_VALUE,
                            sessionId = sessionId.ifBlank { null },
                        ),
                    )
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    val environmentFailure = ExecutionEnvironmentClassifier.classify(throwable)
                        ?: throw throwable
                    return false to ExecutionEnvironmentClassifier.resultText(environmentFailure)
                }
                true to buildString {
                    append("Background process started: ").append(externalId)
                    managed.pid?.let { append("\npid: ").append(it) }
                    append("\nWorking directory: ").append(cwd)
                    append("\nManage it with process(status/logs/stop); the command should run in foreground mode — don't wrap it in nohup or &.")
                }
            }
            "status" -> {
                val externalId = requireProcessId(args)
                val managed = commands.listBackground().firstOrNull { it.id == externalId }
                    ?: return false to "Background process not found: $externalId"
                true to buildString {
                    append("Background process: ").append(externalId)
                    append("\nStatus: ").append(if (managed.session.isAlive) "Running" else "Exited")
                    managed.pid?.let { append("\npid: ").append(it) }
                    append("\nRunning for: ").append((System.currentTimeMillis() - managed.startedAt).coerceAtLeast(0L)).append(" ms")
                }
            }
            "logs" -> {
                val externalId = requireProcessId(args)
                val tailLines = JsonArgs.optionalLong(args, "tail_lines", DEFAULT_PROCESS_LOG_LINES, 1L, MAX_PROCESS_LOG_LINES).toInt()
                val logs = commands.getBackgroundLogs(externalId).takeLast(tailLines)
                true to if (logs.isEmpty()) "Background process $externalId has no logs yet" else logs.joinToString("\n")
            }
            "list" -> {
                val managed = commands.listBackground()
                true to if (managed.isEmpty()) {
                    "There are no Agent-managed background processes"
                } else {
                    managed.joinToString("\n") {
                        val externalId = it.id
                        "$externalId · ${if (it.session.isAlive) "running" else "exited"} · ${(System.currentTimeMillis() - it.startedAt).coerceAtLeast(0L)} ms"
                    }
                }
            }
            "stop" -> {
                val externalId = requireProcessId(args)
                val stopped = commands.stopBackground(externalId)
                stopped to if (stopped) "Background process stopped: $externalId" else "Background process not found: $externalId"
            }
            else -> false to "Unsupported process action: $action; available: start/status/logs/list/stop"
        }
    }

    private fun requireProcessId(args: JsonObject): String {
        val id = JsonArgs.requireString(args, "id").trim().lowercase()
        require(PROCESS_ID.matches(id)) { "Process id may only contain lowercase letters, digits, dots, underscores and hyphens, length 1-64" }
        return id
    }

    companion object {
        const val MIN_BASE_TIMEOUT_SECONDS = 1L
        // 前台单命令上限 15min
        const val MAX_BASE_TIMEOUT_SECONDS = 900L
        const val MAX_COMMAND_LENGTH = 32 * 1024
        const val DEFAULT_PROCESS_LOG_LINES = 120L
        const val MAX_PROCESS_LOG_LINES = 500L
        const val AGENT_PROCESS_PREFIX = "agent-process:"
        val PROCESS_ID = Regex("[a-z0-9][a-z0-9._-]{0,63}")

        private fun isLikelyBuildCommand(cmd: String): Boolean {
            val lower = cmd.lowercase()
            return lower.contains("gradle") || lower.contains("assemble") || lower.contains("taixu-build") || lower.contains("flutter build") ||
                lower.contains("cargo build") || lower.contains("make") || lower.contains("cmake")
        }
    }
}
