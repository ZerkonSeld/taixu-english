package top.wkbin.taixu.core.tools

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.wkbin.taixu.core.common.text.safeTakeLast
import top.wkbin.taixu.core.database.InstallLogEntity
import top.wkbin.taixu.core.model.BuiltinPluginBundles
import top.wkbin.taixu.runtime.BackgroundTaskRegistry
import top.wkbin.taixu.runtime.LinuxRuntime
import top.wkbin.taixu.runtime.environment.LocalBackendAccess
import top.wkbin.taixu.runtime.scripts.RuntimeAssetSynchronizer
import top.wkbin.taixu.runtime.shell.ShellCommand
import top.wkbin.taixu.runtime.tools.InstallEvent

/**
 * 开发套件子组件的装配、重新安装和卸载。
 * 与单个插件安装共用同一把锁，避免 apt/dpkg 同时跑两套事务。
 */
internal class BundleComponentBatch(
    private val linuxRuntime: LinuxRuntime,
    private val backgroundTaskRegistry: BackgroundTaskRegistry,
    private val notificationNotifier: ToolNotificationNotifier,
    private val installLogRepository: InstallLogRepository,
    private val assetSynchronizer: RuntimeAssetSynchronizer,
    private val flutterSdkDownloader: FlutterSdkDownloader,
    private val installMutex: Mutex,
    private val isBatchInstalling: MutableStateFlow<Boolean>,
    private val bundleInstallState: MutableStateFlow<String?>,
    private val bundleInstallLog: MutableStateFlow<List<String>>,
    private val scope: CoroutineScope,
    private val currentDistroId: () -> String,
    private val probeInstalledComponents: suspend () -> Set<String>,
    private val localAccess: LocalBackendAccess? = null,
) {
    fun install(componentIds: Set<String>, reinstall: Boolean): Flow<InstallEvent> = runPipeline(
        componentIds = componentIds,
        title = if (reinstall) "Dev kit reinstall" else "Dev kit setup",
        syncAssets = true,
        prepareMessage = { names ->
            if (reinstall) "Preparing to reinstall [$names]..." else "Preparing batch setup pipeline for [$names]..."
        },
        steps = {
            BuiltinPluginBundles.buildBatchInstallScript(componentIds, reinstall = reinstall)
        },
        verify = { installed ->
            val missing = componentIds - installed
            if (missing.isNotEmpty()) error("Dev kit installation incomplete, missing components: ${missing.joinToString()}")
        },
        successMessage = "is ready",
        failurePrefix = "Install failed",
    )

    fun uninstall(componentIds: Set<String>): Flow<InstallEvent> = runPipeline(
        componentIds = componentIds,
        title = "Dev kit uninstall",
        syncAssets = false,
        prepareMessage = { names -> "Preparing to uninstall [$names]..." },
        steps = {
            val installed = probeInstalledComponents()
            val blockers = componentIds.flatMap { id ->
                BuiltinPluginBundles.blockingDependents(id, installed, alsoRemoving = componentIds)
            }.distinctBy { it.id }
            if (blockers.isNotEmpty()) {
                error("Please uninstall dependent components first: ${blockers.joinToString(", ") { it.name }}")
            }
            BuiltinPluginBundles.buildBatchUninstallScript(componentIds, installed - componentIds)
        },
        verify = { installed ->
            val stillThere = componentIds.intersect(installed)
            if (stillThere.isNotEmpty()) error("Component uninstall incomplete, still detected: ${stillThere.joinToString()}")
        },
        successMessage = "uninstalled",
        failurePrefix = "Uninstall failed",
    )

    fun startInstall(componentIds: Set<String>, reinstall: Boolean, onCompleted: (() -> Unit)?): Job =
        start("install", onCompleted) { install(componentIds, reinstall) }

    fun startUninstall(componentIds: Set<String>, onCompleted: (() -> Unit)?): Job =
        start("uninstall", onCompleted) { uninstall(componentIds) }

    private fun start(action: String, onCompleted: (() -> Unit)?, pipeline: () -> Flow<InstallEvent>): Job =
        scope.launch {
            try {
                pipeline().collect {}
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ToolManager", "Background batch $action components failed: ${error.message}", error)
            } finally {
                onCompleted?.invoke()
            }
        }

    private fun runPipeline(
        componentIds: Set<String>,
        title: String,
        syncAssets: Boolean,
        prepareMessage: (String) -> String,
        steps: suspend () -> List<String>,
        verify: (Set<String>) -> Unit,
        successMessage: String,
        failurePrefix: String,
    ): Flow<InstallEvent> = flow {
        localAccess?.requireLocal()
        if (componentIds.isEmpty()) {
            emit(InstallEvent.Completed("components", "1.0.0"))
            return@flow
        }
        val known = BuiltinPluginBundles.bundles.flatMap { it.components }.map { it.id }.toSet()
        val unknown = componentIds - known
        if (unknown.isNotEmpty()) error("Unknown components: ${unknown.joinToString()}")
        val distroId = currentDistroId()
        val compNames = BuiltinPluginBundles.bundles.flatMap { it.components }
            .filter { it.id in componentIds }
            .joinToString(", ") { it.name }
        installMutex.withLock {
            isBatchInstalling.value = true
            backgroundTaskRegistry.start(TASK_ID)
            bundleInstallLog.value = emptyList()
            runCatching { installLogRepository.deleteForTool(distroId, LOG_TOOL_ID) }
            emit(InstallEvent.Started("components"))
            if (syncAssets) runCatching { assetSynchronizer.syncAssetsToDistro(distroId) }
            val planned = steps()
            val initialMsg = prepareMessage(compNames)
            bundleInstallState.value = initialMsg
            appendLog(initialMsg)
            notificationNotifier.showProgress(NOTIFICATION_ID, title, initialMsg, 0.05f)
            emit(InstallEvent.Progress("components", initialMsg, 0.05f))
            try {
                executeSteps(planned, compNames, title, distroId)
                bundleInstallState.value = "Verifying installed component state..."
                appendLog("Verifying installed component state...")
                notificationNotifier.showProgress(NOTIFICATION_ID, title, "Verifying state...", 0.95f)
                emit(InstallEvent.Progress("components", "Verifying installed component state...", 0.95f))
                verify(probeInstalledComponents())
                notificationNotifier.showSuccess(NOTIFICATION_ID, title, successMessage)
                emit(InstallEvent.Completed("components", "1.0.0"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = error.message ?: "Setup error"
                appendLog("$failurePrefix: $message")
                notificationNotifier.showFailed(NOTIFICATION_ID, title, message)
                emit(InstallEvent.Failed("components", message))
                throw error
            } finally {
                isBatchInstalling.value = false
                backgroundTaskRegistry.finish(TASK_ID)
                bundleInstallState.value = null
            }
        }
    }

    private suspend fun FlowCollector<InstallEvent>.executeSteps(
        steps: List<String>,
        compNames: String,
        title: String,
        distroId: String,
    ) {
        steps.forEachIndexed { index, step ->
            val progress = 0.1f + 0.8f * (index.toFloat() / steps.size.toFloat())
            val shortDesc = describe(step, index, compNames)
            val stepTimeoutMs = when {
                "/opt/taixu/scripts/" in step ||
                    "setup_android_core.sh" in step || "setup_flutter.sh" in step -> HEAVY_SETUP_STEP_TIMEOUT_MS
                else -> DEFAULT_STEP_TIMEOUT_MS
            }
            val stepLabel = "[Step ${index + 1}/${steps.size}] $shortDesc"
            bundleInstallState.value = stepLabel
            appendLog(stepLabel)
            notificationNotifier.showProgress(NOTIFICATION_ID, title, stepLabel, progress)
            emit(InstallEvent.Progress("components", stepLabel, progress))
            val flutterArchive = if ("setup_flutter.sh" in step) prepareFlutterArchive(distroId) else null
            val result = linuxRuntime.execute(
                ShellCommand(
                    commandLine = step,
                    workingDirectory = "/root",
                    environment = flutterArchive?.let { mapOf("TAIXU_FLUTTER_ARCHIVE" to it.guestPath) }.orEmpty(),
                    timeoutMs = stepTimeoutMs,
                ),
                distroId = distroId,
            )
            result.stdout.trim().takeIf { it.isNotBlank() }?.let { appendLog(it.safeTakeLast(4000)) }
            result.stderr.trim().takeIf { it.isNotBlank() }?.let { appendLog(it.safeTakeLast(4000)) }
            if (!result.isSuccess) {
                error("Step failed: ${result.stderr.ifBlank { result.stdout }.safeTakeLast(800)}")
            }
        }
    }

    private suspend fun prepareFlutterArchive(distroId: String): FlutterSdkArchive {
        appendLog("==> [TaiXu] Fetching Flutter SDK with the in-app resumable downloader (not calling curl inside PRoot)...")
        var lastFlutterLogAt = 0L
        var lastFlutterLoggedBytes = -1L
        return flutterSdkDownloader.prepare(distroId) { downloaded, total ->
            val totalText = total?.takeIf { it > 0 }?.let { " / ${it / (1024 * 1024)} MB" }.orEmpty()
            val downloadedMb = downloaded / (1024 * 1024)
            val now = System.currentTimeMillis()
            val completed = total != null && total > 0L && downloaded >= total
            val shouldLog = downloaded == 0L || completed ||
                (downloaded > lastFlutterLoggedBytes && now - lastFlutterLogAt >= FLUTTER_DOWNLOAD_LOG_INTERVAL_MS)
            if (shouldLog) {
                appendLog("[TaiXu] Flutter SDK in-app download: $downloadedMb MB$totalText")
                lastFlutterLoggedBytes = downloaded
                lastFlutterLogAt = now
            }
        }
    }

    private fun describe(step: String, index: Int, compNames: String): String = when {
        index == 0 -> "Creating dpkg config directory..."
        index == 1 -> "Writing PRoot dpkg safety policy..."
        index == 2 -> "Cleaning up leftover dpkg/apt locks and temp files..."
        "dpkg --remove" in step -> "Cleaning up optional package transactions that can't complete..."
        "dpkg --configure" in step -> "Recovering unfinished dpkg transactions..."
        "npm uninstall" in step -> "Removing global commands for [$compNames]..."
        "setup_mcp_catalog" in step -> "Installing MCP capabilities for [$compNames] from mirror and verifying release digests..."
        step.startsWith("rm -rf --") || step.startsWith("rm -f --") -> "Removing program files for [$compNames]..."
        "apt-get" in step && " update " in step -> "Syncing package sources and downloading all dependency packages..."
        "apt-get" in step && " remove " in step -> "Uninstalling packages exclusive to [$compNames]..."
        "apt-get" in step && "--reinstall" in step -> "Reinstalling packages for [$compNames]..."
        "apt-get" in step -> "Installing system dependencies required by [$compNames]..."
        "gradle" in step -> "Deploying and linking Gradle 8.14.2 automated Build environment..."
        "setup_android_core" in step -> "Deploying Android SDK platform packages and Gradle Build environment (China mirror acceleration)..."
        "termux_ndk" in step -> "Downloading, verifying and atomically assembling Linux AArch64 NDK..."
        "jadx" in step -> "Deploying JADX-CLI source decompiler toolkit..."
        "android" in step -> "Configuring official Android SDK toolchain..."
        "flutter" in step -> "Fetching and configuring Flutter SDK cross-platform environment..."
        else -> "Running environment preparation step..."
    }

    private fun appendLog(message: String) {
        val incoming = message.trim().lineSequence().filter { it.isNotBlank() }.toList()
        if (incoming.isEmpty()) return
        val retained = (bundleInstallLog.value + incoming).toMutableList()
        var totalChars = retained.sumOf { it.length + 1 }
        while (totalChars > MAX_LOG_CHARS && retained.size > 1) {
            totalChars -= retained.removeAt(0).length + 1
        }
        bundleInstallLog.value = retained.map { line ->
            if (line.length <= MAX_LINE_CHARS) line else line.takeLast(MAX_LINE_CHARS)
        }
        scope.launch {
            runCatching {
                incoming.forEach { line ->
                    installLogRepository.insert(
                        InstallLogEntity(
                            distroId = currentDistroId(),
                            toolId = LOG_TOOL_ID,
                            event = "bundle",
                            message = if (line.length <= MAX_LINE_CHARS) line else line.takeLast(MAX_LINE_CHARS),
                        ),
                    )
                }
            }
        }
    }

    companion object {
        const val LOG_TOOL_ID = "components"
        const val MAX_LOG_LINES = 2048
        private const val TASK_ID = "dev-bundle-install"
        private const val NOTIFICATION_ID = "dev_bundle_install"
        private const val DEFAULT_STEP_TIMEOUT_MS = 10 * 60_000L
        private const val HEAVY_SETUP_STEP_TIMEOUT_MS = 45 * 60_000L
        private const val FLUTTER_DOWNLOAD_LOG_INTERVAL_MS = 2_000L
        private const val MAX_LOG_CHARS = 120 * 1024
        private const val MAX_LINE_CHARS = 8 * 1024
    }
}
