package top.wkbin.taixu.plugin.cli

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import top.wkbin.taixu.plugin.packages.PluginPackageProtocol
import top.wkbin.taixu.plugin.packages.WebPluginPackagePolicy

internal object ArchiveWriter {
    private val fixedTime = LocalDateTime.of(1980, 1, 1, 0, 0)

    fun pack(project: PluginProject, requestedOutput: Path, writeManifest: Boolean): Path {
        val target = requestedOutput.toAbsolutePath().normalize()
        require(!target.startsWith(project.root.resolve("payload"))) { "Output file cannot be placed inside the payload directory" }
        require(target != project.root.resolve("manifest.json")) { "Output file cannot overwrite manifest.json" }
        val manifest = project.manifestWithIntegrity()
        PluginPackageProtocol.validate(manifest)
        val manifestBytes = ManifestCodec.encode(manifest).toByteArray(Charsets.UTF_8)
        require(manifestBytes.size <= PluginProject.MAX_MANIFEST_BYTES) { "manifest.json exceeds 1 MiB" }
        val entries = 2 + project.directories.size + project.files.size
        val archiveBytes = project.payloadBytes + manifestBytes.size
        if (WebPluginPackagePolicy.isWeb(manifest)) {
            require(entries <= WebPluginPackagePolicy.MAX_ARCHIVE_ENTRIES) { "Too many entries in Web Plugin archive" }
            require(archiveBytes <= WebPluginPackagePolicy.MAX_ARCHIVE_BYTES) { "Web Plugin archive exceeds 3 MiB" }
        } else {
            require(entries <= PluginProject.MAX_ARCHIVE_ENTRIES) { "Too many entries in Plugin package" }
            require(archiveBytes <= PluginProject.MAX_PROCESS_BYTES) { "Plugin package exceeds 8 GiB" }
        }

        val parent = requireNotNull(target.parent) { "Unable to determine output directory: $target" }
        Files.createDirectories(parent)
        val temporary = Files.createTempFile(parent, ".taixu-plugin-", ".tmp")
        try {
            ZipOutputStream(Files.newOutputStream(temporary), Charsets.UTF_8).use { zip ->
                put(zip, "manifest.json", manifestBytes)
                put(zip, "payload/", ByteArray(0))
                project.directories.forEach { put(zip, "payload/$it/", ByteArray(0)) }
                project.files.toSortedMap().forEach { (name, file) ->
                    val source = requireNotNull(file.source) { "Missing payload source file: $name" }
                    val entry = ZipEntry("payload/$name").apply { timeLocal = fixedTime }
                    zip.putNextEntry(entry)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    Files.newInputStream(source, NOFOLLOW_LINKS).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            size += count
                            digest.update(buffer, 0, count)
                            zip.write(buffer, 0, count)
                        }
                    }
                    zip.closeEntry()
                    require(size == file.size && digest.digest().hex() == file.sha256) {
                        "payload changed during packaging: $name"
                    }
                }
            }
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
        if (writeManifest) project.writeManifest(manifest)
        return target
    }

    private fun put(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name).apply { timeLocal = fixedTime })
        if (bytes.isNotEmpty()) zip.write(bytes)
        zip.closeEntry()
    }
}
