package top.wkbin.taixu.harness.prompt

import top.wkbin.taixu.runtime.environment.ExecutionEnvironment

internal fun executionLocationVariables(remote: Boolean) = mapOf(
    "EXECUTION_LOCATION" to if (remote) "Remote Linux server" else "Android private Linux Sandbox",
    "EXECUTION_ARCH" to if (remote) "Detected via uname -m" else "aarch64",
    "EXECUTION_LAYER" to if (remote) "SSH (permissions determined by the server user)" else "PRoot (no real kernel-level root / systemd)",
)

internal fun remoteEnvironmentPrompt(environment: ExecutionEnvironment): String =
    PromptResourceLoader.render(
        "prompts/system/environment-remote.md",
        mapOf("WORKSPACE" to environment.id.workspace),
    )
