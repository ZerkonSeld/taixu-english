package top.wkbin.taixu.plugin.cli

import top.wkbin.taixu.core.model.ToolManifest

/** Mirrors the v2-relevant subset of the host's ToolManifestValidator (Android tools module). */
internal object AuthoringChecks {
    private val launchTypes = setOf("one_shot", "pty", "web", "service", "command")
    private val permissions = setOf("NETWORK", "WORKSPACE_READ", "WORKSPACE_WRITE", "LOCAL_WEB")
    private val updateStrategies = setOf("REINSTALL", "IN_PLACE")
    private val installMethods = setOf("SCRIPT", "LOCAL_PACKAGE")

    fun validate(manifest: ToolManifest) {
        require(manifest.name.isNotBlank()) { "Plugin name cannot be empty" }
        require(manifest.description.isNotBlank()) { "Plugin description cannot be empty" }
        require(manifest.publisher.length <= 128) { "Plugin publisher name cannot exceed 128 characters" }
        require(manifest.latestVersion?.isNotBlank() != false) { "Latest version cannot be blank" }
        require(manifest.architectures.any { it.equals("ARM64", ignoreCase = true) }) { "Plugin must declare the ARM64 architecture" }
        require(manifest.launchType in launchTypes) { "Unsupported launch type: ${manifest.launchType}" }
        require(manifest.updateStrategy in updateStrategies) { "Unsupported update strategy: ${manifest.updateStrategy}" }
        require(manifest.installMethod in installMethods) { "Unsupported install method: ${manifest.installMethod}" }
        require(manifest.source == "LOCAL") { "v2 author projects must use the LOCAL source" }
        require(manifest.offlineOnly) { "Local Plugins must declare offlineOnly=true" }
        require(manifest.installMethod == "LOCAL_PACKAGE") { "Local Plugins must use LOCAL_PACKAGE" }
        manifest.permissions.forEach { require(it in permissions) { "Unsupported Tool permission: $it" } }
        manifest.homepage?.let { require(it.startsWith("https://", ignoreCase = true)) { "Plugin homepage must use HTTPS" } }
        manifest.servicePort?.let { port ->
            require(port in 1..65535) { "Invalid local service port: $port" }
            require(manifest.launchType in setOf("web", "service")) { "Only web/service Plugins can declare a service port" }
            require(manifest.servicePath.startsWith('/') && !manifest.servicePath.contains("..")) { "Unsafe local service path" }
        }
    }
}
