package top.wkbin.taixu.iteration.engine

import java.io.File

/**
 * CustomIterationBootstrap — 太墟自定义迭代环境自举引擎。
 *
 * 职责：
 * 1. 只 `mkdir` 空的隔离工作区 `~/custom_taixu`，供随后 `git clone` 使用；
 * 2. 把 `taixu-custom-iteration` Skill 落到 Agent 的真实扫描根
 *    （`<attachmentsDir>/skills` 与 `<workspaceDir>/skills`）；
 * 3. 把 GitHub Actions 工作流模板写到克隆目标之外的缓存；
 * 4. 生成引导 Prompt。云端构建目标使用已解析的 Fork，解析不到时要求 Agent 先读 `git remote`。
 *
 * 路径契约（与 [top.wkbin.taixu.runtime.RuntimePathManager] / PRoot 绑定一致）：
 * - 宿主 `homeDir` 绑定到 guest `/root`，工作区即 `homeDir/custom_taixu` → `~/custom_taixu`；
 * - `attachmentsDir` 绑定到 `/attachments`，`workspaceDir` 绑定到 `/workspace`。
 *
 * `AgentSkillRepository.standardScanRoots` 只扫描上述两个 `skills` 目录，以及
 * **workspaceDir 树下**的 `.agents/skills`。`~/custom_taixu` 不在这棵树里，
 * 因此克隆前不会向 `~/custom_taixu/.agents` 或 `~/custom_taixu/.github` 写入任何文件。
 * 项目级 Skill / 工作流若要进入 Fork，由 Prompt 在克隆完成之后复制。
 */
object CustomIterationBootstrap {

    const val WORKSPACE_NAME = "custom_taixu"
    const val OFFICIAL_REPO = "https://github.com/taixu-lab/taixu"
    const val OFFICIAL_REPO_SLUG = "taixu-lab/taixu"
    const val DEFAULT_BRANCH = "main"

    /** 模块 assets 中的 Skill 名称与工作流文件名。 */
    const val SKILL_NAME = "taixu-custom-iteration"
    const val WORKFLOW_FILE = "taixudev-build.yml"

    /** assets 内源路径（随 feature:custom_iteration 模块合并进 APK）。 */
    const val ASSET_SKILL = "skills/$SKILL_NAME/SKILL.md"
    const val ASSET_WORKFLOW = "templates/workflows/$WORKFLOW_FILE"

    /** 挂到 attachments / workspace 两个真实扫描根之下的 Skill 相对路径。 */
    const val SKILL_RELATIVE_IN_SCAN_ROOT = "skills/$SKILL_NAME/SKILL.md"

    /**
     * 工作流模板缓存，相对 [CustomIterationPaths.attachmentsDir]。
     * guest 视角为 [GUEST_WORKFLOW_CACHE]，不在克隆目标内。
     */
    const val WORKFLOW_CACHE_RELATIVE = "templates/workflows/$WORKFLOW_FILE"

    /** 克隆完成之后、可选地提交进 Fork 的相对路径。自举阶段不创建它们。 */
    const val WORKFLOW_RELATIVE = ".github/workflows/$WORKFLOW_FILE"
    const val AGENT_SKILL_RELATIVE = ".agents/skills/$SKILL_NAME/SKILL.md"

    /** guest 视角的绝对路径，用于生成提示词。 */
    const val GUEST_HOME = "/root"
    const val GUEST_ATTACHMENTS_SKILLS = "/attachments/skills"
    const val GUEST_WORKSPACE_SKILLS = "/workspace/skills"
    const val GUEST_WORKFLOW_CACHE = "/attachments/$WORKFLOW_CACHE_RELATIVE"

    /** 工作区在 guest 视角的绝对路径，即 PRoot 里 `~/$WORKSPACE_NAME`。 */
    const val GUEST_WORKSPACE = "$GUEST_HOME/$WORKSPACE_NAME"

    /**
     * 工作区尚未克隆、或 origin 无法解析为 `owner/name` 时写入 Prompt 的占位。
     * 它不是合法仓库标识，Agent 必须先执行 `git remote get-url origin`。
     */
    const val FORK_REPO_PLACEHOLDER =
        "<First run git remote get-url origin to resolve owner/name; do not run workflow_dispatch on taixu-lab/taixu>"

    /** 工作流模板里的关键锚点，用于校验落盘内容确为可用模板。 */
    private const val WORKFLOW_REQUIRED_MARKER = "TAIXU_DEV_BUILD"

    /**
     * 生成引导 Agent 执行自迭代开发的提示词。
     *
     * [forkRepo] 为已解析的 `owner/name`。空白或无法通过仓库标识校验时改用
     * [FORK_REPO_PLACEHOLDER]，避免把 `workflow_dispatch` 指到官方仓库导致 403。
     */
    fun bootstrapPrompt(guestWorkspace: String, forkRepo: String? = null): String {
        val forkLabel = promptForkLabel(forkRepo)
        return """I'm going to do custom TaiXu iteration inside TaiXu's on-phone Linux virtual sandbox.

Please guide me through the following steps:
1. Check the local development environment:
   - Confirm the current commands run inside the Linux PRoot sandbox (guest-view workspace = $guestWorkspace);
   - Confirm the dedicated workspace is ~/$WORKSPACE_NAME;
   - Prefer building the TaiXuDev APK with GitHub Actions, so there is no need to install the huge Android SDK/NDK locally on the phone.

2. Check and configure GitHub authentication:
   - Check the gh CLI and Git configuration;
   - Guide me to log in with gh auth login (device code flow) or an SSH key;
   - Do not write tokens or private keys into command history or logs.

3. Verify and clone the repository:
   - Star the official repository $OFFICIAL_REPO;
   - Fork the $DEFAULT_BRANCH branch to my GitHub account;
   - Do not write any files into $guestWorkspace before cloning (including .github and .agents);
   - If $guestWorkspace is an empty directory, clone the fork into it (git clone <fork-url> $guestWorkspace);
   - If that directory is already a git repository, do not clone again; use it directly.

4. Follow the $SKILL_NAME Skill development conventions:
   - The Skill is already placed in the real scan roots $GUEST_ATTACHMENTS_SKILLS/$SKILL_NAME and $GUEST_WORKSPACE_SKILLS/$SKILL_NAME; make changes according to those conventions;
   - $guestWorkspace/.agents/skills is not an automatic scan root. Only if you want to commit a project-level Skill into the fork, copy it after cloning is complete:
     mkdir -p $guestWorkspace/.agents/skills && cp -a $GUEST_ATTACHMENTS_SKILLS/$SKILL_NAME $guestWorkspace/.agents/skills/
   - The workflow template is cached at $GUEST_WORKFLOW_CACHE (outside the clone target). Official main already contains $WORKFLOW_RELATIVE; if the fork is missing that file or it is outdated, copy and commit it after cloning:
     mkdir -p $guestWorkspace/.github/workflows && cp $GUEST_WORKFLOW_CACHE $guestWorkspace/$WORKFLOW_RELATIVE
   - After writing or adjusting features, run unit tests to verify (./gradlew testDebugUnitTest);
   - Commit the changes and push to a feature branch of the fork repository.

5. Build a standalone TaiXuDev APK via GitHub Actions:
   - Build target repository = $forkLabel;
   - If that value is not owner/name, first run git remote get-url origin in $guestWorkspace and trigger $WORKFLOW_RELATIVE on the resolved fork;
   - Do not run workflow_dispatch on $OFFICIAL_REPO_SLUG (contributors lack permission and will get 403);
   - Monitor build progress in real time and download the APK to the phone on success;
   - Verify the package name top.wkbin.taixu.dev and app name TaiXuDev, so it coexists independently with the release version.

6. If I'm happy with the result, help me create a standard PR to $OFFICIAL_REPO."""
    }

    /** 合法 `owner/name` 原样返回；否则返回要求 Agent 读取 `git remote` 的占位符。 */
    fun promptForkLabel(forkRepo: String?): String {
        val trimmed = forkRepo?.trim().orEmpty()
        return if (TaiXuDevBuildCli.repoRejection(trimmed) == null) trimmed else FORK_REPO_PLACEHOLDER
    }

    /**
     * 初始化自定义迭代环境与工作区。
     *
     * @param assets 资产读取源（生产环境为 APK assets）
     * @param paths 运行时路径集合（来自 `RuntimePathManager`）
     * @param forkRepo 已解析的 Fork（`owner/name`）。为空时 Prompt 使用占位符，不回退官方仓库
     */
    fun bootstrap(
        assets: AssetReader,
        paths: CustomIterationPaths,
        forkRepo: String? = null,
    ): BootstrapResult {
        val workspace = File(paths.hostHomeDir, WORKSPACE_NAME)
        if (!ensureDirectory(workspace)) {
            return failure("Cannot create iteration workspace: ${workspace.absolutePath}")
        }

        val missing = mutableListOf<String>()
        return try {
            deploy(assets, ASSET_SKILL, File(paths.attachmentsDir, SKILL_RELATIVE_IN_SCAN_ROOT), missing)
            deploy(assets, ASSET_SKILL, File(paths.workspaceDir, SKILL_RELATIVE_IN_SCAN_ROOT), missing)
            deploy(assets, ASSET_WORKFLOW, File(paths.attachmentsDir, WORKFLOW_CACHE_RELATIVE), missing)

            if (missing.isNotEmpty()) {
                failure("Missing built-in assets: ${missing.joinToString(", ")}")
            } else {
                BootstrapResult(
                    success = true,
                    workspacePath = workspace.absolutePath,
                    prompt = bootstrapPrompt(GUEST_WORKSPACE, forkRepo),
                )
            }
        } catch (e: Exception) {
            failure(e.message ?: "Bootstrap failed")
        }
    }

    /**
     * 把 assets 中的 [assetPath] 写为 [target]。
     *
     * 内容一致时跳过写入（不改 mtime）；内容不同则覆盖，保证 Skill / 工作流随应用版本升级同步。
     * 模板还会校验关键锚点，防止把空壳或错误文件当成可用工作流。
     */
    private fun deploy(
        assets: AssetReader,
        assetPath: String,
        target: File,
        missing: MutableList<String>,
    ) {
        val bytes = assets.read(assetPath)
        if (bytes == null || bytes.isEmpty()) {
            missing += assetPath
            return
        }
        if (assetPath == ASSET_WORKFLOW && !String(bytes).contains(WORKFLOW_REQUIRED_MARKER)) {
            missing += "$assetPath (missing $WORKFLOW_REQUIRED_MARKER anchor)"
            return
        }
        if (target.isFile && target.length() == bytes.size.toLong()) {
            val existing = runCatching { target.readBytes() }.getOrNull()
            if (existing != null && existing.contentEquals(bytes)) return
        }
        val parent = target.parentFile
        if (parent != null && !ensureDirectory(parent)) {
            missing += "$assetPath (cannot create directory ${parent.absolutePath})"
            return
        }
        target.writeBytes(bytes)
    }

    /** 目录已存在则成功；被文件占用或不可写时失败，不把 `false` 当成成功。 */
    private fun ensureDirectory(dir: File): Boolean {
        if (dir.isDirectory) return true
        val created = try {
            dir.mkdirs()
        } catch (e: SecurityException) {
            false
        }
        return created && dir.isDirectory
    }

    private fun failure(message: String) = BootstrapResult(
        success = false,
        workspacePath = "",
        prompt = "",
        errorMessage = message,
    )

    data class BootstrapResult(
        val success: Boolean,
        val workspacePath: String,
        val prompt: String,
        val errorMessage: String? = null,
    )
}
