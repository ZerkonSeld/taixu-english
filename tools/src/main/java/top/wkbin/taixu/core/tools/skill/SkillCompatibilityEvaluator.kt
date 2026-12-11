package top.wkbin.taixu.core.tools.skill

import top.wkbin.taixu.core.model.skill.CompatibilityLevel
import top.wkbin.taixu.core.model.skill.SkillCompatibilityResult
import top.wkbin.taixu.core.model.skill.SkillPackage
import top.wkbin.taixu.core.tools.ToolRegistry

/**
 * 技能兼容性与依赖评估器（静态评估技能在当前移动端 PRoot 沙箱与太墟环境下的适配度）。
 */
class SkillCompatibilityEvaluator(
    private val toolRegistry: ToolRegistry? = null,
) {
    /**
     * 评估技能包对当前 TaiXu 运行时环境的兼容性。
     */
    fun evaluate(pkg: SkillPackage): SkillCompatibilityResult {
        val notes = mutableListOf<String>()
        val missingTools = mutableListOf<String>()
        val unsupportedRuntimes = mutableListOf<String>()

        // 1. 运行时沙箱兼容性检查
        val declaredRuntimes = pkg.manifest.compatibleRuntimes
        if (declaredRuntimes.isNotEmpty()) {
            val supportedInTaiXu = setOf("proot", "debian", "ubuntu", "alpine", "linux", "android", "arm64", "aarch64")
            val hasOverlap = declaredRuntimes.any { it.lowercase() in supportedInTaiXu }
            if (!hasOverlap) {
                unsupportedRuntimes.addAll(declaredRuntimes)
                notes.add("This Skill's declared target runtime (${declaredRuntimes.joinToString()}) does not match TaiXu Android PRoot (arm64-v8a)")
            }
        }

        // 2. 依赖外部命令/工具检查
        val requiredTools = pkg.manifest.requiredTools
        if (requiredTools.isNotEmpty()) {
            val installedToolIds = toolRegistry?.load()?.map { it.id.lowercase() }?.toSet().orEmpty()
            requiredTools.forEach { tool ->
                val normalized = tool.trim().lowercase()
                val isBuiltinLinuxCommand = normalized in BUILTIN_SANDBOX_COMMANDS
                val isRegisteredInTaiXu = normalized in installedToolIds

                if (!isBuiltinLinuxCommand && !isRegisteredInTaiXu) {
                    missingTools.add(tool)
                    notes.add("Missing prerequisite Tool dependency: `$tool` (install it in the Sandbox via apt or configure the matching Recipe in the Tool Center)")
                }
            }
        }

        // 3. 评定综合兼容度
        val level = when {
            unsupportedRuntimes.isNotEmpty() -> CompatibilityLevel.INCOMPATIBLE
            missingTools.isNotEmpty() -> CompatibilityLevel.PARTIALLY_COMPATIBLE
            else -> CompatibilityLevel.COMPATIBLE
        }

        if (level == CompatibilityLevel.COMPATIBLE) {
            notes.add("Fully compatible with the current TaiXu Sandbox (Debian arm64-v8a); all prerequisites are ready.")
        }

        return SkillCompatibilityResult(
            level = level,
            missingTools = missingTools,
            unsupportedRuntimes = unsupportedRuntimes,
            notes = notes,
        )
    }

    companion object {
        /** 太墟 Debian 沙箱预置或基础 Linux 核心命令列表。 */
        private val BUILTIN_SANDBOX_COMMANDS = setOf(
            "sh", "bash", "cat", "echo", "grep", "find", "sed", "awk",
            "ls", "cp", "mv", "rm", "mkdir", "chmod", "ps", "tar", "gzip",
            "taixu-build", "taixu",
        )
    }
}
