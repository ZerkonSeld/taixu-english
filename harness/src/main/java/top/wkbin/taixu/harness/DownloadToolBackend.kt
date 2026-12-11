package top.wkbin.taixu.harness

import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.network.FileDownloader
import top.wkbin.taixu.core.model.WorkspaceFileCategory
import top.wkbin.taixu.harness.core.ToolBackend
import top.wkbin.taixu.harness.environment.LocalExecutionDownloads
import top.wkbin.taixu.harness.environment.SessionExecutionEnvironments
import top.wkbin.taixu.runtime.environment.ExecutionDownloadEvent
import top.wkbin.taixu.runtime.environment.ExecutionDownloadRequest
import top.wkbin.taixu.runtime.environment.ExecutionDownloads
import top.wkbin.taixu.runtime.environment.FileFingerprint
import top.wkbin.taixu.runtime.environment.MAX_FILE_FINGERPRINT_BYTES
import java.util.Locale

data class DownloadToolRequest(
    val args: JsonObject,
    val sessionId: String,
    val workspace: String,
    val progressReporter: (suspend (String) -> Unit)?,
    val metadata: MutableMap<String, String>? = null,
)

/**
 * Agent 工具后端：HTTPS 文件下载（download 工具）。
 *
 * 职责边界：
 * - 调用当前环境下载接口（ExecutionDownloads）、上报进度并解释下载校验结果。
 * - 输出截断、脱敏等横切关注点由 ToolExecutor 管道层处理。
 */
class DownloadToolBackend(
    private val fileDownloader: FileDownloader,
    private val fileAccess: WorkspaceFileAccess,
    private val mutationSnapshots: WorkspaceMutationSnapshots,
    private val environments: SessionExecutionEnvironments? = null,
    private val fileRegistrar: WorkspaceFileRegistrar? = null,
) : ToolBackend<DownloadToolRequest, Pair<Boolean, String>> {

    override suspend fun execute(request: DownloadToolRequest): Pair<Boolean, String> {
        val environment = environments?.environment(request.sessionId, request.workspace)
        val activeFileAccess = environment?.files
            ?: if (request.workspace.isNotBlank()) fileAccess.withBase(request.workspace) else fileAccess
        val downloads = if (environment != null) environment.downloads
            ?: return false to "The current execution environment provides no download adapter; download with base in that environment."
        else LocalExecutionDownloads(fileDownloader, fileAccess.withBase(request.workspace))
        if (request.args["destination"]?.jsonPrimitive?.content?.trim()?.isNotBlank() == true) {
            mutationSnapshots.before(request.sessionId, activeFileAccess, JsonArgs.requireString(request.args, "destination"), request.workspace)
        }
        val outcome = executeDownload(request.args, downloads, request.progressReporter, request.metadata, environment?.logicalWorkspace ?: request.workspace)
        if (outcome.first) {
            val destination = JsonArgs.requireString(request.args, "destination")
            fileRegistrar?.recordArtifact(
                workspace = request.workspace, path = destination, sessionId = request.sessionId,
                originTool = "download", category = WorkspaceFileCategory.DOWNLOAD,
                purpose = "HTTPS download: ${request.args["url"]?.jsonPrimitive?.content.orEmpty().take(160)}",
                sizeBytes = activeFileAccess.fileSizeOrNull(destination) ?: 0L,
            )
        }
        return outcome
    }

    private suspend fun executeDownload(
        args: JsonObject,
        downloads: ExecutionDownloads,
        progressReporter: (suspend (String) -> Unit)?,
        metadata: MutableMap<String, String>?,
        workspace: String,
    ): Pair<Boolean, String> {
        val url = JsonArgs.requireString(args, "url")
        require(url.startsWith("https://", ignoreCase = true)) { "Download URL must use HTTPS" }
        val destinationPath = JsonArgs.requireString(args, "destination")
        val sha256 = args["sha256"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
        val maxAttempts = JsonArgs.optionalLong(args, "max_attempts", DEFAULT_DOWNLOAD_ATTEMPTS, 1L, MAX_DOWNLOAD_ATTEMPTS).toInt()
        val maxBytes = JsonArgs.optionalLong(args, "max_bytes", DEFAULT_DOWNLOAD_MAX_BYTES, 1L, MAX_DOWNLOAD_MAX_BYTES)
        var latestProgress: ExecutionDownloadEvent.Progress? = null
        var completed: ExecutionDownloadEvent.Completed? = null
        val startedAt = System.currentTimeMillis()
        var lastReportedAt = 0L
        downloads.download(
            ExecutionDownloadRequest(
                url = url,
                destination = destinationPath,
                sha256 = sha256,
                maxAttempts = maxAttempts,
                maxBytes = maxBytes,
            ),
        ).collect { event ->
            when (event) {
                is ExecutionDownloadEvent.Progress -> {
                    latestProgress = event
                    val now = System.currentTimeMillis()
                    if (progressReporter != null && (now - lastReportedAt >= PROGRESS_REPORT_INTERVAL_MS || event.totalBytes != null && event.downloadedBytes == event.totalBytes)) {
                        lastReportedAt = now
                        progressReporter(formatDownloadProgress(event, startedAt))
                    }
                }
                ExecutionDownloadEvent.Verifying -> {
                    progressReporter?.invoke("Verifying downloaded file SHA-256…")
                }
                is ExecutionDownloadEvent.Completed -> completed = event
                ExecutionDownloadEvent.Started -> Unit
            }
        }
        val result = completed ?: return false to "Downloader did not confirm the download completed."
        require(result.sizeBytes in 0L..maxBytes) { "Downloaded file exceeds the size limit" }
        require(sha256 == null || result.checksumVerified) { "Downloader did not confirm SHA-256 verification succeeded" }
        val size = result.sizeBytes
        if (!result.validImage) {
            return false to buildString {
                append("Download failed: the target should be an image, but the content is not a valid image format (JPEG/PNG/GIF/WebP/BMP).")
                append("\nSource: ").append(url)
                append("\nSize: ").append(size).append(" bytes")
                append("\nCommon causes: the image host's anti-scraping/hotlink protection returned a placeholder or error page, or the link has expired.")
                append("\nSuggestion: switch the image source (different site/domain) or retry later; do not retry the same URL unchanged.")
            }
        }
        val duplicateOf = result.duplicateOf
        val path = ToolFileArtifacts.relativePath(destinationPath, workspace)
        val digest = result.sha256?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
        val artifacts = if (path != null && digest != null && result.sizeBytes in 1..MAX_FILE_FINGERPRINT_BYTES)
            listOf(ToolFileArtifacts.observation(path, FileFingerprint(digest, result.sizeBytes),
                FileArtifactOrigin.AFTER_DOWNLOAD, System.currentTimeMillis())) else emptyList()
        metadata?.set(ToolFileArtifacts.METADATA_KEY, ToolFileArtifacts.encode(artifacts, artifacts.isNotEmpty()))
        val body = buildString {
            append("Download complete: ").append(destinationPath)
            append("\nSize: ").append(size).append(" bytes")
            latestProgress?.totalBytes?.let { append(" / ").append(it).append(" bytes") }
            append("\nFeatures: HTTPS, HTTP Range resume, automatic retry (up to ").append(maxAttempts).append(" times)")
            if (result.checksumVerified) append("\nSHA-256: verified")
            append("\nNote: the current downloader resumes over a single connection; it is not a multi-threaded chunked download.")
            if (duplicateOf != null) {
                append("\n\nWarning: this download is identical to the existing workspace file ").append(duplicateOf)
                append(" (same SHA-256), likely an anti-scraping placeholder from the image host. Switch the image source immediately (different site/domain), ")
                append("do not keep downloading from the same image host at high frequency, and do not re-download the same URL.")
            }
        }
        return true to body
    }

    private fun formatDownloadProgress(event: ExecutionDownloadEvent.Progress, startedAt: Long): String {
        val elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        val speed = event.downloadedBytes * 1000L / elapsedMs
        val downloaded = formatBytes(event.downloadedBytes)
        val total = event.totalBytes?.let(::formatBytes)
        val percent = event.totalBytes?.takeIf { it > 0L }?.let { event.downloadedBytes * 100 / it }
        return buildString {
            append("Downloading: ").append(downloaded)
            if (total != null) {
                append(" / ").append(total)
                percent?.let { append(" (").append(it.coerceIn(0L, 100L)).append("%)") }
            }
            append(" · ").append(formatBytes(speed)).append("/s")
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KiB", "MiB", "GiB", "TiB")
        var value = bytes.toDouble()
        var index = -1
        while (value >= 1024.0 && index < units.lastIndex) {
            value /= 1024.0
            index += 1
        }
        return if (value >= 100 || value % 1.0 == 0.0) "${value.toInt()} ${units[index]}" else "${"%.1f".format(
            Locale.US, value)} ${units[index]}"
    }

    companion object {
        const val DEFAULT_DOWNLOAD_ATTEMPTS = 3L
        const val MAX_DOWNLOAD_ATTEMPTS = 10L
        const val DEFAULT_DOWNLOAD_MAX_BYTES = 1024L * 1024L * 1024L
        const val MAX_DOWNLOAD_MAX_BYTES = 4L * 1024L * 1024L * 1024L
        const val PROGRESS_REPORT_INTERVAL_MS = 250L
    }
}
