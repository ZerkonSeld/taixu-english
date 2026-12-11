package top.wkbin.taixu.ui.workspace

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import top.wkbin.taixu.runtime.shell.ShellCommand

internal const val WORKSPACE_RUN_FILE = ".taixu-run.json"
internal const val WORKSPACE_RUN_MAX_BYTES = 64 * 1024
internal val workspaceRunSample = """
    {
      "configurations": [
        {
          "name": "Workspace check",
          "command": "pwd",
          "cwd": "."
        }
      ]
    }
""".trimIndent() + "\n"

@Serializable
internal data class WorkspaceRunConfig(
    val name: String,
    val command: String,
    val cwd: String = ".",
    val previewPort: Int? = null,
) {
    init {
        require(name.isNotBlank() && name.length <= 80 && name.none(Char::isISOControl)) { "Invalid run configuration name" }
        require(command.isNotBlank() && command.length <= 4_096 && '\u0000' !in command) { "Run command is empty or exceeds the limit" }
        require(cwd.isNotBlank() && cwd.length <= 1_024 && !cwd.startsWith('/') && cwd.none { it == '\\' || it.isISOControl() } &&
            cwd.split('/').none { it == ".." }) { "Working directory must be inside the project" }
        require(previewPort == null || previewPort in 1..65_535) { "Preview port must be between 1–65535" }
    }

    val previewUrl: String? get() = previewPort?.let { "http://127.0.0.1:$it/" }

    fun shellCommand(projectPath: String) = ShellCommand(
        commandLine = command,
        workingDirectory = listOf(projectPath.trimEnd('/'), cwd)
            .joinToString("/").split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/", prefix = "/"),
    )
}

@Serializable
private data class WorkspaceRunFile(
    val version: Int = 1,
    val configurations: List<WorkspaceRunConfig>,
)

internal fun parseWorkspaceRunConfigs(text: String): List<WorkspaceRunConfig> {
    require(text.length <= WORKSPACE_RUN_MAX_BYTES) { "Run configuration file is too large" }
    val file = Json.decodeFromString<WorkspaceRunFile>(text)
    require(file.version == 1) { "This run configuration version is not supported" }
    require(file.configurations.size <= 24) { "Run configurations exceed 24 items" }
    require(file.configurations.distinctBy { it.name }.size == file.configurations.size) { "Duplicate run configuration name" }
    return file.configurations
}
