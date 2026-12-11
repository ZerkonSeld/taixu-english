package top.wkbin.taixu.runtime

import android.content.Context
import java.io.File
import java.nio.file.Path

internal enum class StorageCleanup { NONE, OLD_LOG, DEPENDENCY, PROJECT_CACHE, BROWSER_SCREENSHOT }

/** 一个路径归属规则：文件按最长前缀只归属一次；[group] 为分类内的二级分组（发行版 / 项目 / 应用）。 */
internal data class StorageRule(
    val root: Path,
    val category: String,
    val name: String,
    val hint: String,
    val cleanup: StorageCleanup = StorageCleanup.NONE,
    val risk: StorageRiskLevel = StorageRiskLevel.READONLY,
    val group: String = APP_GROUP,
) {
    val id: String get() = "$category:$root"

    companion object { const val APP_GROUP = "Apps" }
}

/** 分类目录：顺序即 UI 展示与配色顺序。 */
internal val STORAGE_CATEGORY_INFO: Map<String, Pair<String, String>> = linkedMapOf(
    "system" to ("Linux system" to "Distro base system, system programs and package database; reinstall or uninstall via distro management"),
    "toolchains" to ("Dev environments & runtimes" to "SDKs, language version managers and shared runtimes; check Plugin and project references before uninstalling"),
    "projects" to ("Projects & Workspace" to "Project source, build outputs and recognized project caches; source and exported files are managed by the Workspace"),
    "home" to ("Home directory" to "Independently persisted home, user config and user-installed programs"),
    "plugins" to ("Plugins & models" to "Plugin programs, private data, local Models and custom Skills; manage via the owning Plugin"),
    "conversations" to ("Sessions & attachments" to "Session database, Session-private attachments and generated files; check Session references before deleting"),
    "cache" to ("Caches & install resources" to "Dependency download caches can be cleaned as needed; install source packages, staging and rollback backups are kept separately"),
    "logs" to ("Logs & temp files" to "Runtime logs, system logs and temp directories; cleaning expired archived logs is recommended"),
    "app_data" to ("App data" to "Preferences, WebView, Runtime metadata and Android code cache"),
)

internal class StorageRuleSet(
    private val context: Context,
    private val pathManager: RuntimePathManager,
    private val storagePath: (File) -> Path,
    private val children: (File) -> List<File>,
) {
    fun build(): List<StorageRule> = buildList {
        fun rule(file: File, category: String, name: String, hint: String, cleanup: StorageCleanup = StorageCleanup.NONE,
                 risk: StorageRiskLevel = StorageRiskLevel.READONLY, group: String = StorageRule.APP_GROUP) {
            add(StorageRule(storagePath(file), category, name, hint, cleanup, risk, group))
        }
        val preserve = "Managed by the owning feature; files are not bulk-deleted directly"
        val logHint = "Only cleans .log.gz / .log.<number> archived logs older than 7 days and unmodified; current logs are kept"
        val appRoot = context.filesDir.parentFile!!
        rule(appRoot, "app_data", "App private data", "Includes preferences, WebView, backup config and other data; managed by the owning feature")
        rule(File(appRoot, "shared_prefs"), "app_data", "Preferences", "App configuration, maintained by the Settings page")
        rule(File(appRoot, "app_webview"), "app_data", "WebView data", "Cookies, local storage and web cache of the built-in browser")
        rule(File(appRoot, "no_backup"), "app_data", "Config excluded from backup", preserve)
        rule(context.filesDir, "app_data", "App config and other files", preserve)
        rule(pathManager.baseDir, "app_data", "Runtime metadata and other files", preserve)
        rule(pathManager.binDir, "app_data", "PRoot runtime components", "Native components required to run Linux, updated with the app")
        rule(context.getDatabasePath("taixu.db").parentFile!!, "conversations", "Session & app database", "Delete records via Session management; the database and WAL/SHM files are kept")
        runCatching { context.cacheDir }.getOrNull()?.let { cache ->
            rule(cache, "cache", "App import & system cache", "May contain files being imported; managed by the owning feature")
            rule(
                File(cache, "taixu-browser/screenshots"), "cache", "Built-in browser screenshot cache",
                "Only cleans page screenshots (.png) older than 7 days and unmodified; recent screenshots are kept",
                StorageCleanup.BROWSER_SCREENSHOT, StorageRiskLevel.SAFE,
            )
        }
        runCatching { context.codeCacheDir }.getOrNull()?.let { rule(it, "app_data", "App code cache", "Managed by Android") }
        rule(pathManager.cacheDir, "cache", "Download & offline install archives", "Offline install and in-progress download files are kept; they should be deleted after install management confirms completion")
        rule(File(context.filesDir, "plugins"), "cache", "Local Plugin source packages", "Reinstalls and Plugin recipes may depend on source packages; handle them in Plugin management")
        rule(pathManager.stagingRootfsDir, "cache", "Global install staging", "Data owned by install transactions; excluded from one-tap cleanup")
        rule(pathManager.tmpDir, "logs", "Runtime temp files", "May be in use by PRoot and processes; excluded from one-tap cleanup")
        rule(pathManager.logsDir, "logs", "Runtime logs", logHint, StorageCleanup.OLD_LOG, StorageRiskLevel.SAFE)
        val attachments = pathManager.attachmentsDir
        val attachmentHint = "May be the only copy; verify in Session or file management before deleting"
        rule(attachments, "conversations", "Attachments & generated files", attachmentHint, risk = StorageRiskLevel.DANGEROUS)
        rule(File(attachments, "sessions"), "conversations", "Session-private attachments", attachmentHint, risk = StorageRiskLevel.DANGEROUS)
        rule(File(attachments, "shared"), "conversations", "Shared attachments", attachmentHint, risk = StorageRiskLevel.DANGEROUS)
        rule(File(attachments, "legacy"), "conversations", "Legacy attachments", "Old attachments no longer referenced by any Session after migration; delete in file management after verifying", risk = StorageRiskLevel.DANGEROUS)
        rule(File(attachments, "skills"), "plugins", "Custom Skills", preserve)
        rule(pathManager.workspaceDir, "projects", "Other Workspace files", "Includes exported files and unrecognized projects; manage them in the Workspace")
        children(pathManager.workspaceDir).filter { it.isDirectory }.forEach { project -> projectRules(project, ::rule) }
        children(pathManager.distrosDir).filter { it.isDirectory }.forEach { distro -> distroRules(distro, preserve, logHint, ::rule) }
    }

    private fun projectRules(project: File, rule: RuleSink) {
        val group = project.name
        rule(project, "projects", "Sources & artifacts", "Source, dependencies and outputs; not auto-deleted based on build/dist/out/target names", StorageCleanup.NONE, StorageRiskLevel.READONLY, group)
        rule(File(project, ".git"), "projects", "Git repository", "Commit history and object store; manage via Git (e.g. gc)", StorageCleanup.NONE, StorageRiskLevel.READONLY, group)
        rule(File(project, "node_modules"), "projects", "node_modules dependencies", "Can be reinstalled via the package manager; managed by the Workspace", StorageCleanup.NONE, StorageRiskLevel.READONLY, group)
        // 只识别有工程标志的专用缓存，不推断自定义构建输出路径。
        val gradle = listOf("settings.gradle", "settings.gradle.kts", "build.gradle", "build.gradle.kts").any { File(project, it).isFile }
        if (gradle) rule(File(project, ".gradle"), "projects", "Gradle cache",
            "Clear the project .gradle cache; it will be regenerated on the next Build. build, dist, out, target and source are kept", StorageCleanup.PROJECT_CACHE, StorageRiskLevel.CAUTION, group)
        if (File(project, "pubspec.yaml").isFile) rule(File(project, ".dart_tool"), "projects", "Dart cache",
            "Clear .dart_tool; you will need to run pub get and Build again", StorageCleanup.PROJECT_CACHE, StorageRiskLevel.CAUTION, group)
    }

    private fun distroRules(distro: File, preserve: String, logHint: String, rule: RuleSink) {
        val id = distro.name
        val rfs = pathManager.rootfsDir(id)
        val home = pathManager.homeDir(id)
        val taixu = pathManager.taixuRootDir(id)
        val none = StorageCleanup.NONE
        val ro = StorageRiskLevel.READONLY
        fun keep(file: File, category: String, name: String, hint: String = preserve) = rule(file, category, name, hint, none, ro, id)
        keep(distro, "system", "System & other environment files", "Includes the Linux system and self-installed software; size changes with use")
        keep(File(rfs, "usr"), "system", "System programs /usr", "System commands, libraries and apt-installed software; uninstall via the package manager")
        keep(File(rfs, "usr/share/doc"), "system", "Software docs /usr/share/doc", "Documentation installed with packages; maintained by the package manager")
        keep(File(rfs, "usr/share/man"), "system", "Man pages /usr/share/man", "man pages; maintained by the package manager")
        keep(File(rfs, "usr/share/locale"), "system", "Locale resources /usr/share/locale", "UI translation files; maintained by the package manager")
        keep(File(rfs, "etc"), "system", "System config /etc", "System and service configuration; do not delete directly")
        keep(File(rfs, "var/lib"), "system", "Package database /var/lib", "dpkg/apt state data; deleting it breaks package management")
        keep(pathManager.metadataDir(id), "system", "Distro metadata", "Install markers and size snapshots, maintained by distro management")
        keep(File(rfs, "root"), "system", "Original /root in image", "This directory is shadowed by a separate home mount; the image's original data is kept")
        keep(home, "home", "Home directory /root", "Separate persistent home mount; contains personal files, configs and unrecognized dependencies")
        keep(File(home, ".config"), "home", "User config ~/.config", "User-level configuration of programs")
        keep(File(home, ".local"), "home", "User programs & data ~/.local", "User-level installs such as pip --user, pipx")
        keep(File(home, ".cache"), "cache", "Other user caches ~/.cache", "Caches managed by each program; clean them with the corresponding program when needed")
        keep(File(rfs, "home"), "home", "Other user directories")
        rule(pathManager.rootfsPreviousDir(id), "cache", "Upgrade rollback backup", "Deleting it loses rollback ability; confirmed and handled by the upgrade transaction", none, StorageRiskLevel.DANGEROUS, id)
        keep(pathManager.stagingRootfsDir(id), "cache", "Install staging", "May be installing or waiting for recovery; excluded from one-tap cleanup")
        keep(File(taixu, "imports"), "cache", "Plugin install resources", "May be used by recipes or install transactions; excluded from one-tap cleanup")
        keep(File(taixu, "flutter-cache-arm64"), "cache", "Flutter install resources", "Handled after install management confirms completion")
        keep(File(rfs, "var/lib/apt/lists"), "cache", "APT source indexes", "Indexes downloaded by apt update; maintained by apt")
        keep(File(rfs, "tmp"), "logs", "Temp files /tmp", "Process runtime data; excluded from one-tap cleanup")
        keep(File(rfs, "var/tmp"), "logs", "Persistent temp files /var/tmp", "May need to persist across reboots; excluded from one-tap cleanup")
        rule(File(rfs, "var/log"), "logs", "System logs /var/log", logHint, StorageCleanup.OLD_LOG, StorageRiskLevel.SAFE, id)
        listOf(pathManager.taixuToolsDir(id), pathManager.taixuDataDir(id)).forEach { dir ->
            val isData = dir.name == "data"
            keep(dir, "plugins", if (isData) "Plugin data (other)" else "Plugin programs (other)")
            children(dir).forEach { plugin ->
                keep(plugin, "plugins", "${plugin.name} · ${if (isData) "Data & Models" else "Program"}", "Uninstall or reset via the Plugin feature to keep references and the registry consistent")
            }
        }
        listOf(File(taixu, "toolchains"), pathManager.taixuRuntimesDir(id), File(taixu, "compat"), File(rfs, "opt")).forEach { dir ->
            children(dir).filter { it.name != "taixu" }.forEach { sdk ->
                keep(sdk, "toolchains", sdk.name, "Dev kit or shared Runtime; check Plugin and project references before uninstalling")
            }
        }
        listOf(".rustup", ".nvm", ".sdkman", ".pyenv", ".pub-cache", ".cargo", "go", ".m2", ".bun", ".deno").forEach {
            keep(File(home, it), "toolchains", "~/$it", "User-installed language environments or dependencies, managed by the corresponding Tool")
        }
        keep(File(home, ".gradle/wrapper/dists"), "toolchains", "Gradle Wrapper distributions", "Contains extracted runtime components and install markers; managed per full version, old files inside cannot be deleted individually")
        keep(File(home, ".gradle/caches"), "cache", "Gradle transforms & other caches", "Some caches contain integrity metadata and are managed by Gradle; downloaded dependencies are listed separately")
        keep(File(home, ".cache/yarn"), "cache", "Yarn cache", "May contain extracted packages and integrity markers; manage via Yarn")
        val dependencyHint = "Only deletes cache files unmodified for over 7 days; they must be re-downloaded online and offline builds may be affected. Stop the Terminal, Builds and services first"
        // 仅归档/下载缓存；不清理 pub 全局激活、npm npx 环境、Go 解压源码或 pnpm store。
        listOf(
            File(home, ".gradle/caches/modules-2/files-2.1") to "Gradle downloaded dependencies",
            File(home, ".cache/pip") to "Pip download cache",
            File(home, ".npm/_cacache") to "NPM download cache",
            File(home, ".cargo/registry/cache") to "Cargo download archives",
            File(home, "go/pkg/mod/cache/download") to "Go download cache",
            File(rfs, "var/cache/apt/archives") to "APT downloaded packages",
        ).forEach { (dir, name) ->
            rule(dir, "cache", name, dependencyHint, StorageCleanup.DEPENDENCY, StorageRiskLevel.CAUTION, id)
        }
    }
}

private typealias RuleSink = (File, String, String, String, StorageCleanup, StorageRiskLevel, String) -> Unit
