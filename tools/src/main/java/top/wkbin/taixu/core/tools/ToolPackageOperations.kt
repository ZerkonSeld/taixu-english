package top.wkbin.taixu.core.tools

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.wkbin.taixu.core.database.ToolEntity
import top.wkbin.taixu.core.model.PluginInstallReceipt
import top.wkbin.taixu.core.model.ToolManifest
import top.wkbin.taixu.plugin.packages.PackageInstallPolicy
import top.wkbin.taixu.plugin.packages.PluginPackageProtocol
import top.wkbin.taixu.runtime.bridge.FullAccessGrant

/** Serializes install/uninstall reference checks; receipts are minimal, version-specific metadata. */
class ToolPackageOperations(private val repository: ToolRepository, private val receipts: PluginReceiptStore,
    private val hostGrants: FullAccessGrant? = null) {
    private val operations = Mutex()

    suspend fun <T> useInstalled(distro: String, expected: ToolManifest, allowUpdateAvailable: Boolean = false, action: suspend () -> T): T = operations.withLock {
        val installed = repository.findById(distro, expected.id)
        check(installed?.installedVersion != null && (installed.state == "INSTALLED" ||
            allowUpdateAvailable && installed.state == "UPDATE_AVAILABLE")) { "Plugin is not installed or is changing" }
        check(runtimeManifest(distro, expected.id) == expected) { "Plugin installed version has changed; please rediscover extensions" }
        action()
    }

    suspend fun <T> install(distro: String, id: String, expected: ToolManifest? = null, action: suspend (ToolManifest) -> T): T = operations.withLock {
        val manifest = requireNotNull(repository.manifest(id)) { "Tool manifest does not exist" }
        require(expected == null || manifest == expected) { "The confirmed Plugin manifest has changed; please import and confirm again" }
        val installed = installed(distro)
        val previous = installed.find { it.toolId == id }
        if (manifest.schemaVersion == 2 && previous != null && !previous.pluginId.startsWith("legacy.")) {
            val oldCommands = previous.resources.filter { it.path.startsWith("/opt/taixu/bin/") }.map { it.path }
            val nextCommands = PluginPackageProtocol.receipt(manifest).resources.map { it.path }.toSet()
            require(oldCommands.all { it in nextCommands }) { "Updates can't remove existing command entries yet; please uninstall the old version first" }
        }
        PackageInstallPolicy.requireInstall(manifest, installed)
        manifest.plugin?.let { hostGrants?.revokePlugin(distro, it.id) }
        action(manifest)
    }

    suspend fun <T> uninstall(distro: String, id: String, action: suspend (ToolManifest) -> T): T = operations.withLock {
        val installed = installed(distro)
        PackageInstallPolicy.requireUninstall(id, installed)
        val manifest = requireNotNull(runtimeManifest(distro, id))
        // Use the installed receipt to preserve v2 framework-only uninstall after selecting another version.
        val receipt = installed.find { it.toolId == id }
        receipt?.let { hostGrants?.revokePlugin(distro, it.pluginId) }
        require(receipt == null || receipt.pluginId.startsWith("legacy.") || manifest.schemaVersion == 2) { "Installed Plugin doesn't match the manifest format" }
        val commandLinks = receipt?.resources?.filter { it.path.startsWith("/opt/taixu/bin/") }?.map { it.path.removePrefix("/opt/taixu/bin/") }
        action(if (manifest.schemaVersion == 2 && !commandLinks.isNullOrEmpty()) manifest.copy(commandLinks = commandLinks) else manifest)
    }

    suspend fun captureLegacy(distros: List<String>) = operations.withLock {
        val manifests = repository.manifests().associateBy { it.id }
        distros.distinct().forEach { distro -> repository.getForDistro(distro).forEach toolLoop@ { tool ->
            val version = tool.installedVersion ?: return@toolLoop
            val manifest = manifests[tool.id] ?: return@toolLoop
            if (manifest.schemaVersion == 1 && receipts.read(distro, tool.id, version) == null) receipts.record(distro, manifest, version)
        } }
    }

    fun record(distro: String, manifest: ToolManifest, version: String) = receipts.record(distro, manifest, version)

    /** Refresh metadata and repair legacy runtime-banner versions under the installation lock. */
    suspend fun syncManifest(distro: String, manifest: ToolManifest): ToolEntity? = operations.withLock {
        val existing = repository.findById(distro, manifest.id)
        val normalized = existing?.let { tool ->
            val version = tool.installedVersion
            val receipt = version?.let { receipts.read(distro, tool.id, it) }
            val packageVersion = receipt?.packageVersion
            val installed = packageVersion?.let { repository.localManifest(tool.id, it) }
            if (version != null && packageVersion != null && version != packageVersion &&
                tool.state in setOf("INSTALLED", "UPDATE_AVAILABLE", "DISABLED") && installed?.schemaVersion == 1 && installed.source == "LOCAL") {
                require(PluginPackageProtocol.identity(installed) == receipt.pluginId) { "Installed Plugin receipt identity mismatch" }
                receipts.bindToPackageVersion(distro, receipt)
                tool.copy(installedVersion = packageVersion)
            } else tool
        }
        repository.upsert(manifest.toEntity(distro, normalized))
        normalized
    }

    /** Selected packages are installation candidates, never replacements for installed runtime config. */
    suspend fun runtimeManifest(distro: String, id: String): ToolManifest? {
        val selected = repository.manifest(id) ?: return null
        val version = repository.findById(distro, id)?.installedVersion ?: return selected
        val receipt = receipts.read(distro, id, version)
        val packageVersion = receipt?.packageVersion ?: version
        val installed = repository.localManifest(id, packageVersion)
        if (installed != null) {
            require(receipt == null || PluginPackageProtocol.identity(installed) == receipt.pluginId) { "Installed Plugin manifest identity mismatch" }
            return installed
        }
        require(selected.schemaVersion != 2 && (receipt == null || receipt.pluginId.startsWith("legacy."))) { "Installed Plugin version manifest missing" }
        // Legacy online/static tools have no local package directory. Old receipts lacked the binding.
        require(receipt?.packageVersion == null || selected.source != "LOCAL") { "Installed local Plugin version manifest missing" }
        return selected
    }

    suspend fun addedCapabilities(distro: String, candidate: ToolManifest): List<String> = operations.withLock {
        PackageInstallPolicy.addedCapabilitiesFromReceipt(candidate, installed(distro).find { it.toolId == candidate.id })
    }

    private suspend fun installed(distro: String): List<PluginInstallReceipt> {
        val manifests = repository.manifests().associateBy { it.id }
        return repository.getForDistro(distro).mapNotNull { tool ->
            val version = tool.installedVersion ?: return@mapNotNull null
            val manifest = manifests[tool.id]
            receipts.read(distro, tool.id, version) ?: run {
                require(manifest?.schemaVersion != 2) { "Installed Plugin is missing a matching version receipt; restore the original manifest and retry" }
                manifest?.let { PluginPackageProtocol.receipt(it).copy(version = version, capabilities = emptyList()) }
                    ?: PluginInstallReceipt(toolId = tool.id, pluginId = "legacy.tool-${tool.id}", version = version)
            }
        }
    }
}
