package top.wkbin.taixu.plugin.cli

import java.io.PrintStream
import java.util.Locale
import top.wkbin.taixu.core.model.ToolManifest
import top.wkbin.taixu.plugin.packages.WebPluginPackagePolicy
internal object Summary {
    fun print(out: PrintStream, manifest: ToolManifest, files: Collection<ContentFile>) {
        val spec = requireNotNull(manifest.plugin)
        out.println("Plugin: ${spec.id} (Tool ID: ${manifest.id})")
        out.println("Version: ${manifest.version}")
        out.println("Form: ${if (WebPluginPackagePolicy.isWeb(manifest)) "WEB / ${spec.webSource}" else spec.execution}")
        out.println("Files: ${files.size}, ${formatBytes(files.sumOf { it.size })}")
        if (spec.extensions.isNotEmpty()) {
            out.println("Extensions: ${spec.extensions.joinToString { "${it.id}/${it.point}" }}")
        }
        spec.harness?.let { harness ->
            out.println("Harness: Tools ${harness.tools.size}, nodes ${harness.nodes.size}, Providers ${harness.providers.size}")
        }
        if (spec.capabilities.isNotEmpty()) {
            out.println("Capabilities: ${spec.capabilities.joinToString { it.name + it.target.takeIf(String::isNotBlank)?.let { target -> ":$target" }.orEmpty() }}")
        }
        if (spec.dependencies.isNotEmpty()) {
            out.println("Dependencies: ${spec.dependencies.joinToString { "${it.id} [${it.minimumVersion}, ${it.maximumVersionExclusive ?: "∞"})" }}")
        }
        if (spec.resources.isNotEmpty()) out.println("Resources: ${spec.resources.size} items")
        if (manifest.installSteps.isNotEmpty()) out.println("Install steps: ${manifest.installSteps.size}")
        if (!manifest.launchCommand.isNullOrBlank()) out.println("Launch command: ${manifest.launchCommand}")
    }
}

internal fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.1f KiB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024))
    else -> String.format(Locale.ROOT, "%.1f GiB", bytes / (1024.0 * 1024 * 1024))
}
