package top.wkbin.taixu.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.datastore.TwinPhonePipMode
import top.wkbin.taixu.ui.components.RuntimeActionRow
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeRadioPreference
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun PhoneControlToolsSection(
    virtualDisplayEnabled: Boolean,
    onToggleVirtualDisplay: (Boolean) -> Unit,
    pipMode: TwinPhonePipMode,
    onSelectPipMode: (TwinPhonePipMode) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var showTrajectoryViewer by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RuntimeSectionTitle("Virtual Screen Clone & File Diagnostics")
        RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
            ToggleRow(
                icon = RuntimeIconName.Phone,
                title = "Enable Virtual Screen Clone",
                subtitle = "When off, hides the \"Clone\" toggle at the top of the chat page, does not start the virtual screen service, and disables virtual screen tools",
                checked = virtualDisplayEnabled,
                change = onToggleVirtualDisplay,
            )
        }
        if (virtualDisplayEnabled) {
            RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            RuntimeRadioPreference(
                title = "Always Enable Picture-in-Picture",
                summary = "Automatically shrink to a system mini window when leaving TaiXu while on the Clone page or while a task is running",
                selected = pipMode == TwinPhonePipMode.ALWAYS,
                onClick = { onSelectPipMode(TwinPhonePipMode.ALWAYS) },
            )
            RuntimeRadioPreference(
                title = "Only During Tasks (Recommended)",
                summary = "Enter picture-in-picture only while a phone task is running or the mini window is pinned",
                selected = pipMode == TwinPhonePipMode.TASK_ONLY,
                onClick = { onSelectPipMode(TwinPhonePipMode.TASK_ONLY) },
            )
            RuntimeRadioPreference(
                title = "Disable Picture-in-Picture",
                summary = "Do not shrink to a picture-in-picture window when leaving TaiXu",
                selected = pipMode == TwinPhonePipMode.OFF,
                onClick = { onSelectPipMode(TwinPhonePipMode.OFF) },
            )
        }
        }
        RuntimeCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Manage Workspace, clone operation traces and Runtime logs: browse the mounted directory directly in the system \"Files\" app, or package recent traces and logs for troubleshooting.",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                )
                RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                    RuntimeOutlinedButton(
                        onClick = { showTrajectoryViewer = true },
                    ) {
                        Text("View Traces")
                    }
                    RuntimeOutlinedButton(
                        onClick = { openTaiXuDocumentsManager(context) },
                    ) {
                        Text("Manage Files")
                    }
                    RuntimeOutlinedButton(
                        enabled = !exporting,
                        onClick = {
                            if (exporting) return@RuntimeOutlinedButton
                            exporting = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    PhoneDiagnosticsPackager.packageDiagnostics(
                                        filesDir = context.filesDir,
                                        cacheDir = context.cacheDir,
                                    )
                                }
                                exporting = false
                                result.onSuccess { zip ->
                                    shareDiagnosticsArchive(context, zip)
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "No traces or logs to export",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    ) {
                        Text(if (exporting) "Packaging…" else "Export Traces & Logs")
                    }
                }
            }
        }
    }

    if (showTrajectoryViewer) {
        PhoneTrajectoryViewerDialog(onDismiss = { showTrajectoryViewer = false })
    }
}

private fun openTaiXuDocumentsManager(context: Context) {
    val rootUri = DocumentsContract.buildRootUri("${context.packageName}.documents", "taixu_root")
    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(rootUri, DocumentsContract.Document.MIME_TYPE_DIR)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val launched = runCatching { context.startActivity(viewIntent) }.isSuccess
    if (!launched) {
        val treeIntent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, rootUri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackOk = runCatching { context.startActivity(treeIntent) }.isSuccess
        if (!fallbackOk) {
            Toast.makeText(context, "No system file manager with SAF support found", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun shareDiagnosticsArchive(context: Context, zipFile: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "TaiXu Clone Traces & Runtime Logs")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(shareIntent, "Share Clone Traces & Logs").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
        .onFailure { Toast.makeText(context, "Unable to open system share sheet", Toast.LENGTH_SHORT).show() }
}

internal object PhoneDiagnosticsPackager {
    private const val MAX_TRAJECTORY_FILES = 10
    private const val MAX_LOG_TAIL_BYTES = 2 * 1024 * 1024

    fun packageDiagnostics(filesDir: File, cacheDir: File): Result<File> = runCatching {
        val logFile = File(filesDir, "linux-runtime/logs/runtime.log").takeIf { it.isFile && it.length() > 0L }
        val trajDir = File(filesDir, "phone-trajectories")
        val trajectories = if (trajDir.isDirectory) {
            trajDir.walkTopDown()
                .filter { it.isFile && it.extension == "jsonl" }
                .sortedByDescending { it.lastModified() }
                .take(MAX_TRAJECTORY_FILES)
                .toList()
        } else {
            emptyList()
        }
        check(logFile != null || trajectories.isNotEmpty()) { "No clone traces or runtime logs to export" }

        val exportDir = File(cacheDir, "exports").apply { mkdirs() }
        exportDir.listFiles().orEmpty()
            .filter { it.isFile && it.name.startsWith("taixu-phone-diag-") }
            .sortedByDescending { it.lastModified() }
            .drop(4)
            .forEach { it.delete() }

        val outFile = File(exportDir, "taixu-phone-diag-${System.currentTimeMillis()}.zip")
        ZipOutputStream(outFile.outputStream().buffered()).use { zip ->
            if (logFile != null) {
                zip.putNextEntry(ZipEntry("logs/runtime.log"))
                val bytes = readBoundedTail(logFile, MAX_LOG_TAIL_BYTES)
                zip.write(bytes)
                zip.closeEntry()
            }
            trajectories.forEach { trace ->
                val rel = trace.relativeTo(trajDir).invariantSeparatorsPath
                zip.putNextEntry(ZipEntry("trajectories/$rel"))
                trace.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        outFile
    }

    private fun readBoundedTail(file: File, maxBytes: Int): ByteArray {
        val len = file.length()
        if (len <= maxBytes) return file.readBytes()
        return java.io.RandomAccessFile(file, "r").use { raf ->
            raf.seek(len - maxBytes)
            ByteArray(maxBytes).also { raf.readFully(it) }
        }
    }
}
