package top.wkbin.taixu.ui.workspace

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.wkbin.taixu.core.tools.AndroidSdkManager
import top.wkbin.taixu.core.tools.AndroidSdkRelease
import top.wkbin.taixu.core.tools.InstalledAndroidSdk
import top.wkbin.taixu.runtime.LinuxRuntime

@Immutable
data class WorkshopSdkState(
    val distroId: String = "",
    val installed: ImmutableList<InstalledAndroidSdk> = persistentListOf(),
    val releases: ImmutableList<AndroidSdkRelease> = persistentListOf(),
    val busy: Boolean = false,
    val progress: Float? = null,
    val message: String = "",
    val error: String? = null,
    val fetched: Boolean = false,
)

class WorkshopSdkViewModel(private val manager: AndroidSdkManager, private val runtime: LinuxRuntime) : ViewModel() {
    private val _state = MutableStateFlow(WorkshopSdkState())
    val state = _state.asStateFlow()
    private var operation: Job? = null

    init {
        viewModelScope.launch {
            runtime.activeDistroId.collectLatest { distro ->
                operation?.cancelAndJoin()
                _state.update { it.copy(distroId = distro, installed = persistentListOf(), busy = false, message = "", error = null) }
                try {
                    val installed = manager.installed(distro).toImmutableList()
                    _state.update { it.copy(installed = installed) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _state.update { it.copy(error = error.message) }
                }
            }
        }
    }

    fun refresh() = runOperation("Fetching GitHub release list") { distro ->
        val installed = manager.installed(distro).toImmutableList()
        _state.update { it.copy(installed = installed) }
        val releases = manager.releases(distro).toImmutableList()
        _state.update { it.copy(releases = releases, fetched = true, message = if (releases.isEmpty()) "No Linux ARM64 musl release packages yet" else "") }
    }

    fun download(release: AndroidSdkRelease) = runOperation("Preparing to download ${release.version}") { distro ->
        manager.install(distro, release) { message, progress ->
            _state.update { it.copy(message = message, progress = progress) }
        }
        val installed = manager.installed(distro).toImmutableList()
        _state.update { it.copy(installed = installed, message = "${release.version} installed and ready to use") }
    }

    fun choose(sdk: InstalledAndroidSdk, onReady: (InstalledAndroidSdk) -> Unit) = runOperation("Verifying ${sdk.version}") { distro ->
        manager.validate(distro, sdk)
        check(runtime.activeDistroId.value == distro) { "Linux system switched, please select the SDK again" }
        onReady(sdk)
        _state.update { it.copy(message = "Selected ${sdk.version}; tap Save environment below to apply") }
    }

    fun cancel() { operation?.cancel() }

    private fun runOperation(message: String, block: suspend (String) -> Unit) {
        if (operation?.isActive == true || _state.value.distroId.isBlank()) return
        val distro = _state.value.distroId
        _state.update { it.copy(busy = true, message = message, progress = null, error = null) }
        operation = viewModelScope.launch {
            try {
                block(distro)
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(message = "Operation cancelled; the download can be resumed") }
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "SDK operation failed", message = "") }
            } finally {
                _state.update { it.copy(busy = false, progress = null) }
            }
        }
    }
}
