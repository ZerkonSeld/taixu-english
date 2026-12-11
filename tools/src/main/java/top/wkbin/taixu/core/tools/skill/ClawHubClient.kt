package top.wkbin.taixu.core.tools.skill

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import top.wkbin.taixu.core.common.files.BoundedStreamCopy
import top.wkbin.taixu.core.common.result.AppError
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.core.common.result.ErrorCode
import top.wkbin.taixu.core.model.skill.ClawHubMarketDetail
import top.wkbin.taixu.core.model.skill.ClawHubMarketItem
import top.wkbin.taixu.core.model.skill.SkillPermission
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
/**
 * ClawHub 在线技能市场客户端（提供在线生态检索、下载与离线精选包降级）。
 */
class ClawHubClient(
    private val httpClient: OkHttpClient,
    private val hubRegistryBaseUrl: String = DEFAULT_CLAWHUB_URL,
) {

    /** 最近一次 [fetchMarketCatalog] 是否使用了内置离线精选降级（远端市场未接入或不可达）。 */
    @Volatile
    var lastCatalogUsedOfflineFallback: Boolean = true
        private set

    /**
     * 获取市场技能列表（支持搜索与分类过滤，网络不可达时自动降级到精选离线库）。
     */
    suspend fun fetchMarketCatalog(
        query: String? = null,
        category: String? = null,
    ): AppResult<List<ClawHubMarketItem>> {
        val remoteResult = runCatching { fetchRemoteCatalog() }
        val remote = remoteResult.getOrNull()?.takeIf { it.isNotEmpty() }
        lastCatalogUsedOfflineFallback = remote == null
        val catalog = remote ?: BUILTIN_PRESET_ITEMS

        val filtered = catalog.filter { item ->
            val matchesQuery = query.isNullOrBlank() ||
                item.name.contains(query, ignoreCase = true) ||
                item.description.contains(query, ignoreCase = true) ||
                item.tags.any { it.contains(query, ignoreCase = true) }
            val matchesCategory = category.isNullOrBlank() ||
                item.category.equals(category, ignoreCase = true)
            matchesQuery && matchesCategory
        }

        return AppResult.Success(filtered)
    }

    /**
     * 获取指定技能的市场详情信息。
     */
    suspend fun fetchPackageDetail(skillId: String): AppResult<ClawHubMarketDetail> {
        val preset = BUILTIN_PRESET_DETAILS[skillId]
        if (preset != null) {
            return AppResult.Success(preset)
        }

        // 尝试从远端获取
        val item = fetchMarketCatalog().let { res ->
            if (res is AppResult.Success) res.data.firstOrNull { it.id == skillId } else null
        } ?: return AppResult.Failure(AppError(ErrorCode.NETWORK, "Skill not found in the ClawHub marketplace: $skillId"))

        return AppResult.Success(
            ClawHubMarketDetail(
                item = item,
                readmeMarkdown = item.description,
                license = "Apache-2.0",
                templateSummary = listOf("SKILL.md", "AGENT.md", "TOOLS.md"),
            ),
        )
    }

    /**
     * 下载技能包的 ZIP 字节数据（离线精选包则由内置模板动态生成标准 ZIP 包）。
     */
    suspend fun downloadPackage(skillId: String): AppResult<ByteArray> {
        val builtInGen = BUILTIN_PACKAGE_GENERATORS[skillId]
        if (builtInGen != null) {
            return AppResult.Success(builtInGen())
        }

        // 尝试从网络下载
        return runCatching {
            val url = "$hubRegistryBaseUrl/packages/${URLEncoder.encode(skillId, StandardCharsets.UTF_8.name())}.zip"
            val request = Request.Builder().url(url).build()
            withContext(Dispatchers.IO) {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Failed to download Skill package from ClawHub, HTTP status code: ${response.code}")
                    }
                    val body = response.body
                    val contentLength = body.contentLength()
                    if (contentLength > SkillPackageParser.MAX_ZIP_TOTAL_BYTES) {
                        error("Remote Skill package size (${contentLength / 1024 / 1024}MB) exceeds the system limit (${SkillPackageParser.MAX_ZIP_TOTAL_BYTES / 1024 / 1024}MB)")
                    }
                    val bos = ByteArrayOutputStream()
                    BoundedStreamCopy.copy(
                        input = body.byteStream(),
                        output = bos,
                        maxBytes = SkillPackageParser.MAX_ZIP_TOTAL_BYTES,
                        policy = BoundedStreamCopy.OverflowPolicy.ABORT,
                    )
                    AppResult.Success(bos.toByteArray())
                }
            }
        }.getOrElse { err ->
            AppResult.Failure(AppError(ErrorCode.DOWNLOAD, err.message ?: "Failed to download Skill", err))
        }
    }

    private suspend fun fetchRemoteCatalog(): List<ClawHubMarketItem>? {
        if (hubRegistryBaseUrl.isBlank() || hubRegistryBaseUrl.startsWith("mock://")) return null
        val request = Request.Builder().url("${hubRegistryBaseUrl.trimEnd('/')}/catalog.json").header("Accept", "application/json").build()
        return withContext(Dispatchers.IO) {
            httpClient.newCall(request).execute().use { response ->
                val body = if (response.isSuccessful) response.body?.string()?.takeIf { it.isNotBlank() } else null
                body?.let { runCatching { catalogJson.decodeFromString<List<ClawHubMarketItem>>(it) }.getOrNull() }
            }
        }
    }

    companion object {
        private val catalogJson = Json { ignoreUnknownKeys = true }
        const val DEFAULT_CLAWHUB_URL = ""

        /**
         * 内置 5 款精选高质量生态技能（完全对标 PalmClaw / OpenMinis 规范）。
         */
        val BUILTIN_PRESET_ITEMS: List<ClawHubMarketItem> = listOf(
            ClawHubMarketItem(
                id = "git-workflow",
                name = "Git Workflow & Review Master",
                version = "1.2.0",
                description = "Follows the semantic Conventional Commits spec, intelligently analyzes branch state and code diffs, and writes rigorous Commit / PR descriptions.",
                author = "TaiXu Core Team",
                icon = "GitBranch",
                tags = listOf("Git", "Review", "Workflow", "DevOps"),
                category = "Engineering",
                downloadUrl = "builtin://git-workflow",
                stars = 428,
                requiredTools = listOf("git"),
                permissions = listOf(SkillPermission.EXEC_COMMAND),
            ),
            ClawHubMarketItem(
                id = "code-auditor",
                name = "Code Security & Architecture Review",
                version = "1.1.0",
                description = "Fine-grained, small-step review for Kotlin, Java, Rust and C++, identifying null pointer risks, memory leaks and dangerous system calls, with refactoring suggestions.",
                author = "PalmClaw Security Lab",
                icon = "ShieldCheck",
                tags = listOf("Safe", "Code review", "重构", "Architecture"),
                category = "Security audit",
                downloadUrl = "builtin://code-auditor",
                stars = 389,
                requiredTools = emptyList(),
                permissions = listOf(SkillPermission.FILE_WRITE),
            ),
            ClawHubMarketItem(
                id = "python-pro",
                name = "Sandbox Python Data & Scientific Computing",
                version = "2.0.1",
                description = "Uses Python3 inside the PRoot Sandbox for data statistics, mathematical derivation and automation script debugging; supports offline NumPy / Pandas workflows.",
                author = "Community SciPy",
                icon = "Code",
                tags = listOf("Python", "Data science", "script", "sandbox"),
                category = "Data & algorithms",
                downloadUrl = "builtin://python-pro",
                stars = 512,
                requiredTools = listOf("python3"),
                permissions = listOf(SkillPermission.EXEC_COMMAND, SkillPermission.FILE_WRITE),
            ),
            ClawHubMarketItem(
                id = "linux-doctor",
                name = "PRoot Sandbox Self-check & Diagnostics Expert",
                version = "1.0.5",
                description = "Deeply familiar with Android PRoot user-space Sandbox boundaries; quickly troubleshoots leftover dpkg state, mount point read/write failures, managed background processes and network connectivity.",
                author = "TaiXu Runtime Lab",
                icon = "Terminal",
                tags = listOf("Linux", "sandbox", "Diagnose", "PRoot"),
                category = "System Ops",
                downloadUrl = "builtin://linux-doctor",
                stars = 640,
                requiredTools = listOf("bash", "ps"),
                permissions = listOf(SkillPermission.EXEC_COMMAND, SkillPermission.SYSTEM_PROBE),
            ),
            ClawHubMarketItem(
                id = "doc-craftsman",
                name = "Technical Design & Documentation Polish Master",
                version = "1.3.0",
                description = "Follows Google Developer / Markdown conventions to produce well-structured technical docs, architecture ADRs, API specs and release notes.",
                author = "Documentation Guild",
                icon = "BookOpen",
                tags = listOf("Docs", "Markdown", "Design", "ADR"),
                category = "Documentation",
                downloadUrl = "builtin://doc-craftsman",
                stars = 275,
                requiredTools = emptyList(),
                permissions = listOf(SkillPermission.FILE_WRITE),
            ),
        )

        val BUILTIN_PRESET_DETAILS: Map<String, ClawHubMarketDetail> = BUILTIN_PRESET_ITEMS.associate { item ->
            item.id to ClawHubMarketDetail(
                item = item,
                readmeMarkdown = """
                    # ${item.name} (${item.id})
                    
                    ${item.description}
                    
                    ## Declarative template structure
                    - `SKILL.md`: Skill entry overview and YAML Frontmatter
                    - `AGENT.md`: Core Agent decision and Workflow tree
                    - `SOUL.md`: Communication tone, value red lines and persona
                    - `TOOLS.md`: Sandbox Tool call conventions and output spec
                """.trimIndent(),
                templateSummary = listOf("SKILL.md", "AGENT.md", "SOUL.md", "TOOLS.md"),
            )
        }

        /**
         * 动态生成标准精选技能 ZIP 字节流。
         */
        val BUILTIN_PACKAGE_GENERATORS: Map<String, () -> ByteArray> = mapOf(
            "git-workflow" to {
                createZipPackage(
                    skillMd = """
                        ---
                        id: git-workflow
                        name: Git Workflow & Review Master
                        version: 1.2.0
                        description: Follows the semantic Conventional Commits spec and intelligently analyzes branch state and code diffs.
                        author: TaiXu Core Team
                        category: Development Engineering
                        tags: Git, Review, DevOps
                        permissions: [exec_command]
                        required_tools: [git]
                        trigger_command: /git
                        ---
                        # Git Workflow Specialization Guide
                        This Skill gives the TaiXu Agent the ability to perform strict code version control in the Sandbox.
                    """.trimIndent(),
                    agentMd = """
                        1. Before committing any code change, always run `git status -s` and `git diff` to confirm the scope of the change;
                        2. Commit Messages must follow the Conventional Commits spec, with the subject kept under 50 characters;
                        3. If untracked files were missed, proactively ask the user whether to add them to version control.
                    """.trimIndent(),
                    soulMd = """
                        Rigorous, thorough, obsessed with clean code, and keenly alert to any unverified or incomplete commit.
                    """.trimIndent(),
                    toolsMd = """
                        Only use the `git` command line installed in the Sandbox. Never use high-risk destructive flags such as `git push --force`.
                    """.trimIndent(),
                )
            },
            "code-auditor" to {
                createZipPackage(
                    skillMd = """
                        ---
                        id: code-auditor
                        name: Code Security & Architecture Review
                        version: 1.1.0
                        description: Static code security and architecture review for mobile and pure Kotlin/Java modules.
                        author: PalmClaw Security Lab
                        category: Security Audit
                        tags: Security, Code Review, Architecture
                        permissions: [file_write]
                        trigger_command: /audit
                        ---
                        # Code Security & Architecture Review
                        Helps developers statically find potential vulnerabilities and anti-patterns locally.
                    """.trimIndent(),
                    agentMd = """
                        1. Review focus: input validation, memory leaks, null safety (NPE), uncaught exceptions and concurrency races;
                        2. When writing the review report, split it into [Critical], [Improvement] and [Hardening];
                        3. Refactor in small iterative steps, keeping semantics unchanged.
                    """.trimIndent(),
                    soulMd = """
                        Objective and constructive; always provides a good fix example alongside each issue.
                    """.trimIndent(),
                    toolsMd = """
                        Prefer `read` to inspect target files and the `edit` Tool for precise changes; never overwrite unverified file content.
                    """.trimIndent(),
                )
            },
            "python-pro" to {
                createZipPackage(
                    skillMd = """
                        ---
                        id: python-pro
                        name: Sandbox Python Data & Scientific Computing
                        version: 2.0.1
                        description: Uses Python3 in the Sandbox to run data processing and automation scripts.
                        author: Community SciPy
                        category: Data & Algorithms
                        tags: Python, Data Science, Scripts
                        permissions: [exec_command, file_write]
                        required_tools: [python3]
                        trigger_command: /python
                        ---
                        # Python Scientific Computing Specialization
                    """.trimIndent(),
                    agentMd = """
                        1. When writing standalone Python scripts, declare `#!/usr/bin/env python3` on the first line;
                        2. For data processing Tasks, mind Sandbox memory (keep under 256MB by default) and prefer generators or streaming iteration;
                        3. For complex statistics, provide detailed output and console table visualizations.
                    """.trimIndent(),
                    soulMd = """
                        Efficient, mathematically rigorous, highly sensitive to performance and memory overhead.
                    """.trimIndent(),
                    toolsMd = """
                        Call `python3` via `base` or `process`. If third-party packages are missing, guide the user to configure them via the Sandbox environment.
                    """.trimIndent(),
                )
            },
            "linux-doctor" to {
                createZipPackage(
                    skillMd = """
                        ---
                        id: linux-doctor
                        name: PRoot Sandbox Self-check & Diagnostics Expert
                        version: 1.0.5
                        description: Troubleshoots Sandbox state, dpkg leftovers, mounts and foreground/background processes.
                        author: TaiXu Runtime Lab
                        category: System Operations
                        tags: Linux, Sandbox, Diagnostics
                        permissions: [exec_command, system_probe]
                        required_tools: [bash, ps]
                        trigger_command: /doctor
                        ---
                        # Sandbox Environment Self-check Guide
                    """.trimIndent(),
                    agentMd = """
                        1. Recognize the rootless user-space limits of Android PRoot;
                        2. When dpkg installs fail, guide checking `/var/lib/dpkg/updates` and setuid dropping;
                        3. Background services must be supervised by the TaiXu process manager to avoid orphan process reaping.
                    """.trimIndent(),
                    soulMd = """
                        Calm, composed, with rigorous troubleshooting logic, like a seasoned, experienced Linux systems engineer.
                    """.trimIndent(),
                    toolsMd = """
                        Read-only first: diagnose with `ps`, `df`, `free` before making any fixes.
                    """.trimIndent(),
                )
            },
            "doc-craftsman" to {
                createZipPackage(
                    skillMd = """
                        ---
                        id: doc-craftsman
                        name: Technical Design & Documentation Polishing Master
                        version: 1.3.0
                        description: Composes well-structured technical docs, architecture ADRs and release notes.
                        author: Documentation Guild
                        category: Documentation Writing
                        tags: Docs, Markdown, ADR
                        permissions: [file_write]
                        trigger_command: /doc
                        ---
                        # Technical Documentation Composition & Polishing Guide
                    """.trimIndent(),
                    agentMd = """
                        1. Follow clear GitHub Flavored Markdown conventions;
                        2. Make good use of Mermaid sequence diagrams, architecture diagrams and parameter tables to explain complex systems;
                        3. Use concise, accurate language and avoid long boilerplate.
                    """.trimIndent(),
                    soulMd = """
                        Clear, elegant, pursuing excellent typography and a great reading experience.
                    """.trimIndent(),
                    toolsMd = """
                        Output structured markdown files via `write` or `edit`.
                    """.trimIndent(),
                )
            },
        )

        private fun createZipPackage(
            skillMd: String,
            agentMd: String? = null,
            soulMd: String? = null,
            toolsMd: String? = null,
            userMd: String? = null,
            memoryMd: String? = null,
        ): ByteArray {
            val bos = ByteArrayOutputStream()
            ZipOutputStream(bos).use { zos ->
                fun addFile(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(StandardCharsets.UTF_8))
                    zos.closeEntry()
                }

                addFile("SKILL.md", skillMd)
                agentMd?.let { addFile("AGENT.md", it) }
                soulMd?.let { addFile("SOUL.md", it) }
                toolsMd?.let { addFile("TOOLS.md", it) }
                userMd?.let { addFile("USER.md", it) }
                memoryMd?.let { addFile("MEMORY.md", it) }
            }
            return bos.toByteArray()
        }
    }
}
