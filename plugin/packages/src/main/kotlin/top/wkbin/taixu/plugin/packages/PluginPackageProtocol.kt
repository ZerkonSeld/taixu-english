package top.wkbin.taixu.plugin.packages

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.model.*
import top.wkbin.taixu.plugin.api.*

/** Explicit version dispatch. v2 is strict; legacy unknown fields remain compatible. */
object PluginPackageProtocol {
    private val legacyJson = Json { ignoreUnknownKeys = true }
    private val strictJson = Json
    private val qualifiedId = Regex("[a-z][a-z0-9]*(?:\\.[a-z][a-z0-9-]*)+")
    private val toolId = Regex("[a-z0-9][a-z0-9-]{1,63}")
    private val digest = Regex("[a-f0-9]{64}")
    private val capabilities = setOf("NETWORK", "WORKSPACE_READ", "WORKSPACE_WRITE", "LOCAL_WEB")

    fun decode(text: String, local: Boolean = true): ToolManifest {
        require(text.toByteArray(Charsets.UTF_8).size <= 1024 * 1024) { "Plugin manifest too large" }
        val root = strictJson.parseToJsonElement(text).jsonObject
        val schema = root["schemaVersion"]?.jsonPrimitive?.int ?: 1
        require(schema in 1..2) { "Unsupported Plugin package Schema: $schema" }
        val parsed = (if (schema == 1) legacyJson else strictJson).decodeFromString<ToolManifest>(text)
        val manifest = if (local) parsed.copy(source = "LOCAL", offlineOnly = true, installMethod = "LOCAL_PACKAGE") else parsed
        validate(manifest)
        return manifest
    }

    fun validate(manifest: ToolManifest) {
        require(manifest.schemaVersion in 1..2) { "Unsupported Plugin package Schema" }
        require(toolId.matches(manifest.id)) { "Invalid Tool ID" }
        require(manifest.version.matches(Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,127}"))) { "Version cannot be used as a safe directory name" }
        if (manifest.schemaVersion == 1) {
            require(manifest.plugin == null) { "v1 cannot declare v2 Plugin capabilities" }
            return
        }
        val spec = requireNotNull(manifest.plugin) { "v2 is missing the plugin declaration" }
        require(manifest.source == "LOCAL" && manifest.installMethod == "LOCAL_PACKAGE" && manifest.offlineOnly) { "v2 currently only supports self-contained local packages" }
        require(qualifiedId.matches(spec.id) && spec.id.length <= 128) { "Invalid Plugin identity" }
        require(!spec.id.startsWith("taixu.") && !spec.id.startsWith("legacy.")) { "Plugin uses a Host-reserved identity" }
        require(PluginApiRange.CURRENT in PluginApiRange(spec.api.minimum, spec.api.maximum)) { "Plugin SDK incompatible" }
        require(spec.execution in setOf("PROCESS", "WEB")) { "Current package only supports PROCESS or static WEB execution forms" }
        require(SemanticVersion.parse(manifest.version) != null) { "v2 version must be SemVer" }
        if (spec.execution == "WEB") {
            require(spec.harness == null) { "WEB cannot declare process Harness extensions" }
            WebPluginPackagePolicy.validate(manifest)
            spec.integrity.forEach { (path, sha) -> require(safePayloadPath(path) && digest.matches(sha)) { "Invalid payload integrity declaration" } }
            return
        }
        require(spec.webSource == WebPluginPackagePolicy.PACKAGE_SOURCE && spec.serviceToolId == null) { "PROCESS cannot declare a Web page source or Tool service reference" }
        require(manifest.uninstallSteps.isEmpty()) { "v2 uses framework uninstall and does not accept arbitrary uninstall scripts for now" }
        if (spec.capabilities.any { it.name == "LOCAL_WEB" && it.target == "authenticated-v1" }) {
            require(manifest.servicePort != null && manifest.launchType in setOf("web", "service") &&
                !manifest.launchCommand.isNullOrBlank()) { "Authenticated services require a service port and launch command" }
        }
        require(manifest.commandLinks.size <= 64 && manifest.commandLinks.distinct().size == manifest.commandLinks.size &&
            manifest.commandLinks.all { it.matches(Regex("[a-z0-9][a-z0-9._+-]{0,63}")) }) { "Command entries invalid or duplicated" }
        PackageHarnessPolicy.validate(manifest)
        val processExtensions = spec.extensions.filter { it.point == "PROCESS" }
        require(processExtensions.size <= 1 && processExtensions.all { it.id == "launch" } &&
            spec.extensions.size == spec.extensions.distinct().size &&
            spec.extensions.filter { it.point != "PROCESS" }.toSet() == PackageHarnessPolicy.extensions(manifest).toSet()) { "Extension declarations don't match Harness metadata" }
        require(processExtensions.isEmpty() || !manifest.launchCommand.isNullOrBlank()) { "Launch extension is missing a command" }
        require(spec.dependencies.size <= 64 && spec.dependencies.map { it.id }.distinct().size == spec.dependencies.size) { "Plugin dependencies duplicated or too many" }
        spec.dependencies.forEach { dependency ->
            require(qualifiedId.matches(dependency.id) && dependency.id != spec.id && !dependency.id.startsWith("taixu.")) { "Invalid process Plugin dependency identity" }
            val minimum = requireNotNull(SemanticVersion.parse(dependency.minimumVersion)) { "Invalid minimum dependency version" }
            dependency.maximumVersionExclusive?.let {
                require(requireNotNull(SemanticVersion.parse(it)) > minimum) { "Invalid dependency version range" }
            }
        }
        require(spec.capabilities.size <= 64 && spec.capabilities.distinct().size == spec.capabilities.size) { "Capability requests duplicated or too many" }
        spec.capabilities.forEach {
            require(it.name in capabilities && it.target.length <= 512 && '\u0000' !in it.target) { "Unsupported capability request" }
        }
        require(spec.resources.size <= 128 && spec.resources.map { it.key }.distinct().size == spec.resources.size) { "Resource declarations duplicated or too many" }
        spec.resources.forEach { resource ->
            require(qualifiedId.matches(resource.key) && resource.key.length <= 128) { "Invalid resource identifier" }
            require(resource.sharing in setOf("EXCLUSIVE", "SHARED") && resource.removal == "RETAIN") { "Unsupported resource lifecycle" }
            require(safeResourcePath(resource.path, manifest.id)) { "Resource path must belong to the Plugin or a dedicated /opt subdirectory" }
            require(resource.contentSha256?.let(digest::matches) != false) { "Invalid resource fingerprint" }
            require(resource.sharing != "SHARED" || resource.contentSha256 != null) { "Shared resources must pin a content fingerprint" }
        }
        require(spec.integrity.size <= 20_000) { "Too many payload files" }
        spec.integrity.forEach { (path, sha) -> require(safePayloadPath(path) && digest.matches(sha)) { "Invalid payload integrity declaration" } }
    }

    fun identity(manifest: ToolManifest): String = manifest.plugin?.id ?: "legacy.tool-${manifest.id}"

    fun descriptor(manifest: ToolManifest): PluginDescriptor {
        validate(manifest)
        val spec = manifest.plugin
        return PluginDescriptor(
            id = identity(manifest), version = manifest.version,
            api = spec?.api?.let { PluginApiRange(it.minimum, it.maximum) } ?: PluginApiRange(),
            dependencies = spec?.dependencies?.map { it.id }?.toSet().orEmpty(),
            extensions = if (spec != null) spec.extensions.map { PluginExtension(it.id,
                PluginExtensionPoint.valueOf(it.point)) }
                else if (manifest.launchCommand != null) listOf(PluginExtension("launch", PluginExtensionPoint.PROCESS)) else emptyList(),
        )
    }

    fun receipt(manifest: ToolManifest): PluginInstallReceipt {
        require(!WebPluginPackagePolicy.isWeb(manifest)) { "Static Web packages cannot enter process install or command resource receipts" }
        return PluginInstallReceipt(
        toolId = manifest.id, pluginId = identity(manifest), version = manifest.version,
        dependencies = manifest.plugin?.dependencies.orEmpty(),
        capabilities = (manifest.permissions.map { PackageCapability(it) } + manifest.plugin?.capabilities.orEmpty()).distinct(),
        resources = manifest.plugin?.resources.orEmpty() + listOf(
            PackageResource("host.tool-${manifest.id}", "/opt/taixu/tools/${manifest.id}"),
            PackageResource("host.data-${manifest.id}", "/opt/taixu/data/${manifest.id}"),
        ) + (manifest.commandLinks.ifEmpty { listOf(manifest.id) }).distinct().map {
            PackageResource("host.command-$it", "/opt/taixu/bin/$it")
        },
        )
    }

    fun safePayloadPath(path: String): Boolean = path.isNotBlank() && path.length <= 512 &&
        !path.startsWith('/') && '\\' !in path && ':' !in path && '\u0000' !in path &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }

    private fun safeResourcePath(path: String, id: String): Boolean {
        if (!path.startsWith("/opt/") || !safePayloadPath(path.removePrefix("/"))) return false
        return !path.startsWith("/opt/taixu") ||
            path == "/opt/taixu/tools/$id" || path.startsWith("/opt/taixu/tools/$id/") ||
            path == "/opt/taixu/data/$id" || path.startsWith("/opt/taixu/data/$id/") ||
            path.startsWith("/opt/taixu/shared/")
    }
}
