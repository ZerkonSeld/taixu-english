package top.wkbin.taixu.runtime

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.common.files.BinaryFileSniffer
import top.wkbin.taixu.core.common.files.SafeFileTree
import top.wkbin.taixu.core.common.result.AppError
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.core.common.result.ErrorCode
import top.wkbin.taixu.core.database.WorkspaceRepository

/** Boundary-safe file operations for a registered workspace. */
class WorkspaceFileService(
    private val pathManager: RuntimePathManager,
    private val workspaceRepository: WorkspaceRepository,
) {
    suspend fun listFiles(projectName: String, relativePath: String = ""): AppResult<List<WorkspaceFileItem>> = ioResult("Failed to read file list") {
        val directory = resolve(projectName, relativePath)
        check(directory.isDirectory) { "Not a directory: ${displayPath(projectName, relativePath)}" }
        val root = projectRoot(projectName)
        directory.listFiles().orEmpty().map { file ->
            WorkspaceFileItem(
                name = file.name,
                relativePath = file.toRelativeString(root).replace(File.separatorChar, '/'),
                isDirectory = file.isDirectory,
                sizeBytes = if (file.isFile) file.length() else 0L,
                lastModified = file.lastModified(),
                extension = if (file.isFile) file.extension.lowercase() else "",
            )
        }.sortedWith(compareBy<WorkspaceFileItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun readFile(projectName: String, relativePath: String): AppResult<String> = ioResult("Failed to read file") {
        val file = resolve(projectName, relativePath)
        check(file.isFile) { "Not a file: ${displayPath(projectName, relativePath)}" }
        check(file.length() <= WorkspaceManager.MAX_FILE_READ_BYTES) {
            "File too large (${file.length()} bytes, limit ${WorkspaceManager.MAX_FILE_READ_BYTES / 1024 / 1024} MB)"
        }
        file.readText(Charsets.UTF_8)
    }

    /**
     * 只读文件头做二进制判定，供编辑器与文本预览拦截 APK / 图片 / 压缩包等产物。
     * 不读正文，所以对大文件也是常数级开销。
     */
    suspend fun inspectFile(projectName: String, relativePath: String): AppResult<WorkspaceFileInspection> =
        ioResult("Failed to check file") {
            val file = resolve(projectName, relativePath)
            check(file.isFile) { "Not a file: ${displayPath(projectName, relativePath)}" }
            val head = ByteArray(BinaryFileSniffer.SAMPLE_BYTES)
            val read = file.inputStream().use { input ->
                var total = 0
                // 单次 read 不保证填满缓冲，循环读到 8KB 或 EOF 再判定。
                while (total < head.size) {
                    val count = input.read(head, total, head.size - total)
                    if (count <= 0) break
                    total += count
                }
                total
            }
            WorkspaceFileInspection(
                relativePath = relativePath.trimStart('/'),
                sizeBytes = file.length(),
                binary = BinaryFileSniffer.looksBinary(head, read),
                extension = file.extension.lowercase(),
            )
        }

    /** 解析工作区文件对应的宿主 [File]（用于 FileProvider 外发），不做存在性校验以外的副作用。 */
    suspend fun hostFile(projectName: String, relativePath: String): AppResult<File> = ioResult("Failed to locate file") {
        val file = resolve(projectName, relativePath)
        check(file.isFile) { "Not a file: ${displayPath(projectName, relativePath)}" }
        file
    }

    suspend fun writeFile(
        projectName: String,
        relativePath: String,
        content: String,
        expectedContent: String? = null,
    ): AppResult<Unit> = ioResult("Failed to save file") {
        require(content.length <= WorkspaceManager.MAX_FILE_WRITE_CHARS) {
            "Content too long (${content.length} chars, limit ${WorkspaceManager.MAX_FILE_WRITE_CHARS})"
        }
        val file = resolve(projectName, relativePath, allowMissing = true)
        require(!file.isDirectory) { "Target is a directory: ${displayPath(projectName, relativePath)}" }
        WorkspaceAtomicWriter.write(file, expectedContent) { it.writeText(content, Charsets.UTF_8) }
    }

    /** 二进制写入（WebChat 上传等场景）：临时文件 + rename 的原子落盘与 [writeFile] 一致。 */
    suspend fun writeBytes(projectName: String, relativePath: String, bytes: ByteArray): AppResult<Unit> = ioResult("Failed to write file") {
        require(bytes.isNotEmpty()) { "Content is empty" }
        require(bytes.size <= MAX_UPLOAD_BYTES) {
            "File too large (${bytes.size} bytes, limit ${MAX_UPLOAD_BYTES / 1024 / 1024} MB)"
        }
        val file = resolve(projectName, relativePath, allowMissing = true)
        require(!file.isDirectory) { "Target is a directory: ${displayPath(projectName, relativePath)}" }
        WorkspaceAtomicWriter.write(file) { it.writeBytes(bytes) }
    }

    suspend fun createFile(projectName: String, relativePath: String): AppResult<Unit> = ioResult("Failed to create file") {
        val file = resolve(projectName, relativePath, allowMissing = true)
        check(!file.exists()) { "File already exists: ${file.name}" }
        file.parentFile?.mkdirs()
        check(file.createNewFile()) { "Unable to create file" }
    }

    suspend fun createDirectory(projectName: String, relativePath: String): AppResult<Unit> = ioResult("Failed to create directory") {
        val directory = resolve(projectName, relativePath, allowMissing = true)
        check(!directory.exists()) { "Directory already exists: ${directory.name}" }
        check(directory.mkdirs()) { "Unable to create directory" }
    }

    suspend fun renameItem(projectName: String, oldRelativePath: String, newName: String): AppResult<Unit> = ioResult("Rename failed") {
        val safeName = newName.trim()
        require(safeName.isNotBlank() && safeName !in setOf(".", "..") && '/' !in safeName && '\\' !in safeName) { "Invalid new name" }
        val file = resolve(projectName, oldRelativePath)
        val root = projectRoot(projectName).canonicalFile
        check(file.canonicalFile != root) { "Cannot rename the Workspace root directory via this interface" }
        val target = File(file.parentFile, safeName)
        require(isInside(root, target.canonicalFile)) { "Rename target path out of bounds" }
        check(!target.exists()) { "Target already exists: $safeName" }
        check(file.renameTo(target)) { "Rename failed" }
    }

    suspend fun deleteItem(projectName: String, relativePath: String): AppResult<Unit> = ioResult("Delete failed") {
        val file = resolve(projectName, relativePath)
        check(file.canonicalFile != projectRoot(projectName).canonicalFile) { "Cannot delete the Workspace root directory via this interface" }
        if (file.isDirectory) SafeFileTree.delete(file) else check(file.delete()) { "Failed to delete file" }
    }

    private suspend fun projectRoot(projectName: String): File {
        if (projectName == "sdcard") File("/storage/emulated/0").takeIf { it.exists() }?.let { return it }
        require(isValidProjectName(projectName)) { "Invalid project name: $projectName" }
        val entity = workspaceRepository.findByName(projectName) ?: error("Project does not exist: $projectName")
        return File(entity.path).also { check(it.isDirectory) { "Linked directory does not exist: $projectName" } }
    }

    private suspend fun resolve(projectName: String, relativePath: String, allowMissing: Boolean = false): File {
        val root = projectRoot(projectName)
        val trimmed = relativePath.trim().removePrefix("/workspace/$projectName").removePrefix("/sdcard").removePrefix("/")
        val segments = trimmed.split('/', '\\').filter { it.isNotEmpty() && it != "." }
        require(segments.none { it == ".." }) { "Path contains out-of-bounds operator (..)" }
        val candidate = segments.fold(root) { parent, segment -> File(parent, segment) }
        val canonical = candidate.canonicalFile
        require(isInside(root.canonicalFile, canonical)) { "Path out of bounds: $relativePath" }
        if (!allowMissing) require(candidate.exists()) { "Target does not exist: ${displayPath(projectName, relativePath)}" }
        return candidate
    }

    private suspend fun displayPath(projectName: String, relativePath: String): String =
        if (projectName == "sdcard") "/sdcard/${relativePath.trimStart('/')}"
        else "${linuxPathFor(projectRoot(projectName))}/${relativePath.trimStart('/')}"

    private fun linuxPathFor(directory: File): String {
        val canonical = directory.canonicalFile
        val internal = pathManager.workspaceDir.canonicalFile
        val shared = WorkspaceManager.SHARED_STORAGE_ROOT.canonicalFile
        return when {
            isInside(internal, canonical) -> "/workspace/${canonical.toRelativeString(internal).replace(File.separatorChar, '/')}"
            isInside(shared, canonical) -> "/sdcard/${canonical.toRelativeString(shared).replace(File.separatorChar, '/')}"
            else -> error("Directory is not within a linkable space")
        }.trimEnd('/')
    }

    private fun isInside(root: File, candidate: File): Boolean =
        candidate == root || candidate.absolutePath.startsWith(root.absolutePath + File.separator)

    private fun isValidProjectName(name: String): Boolean = name.isNotEmpty() &&
        name.length <= WorkspaceManager.MAX_PROJECT_NAME_LENGTH && name.first().isLetterOrDigit() &&
        name.drop(1).all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }

    private suspend fun <T> ioResult(fallback: String, block: suspend () -> T): AppResult<T> = withContext(Dispatchers.IO) {
        try {
            AppResult.Success(block())
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            if (throwable is FileWriteConflictException) {
                AppResult.Failure(AppError(ErrorCode.CONFLICT, throwable.message ?: fallback))
            } else {
                AppResult.Failure(AppError(ErrorCode.IO, throwable.message ?: fallback, throwable))
            }
        }
    }

    companion object {
        /** WebChat 上传单文件上限；服务端请求体预读进内存，更大文件走 FTP。 */
        const val MAX_UPLOAD_BYTES = 32 * 1024 * 1024
    }
}

/** 文件分类结果：编辑器只能处理 [binary] 为假的内容。 */
data class WorkspaceFileInspection(
    val relativePath: String,
    val sizeBytes: Long,
    val binary: Boolean,
    val extension: String,
)
