package top.wkbin.taixu.ui.settings

import java.time.Instant
import top.wkbin.taixu.core.database.InstallLogEntity
import top.wkbin.taixu.plugin.packages.PackagedPluginEntry
internal fun buildPluginDiagnostics(entry: PackagedPluginEntry, logs: List<InstallLogEntity>): String {
    val manifest = entry.manifest
    val spec = manifest.plugin
    val capabilities = (
        manifest.permissions.map { it } +
            spec?.capabilities.orEmpty().map { it.name + it.target.takeIf(String::isNotBlank)?.let { target -> ":$target" }.orEmpty() }
        ).distinct()
    val dependencies = spec?.dependencies.orEmpty().map {
        "${it.id} [${it.minimumVersion}, ${it.maximumVersionExclusive ?: "∞"})"
    }.ifEmpty { manifest.dependencies }
    return buildString {
        appendLine("TaiXu Plugin Diagnostic Report")
        appendLine("Name: ${entry.name}")
        appendLine("Tool ID: ${entry.toolId}")
        appendLine("Plugin ID: ${entry.descriptor.id}")
        appendLine("Catalog version: ${entry.descriptor.version}")
        appendLine("Installed version: ${entry.installedVersion ?: "Not installed"}")
        appendLine("State: ${entry.state}")
        appendLine("Source: ${entry.source}")
        appendLine("Plugin API: ${entry.descriptor.api.minimum}..${entry.descriptor.api.maximum}")
        appendLine("Execution mode: ${spec?.execution ?: "LEGACY"}")
        spec?.webSource?.let { appendLine("Web source: $it") }
        spec?.serviceToolId?.let { appendLine("Service tool: $it") }
        appendLine("Extensions: ${entry.descriptor.extensions.joinToString { "${it.id}/${it.point}" }.ifEmpty { "None" }}")
        appendLine("Capabilities: ${capabilities.joinToString(" | ").ifEmpty { "None" }}")
        appendLine("Dependencies: ${dependencies.joinToString(" | ").ifEmpty { "None" }}")
        appendLine("Integrity entries: ${spec?.integrity?.size ?: 0}")
        appendLine("Resources:")
        val resources = spec?.resources.orEmpty()
        if (resources.isEmpty()) {
            appendLine("  (none)")
        } else {
            resources.forEach { appendLine("  ${it.key} ${it.path} ${it.sharing}/${it.removal}${it.contentSha256?.let { hash -> " $hash" }.orEmpty()}") }
        }
        spec?.harness?.let { harness ->
            appendLine("Harness entry: ${harness.entry}")
            appendLine("Harness extensions: Tools ${harness.tools.size} | Nodes ${harness.nodes.size} | Provider ${harness.providers.size}")
        }
        if (manifest.commandLinks.isNotEmpty()) appendLine("Command entries: ${manifest.commandLinks.joinToString(" | ")}")
        manifest.launchCommand?.let { appendLine("Start command: $it") }
        manifest.verifyCommand?.let { appendLine("Verify command: $it") }
        appendLine("Install steps: ${manifest.installSteps.size}")
        appendLine("Recent install logs:")
        val recent = logs.takeLast(40)
        if (recent.isEmpty()) {
            appendLine("  (none)")
        } else {
            recent.forEach { log ->
                appendLine("  ${Instant.ofEpochMilli(log.createdAt)} [${log.event}] ${log.message}")
            }
        }
    }
}
