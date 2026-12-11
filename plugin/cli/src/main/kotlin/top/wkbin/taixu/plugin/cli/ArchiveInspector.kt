package top.wkbin.taixu.plugin.cli

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import top.wkbin.taixu.core.model.ToolManifest
import top.wkbin.taixu.plugin.packages.PluginPackageProtocol
import top.wkbin.taixu.plugin.packages.WebPluginPackagePolicy

internal data class ArchiveInspection(
    val archive: Path,
    val manifest: ToolManifest,
    val files: Map<String, ContentFile>,
)

internal object ArchiveInspector {
    fun inspect(archive: Path): ArchiveInspection {
        val path = archive.toAbsolutePath().normalize()
        require(Files.isRegularFile(path, NOFOLLOW_LINKS)) { "Plugin package does not exist: $path" }
        ZipFile(path.toFile()).use { zip ->
            val entries = mutableListOf<ZipEntry>()
            val enumeration = zip.entries()
            while (enumeration.hasMoreElements()) entries += enumeration.nextElement()
            require(entries.size <= PluginProject.MAX_ARCHIVE_ENTRIES) { "Too many entries in Plugin package" }

            val names = mutableSetOf<String>()
            var manifestEntry: ZipEntry? = null
            entries.forEach { entry ->
                val name = entry.name.removeSuffix("/")
                require(name.isNotEmpty() && PluginPackageProtocol.safePayloadPath(name)) { "Plugin package contains unsafe paths" }
                require(name == "manifest.json" || name == "payload" || name.startsWith("payload/")) {
                    "Plugin package may only contain manifest.json and payload/"
                }
                require(names.add(name)) { "Duplicate entry in Plugin package: $name" }
                if (name == "manifest.json") {
                    require(!entry.isDirectory) { "manifest.json cannot be a directory" }
                    require(manifestEntry == null) { "Plugin package contains a duplicate manifest.json" }
                    manifestEntry = entry
                }
                if (name == "payload") require(entry.isDirectory) { "payload must be a directory" }
            }

            val manifestText = manifestEntry?.let { entry ->
                FileOps.decodeUtf8(FileOps.readBounded(zip.getInputStream(entry), PluginProject.MAX_MANIFEST_BYTES, "manifest.json"))
            } ?: error("Plugin package is missing manifest.json")
            val manifest = try {
                PluginPackageProtocol.decode(manifestText)
            } catch (failure: Exception) {
                throw IllegalArgumentException("Manifest validation failed: ${failure.message}", failure)
            }
            require(manifest.schemaVersion == 2) { "The author CLI only supports v2 manifests (schemaVersion=2)" }
            AuthoringChecks.validate(manifest)
            val web = WebPluginPackagePolicy.isWeb(manifest)
            if (web) require(entries.size <= WebPluginPackagePolicy.MAX_ARCHIVE_ENTRIES) { "Too many entries in Web Plugin archive" }

            val limit = if (web) WebPluginPackagePolicy.MAX_ARCHIVE_BYTES else PluginProject.MAX_PROCESS_BYTES
            var total = manifestText.toByteArray(Charsets.UTF_8).size
            val files = sortedMapOf<String, ContentFile>()
            entries.filterNot { it.isDirectory }.forEach { entry ->
                val name = entry.name.removeSuffix("/")
                if (name == "manifest.json") return@forEach
                val relative = name.removePrefix("payload/")
                require(PluginPackageProtocol.safePayloadPath(relative)) { "Unsafe payload path: $relative" }
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                zip.getInputStream(entry).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        total += count
                        require(total <= limit) { "Plugin package exceeds size limit" }
                        digest.update(buffer, 0, count)
                    }
                }
                files[relative] = ContentFile(relative, size, digest.digest().hex())
            }

            val expected = requireNotNull(manifest.plugin).integrity
            val issues = compareIntegrity(expected, files.mapValues { it.value.sha256 })
            require(issues.isEmpty()) { "payload validation failed: ${issues.joinToString("; ")}" }
            if (web) {
                require(files.size <= WebPluginPackagePolicy.MAX_FILES) { "Web Plugins can have at most ${WebPluginPackagePolicy.MAX_FILES} files" }
                require(total <= WebPluginPackagePolicy.MAX_ARCHIVE_BYTES) { "Web Plugin archive exceeds 3 MiB" }
                require(1 + impliedDirectories(files.keys) + files.size <= WebPluginPackagePolicy.MAX_TREE_ENTRIES) {
                    "Too many directory entries in Web Plugin"
                }
            } else {
                require(files.size <= PluginProject.MAX_PROCESS_FILES) { "Too many payload files" }
                require(total <= PluginProject.MAX_PROCESS_BYTES) { "Plugin package exceeds 8 GiB" }
            }
            return ArchiveInspection(path, manifest, files)
        }
    }

    private fun impliedDirectories(paths: Set<String>): Int {
        val directories = mutableSetOf<String>()
        paths.forEach { path ->
            val segments = path.split('/')
            var current = ""
            for (index in 0 until segments.lastIndex) {
                current = if (current.isEmpty()) segments[index] else "$current/${segments[index]}"
                directories += current
            }
        }
        return directories.size
    }
}
