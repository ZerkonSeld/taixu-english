package top.wkbin.taixu.runtime

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import top.wkbin.taixu.core.common.files.SafeFileTree

/**
 * Extracts a ZIP archive into [directory] through an isolated staging directory.
 * Rejects traversal entries, oversized entries, and non-ZIP filenames, and honours [checkActive]
 * so caller cancellation aborts extraction promptly and cleans up staging files.
 */
internal fun extractWorkspaceArchive(
    input: InputStream,
    fileName: String,
    directory: File,
    stagingDirName: String,
    maxEntries: Int,
    maxEntryBytes: Long,
    maxTotalBytes: Long,
    checkActive: () -> Unit = {},
    onProgress: ((extractedEntries: Int, extractedBytes: Long) -> Unit)? = null,
) {
    require(fileName.endsWith(".zip", ignoreCase = true)) { "Local import currently supports only ZIP project archives" }
    val directoryCanonical = directory.canonicalFile
    val staging = File(directoryCanonical, stagingDirName).canonicalFile
    check(isInsideRoot(directoryCanonical, staging)) { "Import staging directory out of bounds" }
    SafeFileTree.delete(staging)
    check(staging.mkdirs()) { "Unable to create import staging directory" }
    var entryCount = 0
    var totalBytes = 0L
    var lastProgressAt = 0L
    var lastProgressEntries = 0
    fun reportProgress(force: Boolean = false) {
        if (onProgress == null) return
        val now = System.currentTimeMillis()
        if (force || entryCount - lastProgressEntries >= 16 || now - lastProgressAt >= 60L) {
            lastProgressAt = now
            lastProgressEntries = entryCount
            onProgress(entryCount, totalBytes)
        }
    }
    try {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                checkActive()
                val entry = zip.nextEntry ?: break
                var normalizedName = entry.name.replace('\\', '/')
                while (normalizedName.startsWith("/") || normalizedName.startsWith("./")) {
                    normalizedName = if (normalizedName.startsWith("/")) {
                        normalizedName.removePrefix("/")
                    } else {
                        normalizedName.removePrefix("./")
                    }
                }
                if ((normalizedName.isBlank() || normalizedName == ".") && entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                entryCount++
                require(entryCount <= maxEntries) { "Too many files in archive" }
                require(normalizedName.isNotBlank() && normalizedName != ".") { "Archive contains an empty path" }
                require(normalizedName.split('/').none { it == ".." }) { "Archive contains an out-of-bounds path: ${entry.name}" }
                val target = File(staging, normalizedName).canonicalFile
                require(isInsideRoot(staging, target) && target != staging) { "Archive contains an out-of-bounds path: ${entry.name}" }
                if (entry.isDirectory) {
                    check(target.isDirectory || target.mkdirs()) { "Unable to create directory: ${entry.name}" }
                } else {
                    check(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) {
                        "Unable to create directory: ${entry.name}"
                    }
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            checkActive()
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(entryBytes <= maxEntryBytes) { "Single file in archive too large: ${entry.name}" }
                            require(totalBytes <= maxTotalBytes) { "Archive too large after extraction" }
                            output.write(buffer, 0, read)
                            reportProgress()
                        }
                    }
                }
                zip.closeEntry()
                reportProgress()
            }
        }
        require(entryCount > 0) { "Project archive is empty" }
        reportProgress(force = true)
        val meaningful = staging.listFiles().orEmpty().filterNot { it.name == "__MACOSX" }
        val contentRoot = meaningful.singleOrNull()?.takeIf { it.isDirectory } ?: staging
        val children = contentRoot.listFiles().orEmpty().filterNot { it.name == "__MACOSX" }
        require(children.isNotEmpty()) { "Project archive has no importable files" }
        children.forEach { child ->
            checkActive()
            val destination = File(directoryCanonical, child.name).canonicalFile
            check(isInsideRoot(directoryCanonical, destination) && !destination.exists()) { "Import file conflict: ${child.name}" }
            check(child.renameTo(destination)) { "Unable to write imported file: ${child.name}" }
        }
    } finally {
        SafeFileTree.delete(staging)
    }
}

private fun isInsideRoot(root: File, candidate: File): Boolean =
    candidate.absolutePath == root.absolutePath ||
        candidate.absolutePath.startsWith(root.absolutePath + File.separator)
