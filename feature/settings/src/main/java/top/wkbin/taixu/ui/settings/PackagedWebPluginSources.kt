package top.wkbin.taixu.ui.settings

import top.wkbin.taixu.core.datastore.RemoteServerRepository
import top.wkbin.taixu.core.model.ToolManifest
import top.wkbin.taixu.core.tools.ToolManager
import top.wkbin.taixu.core.tools.WebPluginRepository
import top.wkbin.taixu.plugin.ui.web.WebPluginAssetLease
import top.wkbin.taixu.runtime.LinuxRuntime
import top.wkbin.taixu.runtime.service.ProotToolServiceSource
import top.wkbin.taixu.runtime.service.ProotWebAssetService
import top.wkbin.taixu.runtime.service.ToolServiceDescriptor
import top.wkbin.taixu.runtime.service.ToolServiceWebSource

/** Called only inside the page's reserved resource owner; construction never launches Linux. */
class PackagedWebPluginSources(
    private val packages: WebPluginRepository,
    private val linux: LinuxRuntime,
    private val servers: RemoteServerRepository,
    private val tools: ToolManager,
) {
    suspend fun openProot(expected: ToolManifest): WebPluginAssetLease {
        val spec = requireNotNull(expected.plugin)
        require(spec.execution == "WEB" && spec.webSource == "PROOT_STATIC")
        // Bind bytes to the exact selected immutable version before preparing a lazy process source.
        val assets = packages.snapshot(expected)
        val source = ProotWebAssetService(linux, assets,
            isLocal = { servers.activeId.value == null && packages.isCurrent(expected) },
            ownerPluginId = spec.id)
        return WebPluginAssetLease(emptyMap(), available = { source.isAvailable },
            release = { source.close() }, load = { source.snapshot() })
    }

    /**
     * Page source over an installed tool service, chosen by native running state.
     *
     * When the tool center already runs the service the page only reads bounded responses and never
     * starts or stops it. Otherwise, and only when [allowStart] holds, the page starts the tool's own
     * declared service itself, then stops only that instance on close. A read-only service
     * declaration ([allowStart] false) can never cause a start. In both cases port, path, command and
     * environment come from native state through [ToolManager], never from the page.
     */
    suspend fun openService(toolId: String, allowStart: Boolean, requireWrites: Boolean = false): WebPluginAssetLease {
        val spec = requireNotNull(tools.serviceSpec(toolId)) { "Tool declares no local service" }
        check(!requireWrites || spec.authenticated) { "Service writes require an auth protocol; please upgrade the backend plugin" }
        val distro = requireNotNull(spec.distroId ?: linux.activeDistroId.value) { "No local system selected" }
        check(linux.activeDistroId.value == distro && servers.activeId.value == null) { "Execution environment has changed" }
        if (tools.isGatewayRunning(toolId)) {
            check(!spec.authenticated || spec.authentication != null) { "Service identity unavailable; please restart it in the Tool Center" }
            val source = ToolServiceWebSource(
                ToolServiceDescriptor(
                    port = spec.port,
                    basePath = spec.path.trimEnd('/') + "/",
                    ownerPluginId = toolId,
                    distroId = distro,
                    authentication = spec.authentication,
                ),
                isLocal = { servers.activeId.value == null && linux.activeDistroId.value == distro &&
                    (!spec.authenticated || spec.authentication === tools.serviceAuthentication(toolId, distro)) },
            )
            return WebPluginAssetLease(emptyMap(), available = { source.isAvailable },
                release = { source.close() }, load = { source.snapshot() }, resolve = { source.resolve(it) },
                request = { source.read(it) }, stream = { path, emit -> source.stream(path, emit) },
                write = { path, body -> source.write(path, body) })
        }
        require(allowStart) { "Read-only tool service source requires the service to be running" }
        check(!spec.authenticated) { "Authenticated services must be started in the Tool Center; closing the page does not stop background tasks" }
        val launch = requireNotNull(tools.serviceLaunch(toolId)) { "Tool does not support starting services from the plugin page" }
        val source = ProotToolServiceSource(
            linux, launch,
            isLocal = { servers.activeId.value == null },
        )
        return WebPluginAssetLease(emptyMap(), available = { source.isAvailable },
            release = { source.close() }, load = { source.snapshot() }, resolve = { source.resolve(it) },
            request = { source.read(it) }, stream = { path, emit -> source.stream(path, emit) },
            write = { path, body -> source.write(path, body) })
    }

    suspend fun openToolService(toolId: String): WebPluginAssetLease = openService(toolId, allowStart = true)
}
