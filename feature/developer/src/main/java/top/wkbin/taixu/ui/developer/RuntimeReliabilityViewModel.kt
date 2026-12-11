package top.wkbin.taixu.ui.developer

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.core.datastore.RuntimePreferences
import top.wkbin.taixu.runtime.RuntimePathManager
import top.wkbin.taixu.runtime.RuntimeSafeModeTracker
import top.wkbin.taixu.runtime.SafeModeState
import top.wkbin.taixu.runtime.proot.ProotL2sMigrator
import top.wkbin.taixu.runtime.recovery.DistroLkgSnapshot
import top.wkbin.taixu.runtime.recovery.RuntimeLkgSnapshotStore
import top.wkbin.taixu.runtime.recovery.RuntimeRecoveryCoordinator
import top.wkbin.taixu.runtime.recovery.RuntimeRecoveryReport
import top.wkbin.taixu.runtime.rootfs.RootfsSnapshotArchive
import top.wkbin.taixu.runtime.rootfs.SnapshotFileInfo

@Immutable
data class RuntimeReliabilityUiState(
    val selectedDistro: String = "ubuntu",
    val installedDistros: List<String> = emptyList(),
    val report: RuntimeRecoveryReport? = null,
    val lkgSnapshot: DistroLkgSnapshot? = null,
    val snapshots: List<SnapshotFileInfo> = emptyList(),
    val busy: Boolean = false,
    val statusMessage: String? = null,
    val statusIsError: Boolean = false,
)

/**
 * 开发者页「运行时可靠性与容器快照控制台」ViewModel，透出 PRoot 自愈、LKG 基线、
 * `.l2s` 物化与 RootFS 快照导出/恢复/克隆运维能力。
 */
class RuntimeReliabilityViewModel(
    private val recoveryCoordinator: RuntimeRecoveryCoordinator,
    private val safeModeTracker: RuntimeSafeModeTracker,
    private val lkgStore: RuntimeLkgSnapshotStore,
    private val snapshotArchive: RootfsSnapshotArchive,
    private val pathManager: RuntimePathManager,
    private val runtimePreferences: RuntimePreferences,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RuntimeReliabilityUiState())
    val uiState: StateFlow<RuntimeReliabilityUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun selectDistro(distroId: String) {
        val safe = distroId.lowercase().trim()
        if (safe.isBlank()) return
        refresh(explicitDistro = safe)
    }

    fun refresh(explicitDistro: String? = null) {
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { pathManager.listInstalledDistroIds() }
            val prefDistro = runCatching { runtimePreferences.selectedDistribution.first() }.getOrNull()
            val target = explicitDistro
                ?: _uiState.value.selectedDistro.takeIf { it in installed }
                ?: prefDistro?.takeIf { it in installed }
                ?: installed.firstOrNull()
                ?: prefDistro
                ?: "ubuntu"

            val (report, lkg, snapshots) = withContext(Dispatchers.IO) {
                Triple(
                    recoveryCoordinator.diagnose(target),
                    lkgStore.load(target),
                    snapshotArchive.listSnapshots(),
                )
            }
            _uiState.update { state ->
                state.copy(
                    selectedDistro = target,
                    installedDistros = installed,
                    report = report,
                    lkgSnapshot = lkg,
                    snapshots = snapshots,
                )
            }
        }
    }

    fun reapOrphanedProot() = runAction { distro ->
        val res = withContext(Dispatchers.IO) { recoveryCoordinator.reapAllOrphanedProot(allowObservationGap = true) }
        val msg = if (res.signaledPids.isEmpty()) {
            "No leftover orphan PRoot processes found."
        } else {
            "Cleaned ${res.signaledPids.size} orphan PRoot processes (temp directory refreshed)."
        }
        msg to res.ownedRemaining
    }

    fun materializeL2s() = runAction { distro ->
        when (val res = withContext(Dispatchers.IO) { recoveryCoordinator.prepareForBackendSwitch(distro, materializeL2s = true) }) {
            is AppResult.Success -> when (val value = res.data) {
                is ProotL2sMigrator.Result.Done ->
                    "`.l2s` materialized: restored ${value.materializedLinks} hard links, cleaned ${value.removedOrphans} orphaned storage items." to false
                is ProotL2sMigrator.Result.NotEnoughSpace ->
                    "Not enough space (need ${value.needBytes shr 20} MB, only ${value.freeBytes shr 20} MB left)." to true
            }
            is AppResult.Failure -> res.error.message.ifBlank { "Failed to materialize `.l2s`" } to true
        }
    }

    fun quarantineAllHazards() = runAction { distro ->
        val hazards = _uiState.value.report?.hazards.orEmpty()
        if (hazards.isEmpty()) return@runAction "No high-risk startup config items detected." to false
        val res = withContext(Dispatchers.IO) {
            recoveryCoordinator.quarantineStartupHazards(distro, hazards.map { it.guestPath })
        }
        val err = res.failure != null
        val msg = buildString {
            append("Quarantined ${res.moved.size} high-risk config items to rescue backup")
            res.failure?.let { append(" (partially failed: ${it.message})") }
        }
        msg to err
    }

    fun pinLkgNow() = runAction { distro ->
        val pinned = withContext(Dispatchers.IO) {
            lkgStore.pinIfHealthy(distro, inSafeMode = safeModeTracker.snapshot.value.state == SafeModeState.ON)
        }
        if (pinned != null) {
            "Pinned current ${distro} health baseline (LKG tools: ${pinned.installedTools.size})." to false
        } else {
            "Currently in rescue mode; refusing to overwrite the LKG health baseline with a faulty state." to true
        }
    }

    fun toggleSafeMode(enter: Boolean) = runAction {
        val snap = withContext(Dispatchers.IO) {
            if (enter) safeModeTracker.enterSafeMode() else safeModeTracker.tryExitSafeMode()
        }
        val msg = when (snap.state) {
            SafeModeState.ON -> "Sandbox rescue mode (SafeMode) enabled manually."
            SafeModeState.PROBATION -> "Exited rescue mode and entered observation period (becomes normal after 120s of continuous stable running)."
            SafeModeState.OFF -> "Already in normal mode."
        }
        msg to false
    }

    fun exportSnapshot() = runAction { distro ->
        when (val res = snapshotArchive.exportSnapshot(distro)) {
            is AppResult.Success -> {
                val out = res.data
                val mb = String.format("%.1f", out.archiveBytes.toDouble() / (1024.0 * 1024.0))
                "Snapshot exported: ${out.archiveFile.name} (${mb} MB, ${out.manifest.entryCount} entries)" to false
            }
            is AppResult.Failure -> res.error.message.ifBlank { "Failed to export container snapshot" } to true
        }
    }

    fun restoreSnapshot(info: SnapshotFileInfo, targetDistro: String) = runAction {
        when (val res = snapshotArchive.importSnapshot(info.file, targetDistro, expectedSha256 = info.expectedSha256)) {
            is AppResult.Success -> "Snapshot successfully restored to distribution \"${targetDistro}\"." to false
            is AppResult.Failure -> res.error.message.ifBlank { "Failed to restore container snapshot" } to true
        }
    }

    fun deleteSnapshot(info: SnapshotFileInfo) = runAction {
        val deleted = withContext(Dispatchers.IO) { snapshotArchive.deleteSnapshot(info.file) }
        if (deleted) "Deleted snapshot ${info.file.name}." to false else "Failed to delete snapshot." to true
    }

    fun cloneCurrentDistro(targetDistroId: String) = runAction { distro ->
        val safeTarget = targetDistroId.lowercase().trim()
        when (val res = snapshotArchive.cloneDistro(distro, safeTarget, includeHome = true)) {
            is AppResult.Success -> "Fully cloned \"${distro}\" into a standalone sandbox \"${safeTarget}\"." to false
            is AppResult.Failure -> res.error.message.ifBlank { "Failed to clone sandbox" } to true
        }
    }

    fun exportSnapshotToUri(context: Context, uri: Uri, info: SnapshotFileInfo) = runAction {
        withContext(Dispatchers.IO) {
            val out = context.contentResolver.openOutputStream(uri)
                ?: error("Cannot write to the selected document location")
            out.use { dst ->
                info.file.inputStream().buffered().use { src -> src.copyTo(dst) }
            }
        }
        val mb = String.format("%.1f", info.sizeBytes.toDouble() / (1024.0 * 1024.0))
        val shaHint = info.expectedSha256?.take(12)?.let { " · SHA256:$it…" }.orEmpty()
        "Snapshot saved to external storage (${mb} MB$shaHint)." to false
    }

    fun importSnapshotFromUri(context: Context, uri: Uri, targetDistroId: String) = runAction {
        val safeTarget = targetDistroId.lowercase().trim()
        val tmpFile = File(pathManager.cacheDir, "saf-import-${System.currentTimeMillis()}.tar")
        withContext(Dispatchers.IO) {
            pathManager.cacheDir.mkdirs()
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Cannot read the selected snapshot file")
            input.use { src ->
                tmpFile.outputStream().buffered().use { dst -> src.copyTo(dst) }
            }
        }
        try {
            when (val res = snapshotArchive.importSnapshot(tmpFile, safeTarget)) {
                is AppResult.Success -> "Restored from external snapshot as sandbox \"${safeTarget}\"." to false
                is AppResult.Failure -> res.error.message.ifBlank { "Failed to import external snapshot" } to true
            }
        } finally {
            tmpFile.delete()
        }
    }

    private fun runAction(block: suspend (String) -> Pair<String, Boolean>) {
        if (_uiState.value.busy) return
        val distro = _uiState.value.selectedDistro
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, statusMessage = null) }
            val (msg, err) = runCatching { block(distro) }
                .getOrElse { (it.message ?: "Operation error") to true }
            _uiState.update { it.copy(busy = false, statusMessage = msg, statusIsError = err) }
            refresh(explicitDistro = distro)
        }
    }
}
