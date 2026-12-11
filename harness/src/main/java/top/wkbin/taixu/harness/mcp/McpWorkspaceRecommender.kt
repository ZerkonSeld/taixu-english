package top.wkbin.taixu.harness.mcp

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 工作区感知的 MCP 预设推荐器（Harness 2.0 Phase 3.1 的第一块切片）。
 *
 * 扫描工作区顶层目录的文件特征，匹配内置 MCP 预设的启用信号：
 * - `.git` 目录 → Git 协同中心
 * - `*.db / *.sqlite*` → SQLite 探索器
 * - `*.apk` → Android 逆向与 APK 审计
 * - 代码文件达到密度阈值 → CodeGraph 代码知识图谱
 *
 * 只做轻量顶层扫描（不递归、限制条目数），结果供 UI 提示用户一键启用；
 * 不自动启用任何服务，启用决定权始终在用户。
 */
class McpWorkspaceRecommender() {

    data class Recommendation(
        val presetId: String,
        val presetName: String,
        val reason: String,
        /**
         * 该能力不再随 APK 内置，需要先在「设置 → 工具中心 → MCP 能力仓库」安装组件。
         * UI 据此把"一键启用"换成"先去安装"，避免用户点了开关却发现服务起不来。
         */
        val needsInstall: Boolean = false,
    )

    suspend fun recommend(workspaceDir: File?): List<Recommendation> = withContext(Dispatchers.IO) {
        val root = workspaceDir?.takeIf { it.isDirectory } ?: return@withContext emptyList()
        val entries = runCatching { root.listFiles()?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .take(MAX_SCAN_ENTRIES)
        if (entries.isEmpty()) return@withContext emptyList()

        val recommendations = mutableListOf<Recommendation>()
        if (entries.any { it.isDirectory && it.name == ".git" }) {
            recommendations += Recommendation(
                presetId = "mcp_git",
                presetName = "Git repository collaboration hub",
                reason = "Git repository (.git) detected; when enabled, the Agent can analyze commit history, branches and diffs directly",
            )
        }
        if (entries.any { it.isFile && it.extension.lowercase() in SQLITE_EXTENSIONS }) {
            recommendations += Recommendation(
                presetId = "mcp_sqlite",
                presetName = "SQLite database explorer",
                reason = "SQLite database file detected; when enabled, the Agent can query and analyze the data directly",
            )
        }
        if (entries.any { it.isFile && it.extension.lowercase() == "apk" }) {
            recommendations += Recommendation(
                presetId = "mcp_apktool",
                presetName = "Android reverse engineering & APK audit",
                reason = "APK file detected; when enabled, the Agent can decompile it and analyze manifest permissions and Smali code",
            )
        }
        val codeFileCount = entries.count { it.isFile && it.extension.lowercase() in CODE_EXTENSIONS }
        if (codeFileCount >= CODE_FILE_THRESHOLD) {
            recommendations += Recommendation(
                presetId = "mcp_codegraph",
                presetName = "CodeGraph Code Knowledge Graph",
                reason = "$codeFileCount code files detected. This capability comes from an upstream npm package and is no longer built in; " +
                    "install the component in \"Settings → Tool Center → MCP Capability Repository\" first; once installed it can build a symbol index " +
                    "to reduce the number of calls needed to explore code",
                needsInstall = true,
            )
        }
        recommendations
    }

    companion object {
        private val SQLITE_EXTENSIONS = setOf("db", "sqlite", "sqlite3")
        private val CODE_EXTENSIONS = setOf(
            "kt", "java", "py", "js", "ts", "jsx", "tsx",
            "c", "cc", "cpp", "h", "hpp", "rs", "go", "smali",
        )
        private const val CODE_FILE_THRESHOLD = 3
        private const val MAX_SCAN_ENTRIES = 500
    }
}
