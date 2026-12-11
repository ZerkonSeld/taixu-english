package top.wkbin.taixu.runtime.doctor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import top.wkbin.taixu.core.model.BuiltinPluginBundles
import top.wkbin.taixu.core.model.DoctorCategory
import top.wkbin.taixu.core.model.DoctorItem
import top.wkbin.taixu.core.model.DoctorReport
import top.wkbin.taixu.core.model.DoctorStatus
import top.wkbin.taixu.core.model.RuntimeState
import top.wkbin.taixu.runtime.LinuxRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class EnvironmentDoctor(
    private val context: Context? = null,
    private val linuxRuntime: LinuxRuntime,
) {
    suspend fun check(): DoctorReport = withContext(Dispatchers.IO) {
        // 宿主侧权限检查：不依赖沙箱状态，两种路径都要展示
        val allFilesAccessItem = checkAllFilesAccess()

        val state = linuxRuntime.state.value
        if (state !is RuntimeState.Ready) {
            val unreadyItem = DoctorItem(
                id = "sandbox_unready",
                category = DoctorCategory.SANDBOX,
                title = "PRoot Sandbox status",
                status = DoctorStatus.ERROR,
                summary = if (state is RuntimeState.Error) "Sandbox error: ${state.throwable.message}" else "Sandbox not initialized",
                detail = "Please initialize and start the Linux Sandbox environment from the dashboard first",
                fixable = false,
            )
            return@withContext DoctorReport(
                items = listOf(unreadyItem, allFilesAccessItem),
                timestamp = System.currentTimeMillis(),
                overallStatus = DoctorStatus.ERROR,
                healthyCount = itemsHealthy(listOf(unreadyItem, allFilesAccessItem)),
                warningCount = itemsWarning(listOf(unreadyItem, allFilesAccessItem)),
                errorCount = 1,
            )
        }

        val items = mutableListOf<DoctorItem>()

        // 1. 沙箱与存储检查
        items.add(checkSandboxStorage())
        items.add(allFilesAccessItem)

        // 2. DNS 与网络连通性检查
        items.add(checkDnsAndNetwork())

        // 3. CA 根证书检查
        items.add(checkCaCertificates())

        // 4. APT 软件源与镜像加速检查
        items.add(checkAptMirrors())

        // 5. 基础开发工具链检查 (git/curl/tar/xz)
        items.add(checkBaseDevTools())

        // 6. Node.js 运行时检查
        items.add(checkNodeRuntime())

        // 7. Android 开发环境检查（可选插件，未安装时引导获取离线/在线插件包）
        items.add(checkAndroidEnvironment())

        val healthyCount = items.count { it.status == DoctorStatus.HEALTHY }
        val warningCount = items.count { it.status == DoctorStatus.WARNING }
        val errorCount = items.count { it.status == DoctorStatus.ERROR }
        val unknownCount = items.count { it.status == DoctorStatus.UNKNOWN }

        val overallStatus = when {
            errorCount > 0 -> DoctorStatus.ERROR
            warningCount > 0 -> DoctorStatus.WARNING
            unknownCount > 0 -> DoctorStatus.UNKNOWN
            else -> DoctorStatus.HEALTHY
        }

        DoctorReport(
            items = items,
            timestamp = System.currentTimeMillis(),
            overallStatus = overallStatus,
            healthyCount = healthyCount,
            warningCount = warningCount,
            errorCount = errorCount,
            unknownCount = unknownCount,
        )
    }

    /**
     * 探测不可达时的灰牌条目，探测可达时返回 null。
     *
     * 区分两种真实原因：命令超时（[timedOutPhrase] + 沙箱正忙说明）与执行异常
     * （门禁拒绝、沙箱未就绪、进程启动失败等，直接透出异常原文）——
     * 不再把异常一律写成「探针超时」。
     */
    private fun ProbeOutcome.unreachableItem(
        id: String,
        category: DoctorCategory,
        title: String,
        timedOutPhrase: String,
    ): DoctorItem? {
        val missed = this as? ProbeOutcome.Unreachable ?: return null
        val detail = if (missed.timedOut) {
            "$timedOutPhrase, the Sandbox may be busy (e.g. running a build/install Task); run the health check again later to confirm"
        } else {
            "Sandbox probe could not run: ${missed.reason}; run the health check again later to confirm"
        }
        return unknownItem(id = id, category = category, title = title, detail = detail)
    }

    /** 「沙箱正忙，暂时无法确认」灰牌条目：不计入待修复项。 */
    private fun unknownItem(
        id: String,
        category: DoctorCategory,
        title: String,
        detail: String? = null,
    ) = DoctorItem(
        id = id,
        category = category,
        title = title,
        status = DoctorStatus.UNKNOWN,
        summary = "Sandbox busy, cannot confirm right now",
        detail = detail ?: "The Sandbox is handling another Task and the probe timed out; run the health check again later to recover",
        fixable = false,
    )

    private fun checkAllFilesAccess(): DoctorItem {
        val granted = if (context == null) {
            true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
        return if (granted) {
            DoctorItem(
                id = "host_all_files_access",
                category = DoctorCategory.SANDBOX,
                title = "All files access permission",
                status = DoctorStatus.HEALTHY,
                summary = "\"All files access\" granted; the file browser can fully access shared storage",
            )
        } else {
            DoctorItem(
                id = "host_all_files_access",
                category = DoctorCategory.SANDBOX,
                title = "All files access permission",
                status = DoctorStatus.WARNING,
                summary = "\"All files access\" permission not granted",
                detail = "Android filters other apps' files in shared storage, so the file browser's /sdcard entry may show only folders without files. Tap \"Grant\" on the right to open system settings and enable it now.",
                fixable = true,
            )
        }
    }

    private fun itemsHealthy(items: List<DoctorItem>): Int = items.count { it.status == DoctorStatus.HEALTHY }

    private fun itemsWarning(items: List<DoctorItem>): Int = items.count { it.status == DoctorStatus.WARNING }

    private suspend fun checkSandboxStorage(): DoctorItem {
        val outcome = linuxRuntime.probeSandbox(
            commandLine = "mkdir -p /workspace /tmp && touch /workspace/.doctor_probe && rm -f /workspace/.doctor_probe",
            timeoutMs = 5000L,
        )
        outcome.unreachableItem("sandbox_storage", DoctorCategory.SANDBOX, "PRoot Sandbox & Workspace", "Read/write probe timed out")?.let { return it }
        val res = outcome.requireExecuted()

        return when {
            res.isSuccess -> DoctorItem(
                id = "sandbox_storage",
                category = DoctorCategory.SANDBOX,
                title = "PRoot Sandbox & Workspace",
                status = DoctorStatus.HEALTHY,
                summary = "Sandbox environment OK, /workspace and /tmp read/write ready",
            )
            else -> DoctorItem(
                id = "sandbox_storage",
                category = DoctorCategory.SANDBOX,
                title = "PRoot Sandbox & Workspace",
                status = DoctorStatus.ERROR,
                summary = "Workspace read/write or permission test failed",
                detail = res.stderr.ifBlank { res.stdout }.ifBlank { "Probe command failed" },
            )
        }
    }

    private suspend fun checkDnsAndNetwork(): DoctorItem {
        val resolvOutcome = linuxRuntime.probeSandbox("cat /etc/resolv.conf 2>/dev/null", timeoutMs = 3000L)

        // 探测不可达（超时/执行异常）：不确定是否真的缺 DNS，如实给灰牌
        resolvOutcome.unreachableItem("network_dns", DoctorCategory.NETWORK_SSL, "DNS resolution", "DNS probe timed out")?.let { return it }
        val resolvCheck = resolvOutcome.requireExecuted()

        val resolvContent = resolvCheck.stdout
        val hasNameserver = resolvContent.contains("nameserver", ignoreCase = true)

        if (!hasNameserver) {
            return DoctorItem(
                id = "network_dns",
                category = DoctorCategory.NETWORK_SSL,
                title = "DNS resolution",
                status = DoctorStatus.WARNING,
                summary = "No valid DNS server configured",
                detail = "/etc/resolv.conf is empty or missing, which may prevent resolving software download domains",
            )
        }

        return DoctorItem(
            id = "network_dns",
            category = DoctorCategory.NETWORK_SSL,
            title = "DNS resolution",
            status = DoctorStatus.HEALTHY,
            summary = "DNS configuration OK",
            detail = resolvContent.lineSequence().filter { it.startsWith("nameserver") }.take(2).joinToString(", "),
        )
    }

    private suspend fun checkCaCertificates(): DoctorItem {
        val certOutcome = linuxRuntime.probeSandbox(
            commandLine = "test -f /etc/ssl/certs/ca-certificates.crt || test -d /etc/ssl/certs",
            timeoutMs = 3000L,
        )
        // 探测不可达：不把「没探测到」当成「证书缺失」
        certOutcome.unreachableItem("ca_certificates", DoctorCategory.NETWORK_SSL, "SSL root certificates (CA)", "SSL root certificate probe timed out")?.let { return it }
        val certCheck = certOutcome.requireExecuted()

        return when {
            certCheck.isSuccess -> DoctorItem(
                id = "ca_certificates",
                category = DoctorCategory.NETWORK_SSL,
                title = "SSL root certificates (CA)",
                status = DoctorStatus.HEALTHY,
                summary = "CA root certificates ready, HTTPS dependency downloads supported",
            )
            else -> DoctorItem(
                id = "ca_certificates",
                category = DoctorCategory.NETWORK_SSL,
                title = "SSL root certificates (CA)",
                status = DoctorStatus.WARNING,
                summary = "System is missing CA root certificates",
                detail = "SSL verification errors may occur when downloading HTTPS resources or running Git Clone",
            )
        }
    }

    private suspend fun checkAptMirrors(): DoctorItem {
        val sourcesOutcome = linuxRuntime.probeSandbox(
            commandLine = "cat /etc/apt/sources.list /etc/apt/sources.list.d/*.sources /etc/apt/sources.list.d/*.list 2>/dev/null || true",
            timeoutMs = 4000L,
        )
        // 探测不可达：不能因超时或执行异常误报「官方默认源」（沙箱正忙时 cat 拿不到输出）
        sourcesOutcome.unreachableItem("apt_mirrors", DoctorCategory.PACKAGE_MANAGER, "APT package sources", "APT source probe timed out")?.let { return it }
        val sourcesCheck = sourcesOutcome.requireExecuted()

        val content = sourcesCheck.stdout
        // 命令带 || true，stdout 为空说明源配置整体不可读（而非官方源）——无法判定，如实灰牌
        if (content.isBlank()) {
            return unknownItem(
                id = "apt_mirrors",
                category = DoctorCategory.PACKAGE_MANAGER,
                title = "APT package sources",
                detail = "No APT source configuration could be read, so mirror status cannot be determined; the Sandbox is busy or the source list is abnormal, run the health check again later to confirm",
            )
        }

        val hasInvalidUbuntuMirror = (content.contains("/ubuntu ") || content.contains("/ubuntu/")) &&
            !content.contains("ubuntu-ports")

        if (hasInvalidUbuntuMirror) {
            return DoctorItem(
                id = "apt_mirrors",
                category = DoctorCategory.PACKAGE_MANAGER,
                title = "APT package sources",
                status = DoctorStatus.WARNING,
                summary = "APT source misconfigured (Ubuntu ARM64 must use ubuntu-ports sources)",
                detail = "Detected x86 mirror paths on ARM64, which cause package 404 errors. Tap one-click fix to correct automatically.",
            )
        }

        val hasDomesticMirror = content.contains("tsinghua.edu.cn", ignoreCase = true) ||
            content.contains("aliyun.com", ignoreCase = true) ||
            content.contains("ustc.edu.cn", ignoreCase = true) ||
            content.contains("tencent.com", ignoreCase = true) ||
            content.contains("163.com", ignoreCase = true)

        return if (hasDomesticMirror) {
            DoctorItem(
                id = "apt_mirrors",
                category = DoctorCategory.PACKAGE_MANAGER,
                title = "APT package sources",
                status = DoctorStatus.HEALTHY,
                summary = "China mirror acceleration configured (Tsinghua/Aliyun/USTC)",
            )
        } else {
            DoctorItem(
                id = "apt_mirrors",
                category = DoctorCategory.PACKAGE_MANAGER,
                title = "APT package sources",
                status = DoctorStatus.WARNING,
                summary = "Currently using official default sources; installs from China may be slow or time out",
                detail = "Recommended: switch to China mirrors in one click for fast, stable dependency downloads",
            )
        }
    }

    private suspend fun checkBaseDevTools(): DoctorItem {
        val toolsOutcome = linuxRuntime.probeSandbox(
            commandLine = "for t in curl git tar xz file; do which \$t >/dev/null 2>&1 || echo \$t; done",
            timeoutMs = 4000L,
        )
        // 探测不可达：不把「没探测到」当成「工具缺失」
        toolsOutcome.unreachableItem("base_devtools", DoctorCategory.DEV_RUNTIMES, "Core base toolchain", "Base tools probe timed out")?.let { return it }
        val toolsCheck = toolsOutcome.requireExecuted()

        val missingTools = toolsCheck.stdout.lines().map { it.trim() }.filter { it.isNotBlank() }

        return if (missingTools.isEmpty()) {
            DoctorItem(
                id = "base_devtools",
                category = DoctorCategory.DEV_RUNTIMES,
                title = "Core base toolchain",
                status = DoctorStatus.HEALTHY,
                summary = "Common tools such as Git, Curl, Tar, XZ and File are ready",
            )
        } else {
            DoctorItem(
                id = "base_devtools",
                category = DoctorCategory.DEV_RUNTIMES,
                title = "Core base toolchain",
                status = DoctorStatus.WARNING,
                summary = "Missing common base tools: ${missingTools.joinToString(", ")}",
                detail = "Some install scripts or Plugins rely on these tools for extraction and code fetching",
            )
        }
    }

    /**
     * 复用插件中心 android-core 组件的同一探针命令，保证体检与插件安装的状态判定口径一致。
     */
    private suspend fun checkAndroidEnvironment(): DoctorItem {
        val checkCommand = BuiltinPluginBundles.bundles
            .firstOrNull { it.id == "android-suite" }
            ?.components?.firstOrNull { it.id == "android-core" }
            ?.checkCommand

        val notInstalledItem = DoctorItem(
            id = "android_environment",
            category = DoctorCategory.DEV_RUNTIMES,
            title = "Android dev environment",
            status = DoctorStatus.WARNING,
            summary = "Android / Flutter / decompilation environment not installed",
            detail = "Join the official QQ group to download the full offline Plugin package (integrating Android, Flutter and decompilation environments, no online install needed), or install online from the Plugin Center.",
            fixable = false,
        )

        // Bundle 数据未定义探针命令：按未安装引导（与历史行为一致）
        if (checkCommand.isNullOrBlank()) return notInstalledItem

        val androidOutcome = linuxRuntime.probeSandbox(commandLine = checkCommand, timeoutMs = 8000L)
        // 探测不可达：灰牌，不误报「未安装」
        androidOutcome
            .unreachableItem("android_environment", DoctorCategory.DEV_RUNTIMES, "Android dev environment", "Android environment probe timed out")
            ?.let { return it }
        if (!androidOutcome.requireExecuted().isSuccess) return notInstalledItem

        return DoctorItem(
            id = "android_environment",
            category = DoctorCategory.DEV_RUNTIMES,
            title = "Android dev environment",
            status = DoctorStatus.HEALTHY,
            summary = "JDK 17 / Android SDK / Gradle / NDK ready; can build and decompile APKs",
        )
    }

    private suspend fun checkNodeRuntime(): DoctorItem {
        val nodeOutcome = linuxRuntime.probeSandbox(
            commandLine = "node --version 2>/dev/null || /opt/taixu/bin/node --version 2>/dev/null || /usr/bin/node --version 2>/dev/null",
            timeoutMs = 4000L,
        )
        // 探测不可达：不把「没探测到」当成「Node 未安装」
        nodeOutcome.unreachableItem("node_runtime", DoctorCategory.DEV_RUNTIMES, "Node.js Runtime", "Node.js probe timed out")?.let { return it }
        val nodeCheck = nodeOutcome.requireExecuted()

        val rawVersion = nodeCheck.stdout.trim()
        if (rawVersion.isBlank()) {
            return DoctorItem(
                id = "node_runtime",
                category = DoctorCategory.DEV_RUNTIMES,
                title = "Node.js Runtime",
                status = DoctorStatus.WARNING,
                summary = "Node.js Runtime not detected",
                detail = "AI Agent tools such as OpenClaw and Claude Code depend heavily on Node.js (>= v20 recommended)",
            )
        }

        val majorVersion = Regex("v?(\\d+)").find(rawVersion)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return if (majorVersion >= 20) {
            DoctorItem(
                id = "node_runtime",
                category = DoctorCategory.DEV_RUNTIMES,
                title = "Node.js Runtime",
                status = DoctorStatus.HEALTHY,
                summary = "Node.js $rawVersion (meets mainstream AI tool requirements)",
            )
        } else {
            DoctorItem(
                id = "node_runtime",
                category = DoctorCategory.DEV_RUNTIMES,
                title = "Node.js Runtime",
                status = DoctorStatus.WARNING,
                summary = "Node.js $rawVersion is outdated (>= v20 recommended)",
                detail = "Newer AI tools may need more recent JavaScript/V8 engine features",
            )
        }
    }
}
