package top.wkbin.taixu.harness

import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.wkbin.taixu.core.common.result.AppError
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.core.common.result.ErrorCode
import top.wkbin.taixu.harness.core.ToolBackend
import top.wkbin.taixu.harness.environment.SessionExecutionEnvironments
import top.wkbin.taixu.harness.text.HashlineEditArgs
import top.wkbin.taixu.harness.text.HashlineEditStats
import top.wkbin.taixu.harness.text.HashlinePolicy
import top.wkbin.taixu.harness.text.UnifiedDiffGenerator
import top.wkbin.taixu.harness.text.WorkspaceReadSelectors
import top.wkbin.taixu.runtime.environment.FileFingerprint
import top.wkbin.taixu.runtime.environment.HashlineAnchors
import top.wkbin.taixu.runtime.environment.WorkspaceEditOutcome

data class WorkspaceToolRequest(
    val tool: HarnessTool,
    val args: JsonObject,
    val sessionId: String,
    val workspace: String,
    /** Trusted pipeline callback, applied to whole matching lines before excerpts are cut. */
    val redactSearchLine: (String) -> String = { it },
)

data class WorkspaceToolOutcome(
    val success: Boolean,
    val output: String,
    val metadata: Map<String, String> = emptyMap(),
)

/** File-tool semantics independent of the concrete filesystem, still inside ToolExecutor policy. */
class WorkspaceToolBackend(
    private val operationsFor: (String) -> WorkspaceToolOperations,
    private val snapshots: WorkspaceMutationSnapshots = WorkspaceMutationSnapshots(),
    private val imagePayload: (String) -> String = ImagePayloadCompressor::downscaleDataUrl,
    private val environments: SessionExecutionEnvironments? = null,
    private val hashlinePolicy: suspend () -> HashlinePolicy = { HashlinePolicy.DEFAULT },
    private val fileRegistrar: WorkspaceFileRegistrar? = null,
) : ToolBackend<WorkspaceToolRequest, WorkspaceToolOutcome> {
    override suspend fun execute(request: WorkspaceToolRequest): WorkspaceToolOutcome {
        currentCoroutineContext().ensureActive()
        val operations = environments?.environment(request.sessionId, request.workspace)?.files ?: operationsFor(request.workspace)
        val path = JsonArgs.requireString(request.args, "path")
        var beforeText: String? = null
        val outcome = when (request.tool) {
            HarnessTool.READ -> if ("expected_sha256" in request.args) ArtifactReadVerifier.read(operations, path, request.args) {
                read(operations, path, request.args, request.workspace, request.redactSearchLine)
            } else read(operations, path, request.args, request.workspace, request.redactSearchLine)
            HarnessTool.WRITE -> {
                val content = JsonArgs.requireString(request.args, "content", allowBlank = true)
                beforeText = ArtifactTextSnapshot.before(operations, path)
                snapshots.before(request.sessionId, operations, path, request.workspace)
                currentCoroutineContext().ensureActive()
                val written = operations.write(path, content)
                currentCoroutineContext().ensureActive()
                if (written is AppResult.Success) snapshots.after(request.sessionId, operations, path, content, request.workspace)
                written.output("Wrote $path\nDIFF_STAT: +${content.lines().size} -0", "write")
            }
            HarnessTool.EDIT -> edit(operations, path, request) {
                beforeText = ArtifactTextSnapshot.before(operations, path)
            }
            else -> throw IllegalArgumentException("Unsupported workspace tool: ${request.tool}")
        }
        currentCoroutineContext().ensureActive()
        return if (outcome.success && request.tool in setOf(HarnessTool.WRITE, HarnessTool.EDIT)) {
            val relative = ToolFileArtifacts.relativePath(path, request.workspace)
            val fingerprint = try { operations.fingerprint(path).getOrNull() }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            fileRegistrar?.recordWrite(
                workspace = request.workspace, path = relative ?: path, sessionId = request.sessionId,
                originTool = HarnessApiMapper.apiName(request.tool),
                lifecycleHint = request.args["lifecycle"]?.jsonPrimitive?.content,
                purpose = request.args["purpose"]?.jsonPrimitive?.content.orEmpty(),
                sha256 = fingerprint?.sha256, sizeBytes = fingerprint?.bytes ?: 0L,
            )
            val artifacts = if (relative != null && fingerprint != null) listOf(
                ToolFileArtifacts.observation(relative, fingerprint,
                    if (request.tool == HarnessTool.WRITE) FileArtifactOrigin.AFTER_WRITE else FileArtifactOrigin.AFTER_EDIT,
                    System.currentTimeMillis()).copy(lineChanges = ArtifactTextSnapshot.changes(operations, path, beforeText,
                        if (request.tool == HarnessTool.WRITE) JsonArgs.requireString(request.args, "content", allowBlank = true) else null)),
            ) else emptyList()
            if (artifacts.isEmpty()) outcome else outcome.copy(
                metadata = outcome.metadata + (ToolFileArtifacts.METADATA_KEY to ToolFileArtifacts.encode(artifacts)),
            )
        } else outcome
    }

    private suspend fun read(operations: WorkspaceToolOperations, path: String, args: JsonObject, workspace: String, redactSearchLine: (String) -> String): WorkspaceToolOutcome {
        if ("query" in args) {
            val query = JsonArgs.requireString(args, "query")
            require("offset" !in args && "limit" !in args) { "Search query cannot be combined with read pagination offset/limit" }
            val maxResults = JsonArgs.optionalLong(args, "max_results", 50, 1, 100).toInt()
            return operations.search(path, query, maxResults, redactSearchLine).output(actionName = "search")
        }
        require("max_results" !in args) { "max_results only applies to query search" }
        val mime = imageMime(WorkspaceReadSelectors.splitPathOnly(path))
        if (mime == null) {
            val anchors = args["anchors"]?.jsonPrimitive?.content?.trim()?.toBooleanStrictOrNull()
                ?: hashlinePolicy().readAnchorsDefault
            val resolvedSelector = WorkspaceReadSelectors.resolve(operations, path, args)
            if (resolvedSelector != null) {
                return WorkspaceReadSelectors.execute(operations, resolvedSelector, anchors).output(actionName = "read")
            }
            val offset = args["offset"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()
            val limit = args["limit"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()
            return operations.read(path, offset, limit, anchors).output(actionName = "read")
        }
        return when (val bytes = operations.readRawBytes(path)) {
            is AppResult.Success -> {
                currentCoroutineContext().ensureActive()
                val base64 = Base64.getEncoder().encodeToString(bytes.data)
                val relative = ToolFileArtifacts.relativePath(path, workspace)
                val digest = MessageDigest.getInstance("SHA-256").digest(bytes.data).joinToString("") { "%02x".format(it) }
                val snapshots = relative?.let { listOf(ToolFileArtifacts.observation(it, FileFingerprint(digest, bytes.data.size.toLong()),
                    FileArtifactOrigin.IMAGE_READ, System.currentTimeMillis())) }.orEmpty()
                WorkspaceToolOutcome(
                    true, "Read image file $path (${bytes.data.size} bytes, $mime)." +
                        "The image is provided as a multimodal attachment with this Tool result." +
                        "If this is a virtual screen screenshot, use 0–1000 relative positions for tap coordinates, not pixels on the image." +
                        "If the current model doesn't support vision, describe the image content via text/scripts instead.",
                    mapOf("image_payload" to imagePayload("data:$mime;base64,$base64"),
                        ToolFileArtifacts.METADATA_KEY to ToolFileArtifacts.encode(snapshots, snapshots.isNotEmpty() && bytes.data.isNotEmpty())),
                )
            }
            is AppResult.Failure -> bytes.output(actionName = "read")
        }
    }

    private suspend fun edit(
        operations: WorkspaceToolOperations,
        path: String,
        request: WorkspaceToolRequest,
        captureBefore: suspend () -> Unit,
    ): WorkspaceToolOutcome {
        val args = request.args
        val hashline = HashlineEditArgs.hasOps(args)
        val legacy = HashlineEditArgs.hasLegacy(args)
        if (hashline && legacy) {
            return WorkspaceToolOutcome(
                false,
                "edit cannot use both ops and oldText/newText (HASHLINE_MIXED_MODE). Keep only one edit form.",
                mapOf("hashline_error" to "HASHLINE_MIXED_MODE"),
            )
        }
        if (!hashline && !legacy) {
            return WorkspaceToolOutcome(
                false,
                "edit requires ops or oldText/newText.",
                mapOf("hashline_error" to "HASHLINE_MISSING_ARGS"),
            )
        }
        if (hashline && HashlineEditArgs.opCount(args) <= 0) {
            return WorkspaceToolOutcome(
                false,
                "ops cannot be empty (HASHLINE_EMPTY_OPS).",
                mapOf("hashline_error" to "HASHLINE_EMPTY_OPS"),
            )
        }
        val policy = hashlinePolicy()
        if (hashline && !policy.editOpsEnabled) {
            HashlineEditStats.recordOpsDisabled()
            return WorkspaceToolOutcome(
                false,
                "Hashline ops editing is disabled (agent.hashline.editOpsEnabled=false). Use oldText/newText instead, or enable it in Settings.",
                mapOf("hashline_error" to "HASHLINE_OPS_DISABLED"),
            )
        }
        if (legacy && !policy.legacyEditEnabled) {
            HashlineEditStats.recordLegacyDisabled()
            return WorkspaceToolOutcome(
                false,
                "Legacy oldText/newText editing is disabled (agent.hashline.legacyEditEnabled=false). First read to get n:h anchors, then edit with ops.",
                mapOf("hashline_error" to "HASHLINE_LEGACY_DISABLED"),
            )
        }
        captureBefore()
        snapshots.before(request.sessionId, operations, path, request.workspace)
        currentCoroutineContext().ensureActive()
        val edited = if (hashline) {
            editHashline(operations, path, args)
        } else {
            operations.editDetailed(
                path,
                JsonArgs.requireString(args, "oldText"),
                JsonArgs.requireString(args, "newText"),
            )
        }
        currentCoroutineContext().ensureActive()
        return when (edited) {
            is AppResult.Success -> {
                snapshots.after(request.sessionId, operations, path, null, request.workspace)
                if (hashline) HashlineEditStats.recordOpsSuccess() else HashlineEditStats.recordLegacySuccess()
                val diffStat = if (hashline) {
                    "DIFF_STAT: +${edited.data.linesAdded} -${edited.data.linesRemoved}"
                } else {
                    val oldText = JsonArgs.requireString(args, "oldText")
                    val newText = JsonArgs.requireString(args, "newText")
                    "DIFF_STAT: +${newText.lines().size} -${oldText.lines().size}"
                }
                val summary = if (hashline) {
                    "Modified $path (match strategy: ${edited.data.strategy}, ops ${edited.data.replacements}, replaced range ${edited.data.linesRemoved} lines)"
                } else {
                    "Modified $path (match strategy: ${edited.data.strategy}, ${edited.data.replacements} replacements)"
                }
                val metadata = buildMap {
                    put("strategy", edited.data.strategy)
                    if (hashline) put("hashline_ops", edited.data.replacements.toString())
                    edited.data.diff?.let { put("diff", it) }
                }
                WorkspaceToolOutcome(true, "$summary\n$diffStat", metadata)
            }
            is AppResult.Failure -> {
                if (hashline) {
                    val cause = edited.error.cause
                    if (cause is HashlineAnchors.ApplyException.Stale) HashlineEditStats.recordOpsStale()
                    else HashlineEditStats.recordOpsOtherFailure()
                    val code = when (cause) {
                        is HashlineAnchors.ApplyException.Stale -> "HASHLINE_STALE"
                        is HashlineAnchors.ApplyException.BadAnchor -> "HASHLINE_BAD_ANCHOR"
                        is HashlineAnchors.ApplyException.Overlap -> "HASHLINE_OVERLAP"
                        is HashlineAnchors.ApplyException.Invalid -> "HASHLINE_INVALID"
                        else -> "HASHLINE_FAILURE"
                    }
                    val base = edited.output(actionName = "hashline")
                    val withPathHint = if (cause is HashlineAnchors.ApplyException.Stale) {
                        base.copy(
                            output = base.output.trimEnd() +
                                "\nPlease re-run read(\"$path\", offset=1, limit=80) to get new anchors before edit; do not retry the same spot with a guessed oldText.",
                        )
                    } else {
                        base
                    }
                    withPathHint.copy(metadata = withPathHint.metadata + ("hashline_error" to code))
                } else {
                    HashlineEditStats.recordLegacyFailure()
                    edited.output(actionName = "edit")
                }
            }
        }
    }

    private suspend fun editHashline(
        operations: WorkspaceToolOperations,
        path: String,
        args: JsonObject,
    ): AppResult<WorkspaceEditOutcome> {
        val ops = try {
            HashlineEditArgs.parseOps(args)
        } catch (error: IllegalArgumentException) {
            return AppResult.Failure(
                AppError(
                    ErrorCode.IO,
                    error.message ?: "Invalid ops parameter",
                    HashlineAnchors.ApplyException.Invalid(error.message ?: "Invalid ops parameter"),
                ),
            )
        }
        return when (val before = operations.readTextForEdit(path)) {
            is AppResult.Failure -> before
            is AppResult.Success -> try {
                val applied = HashlineAnchors.apply(before.data, ops)
                when (val written = operations.write(path, applied.updated)) {
                    is AppResult.Failure -> written
                    is AppResult.Success -> AppResult.Success(
                        WorkspaceEditOutcome(
                            strategy = "hashline",
                            replacements = applied.operations,
                            diff = UnifiedDiffGenerator.diff(
                                before.data,
                                applied.updated,
                                path.trim().trimStart('/'),
                            ),
                            linesAdded = applied.linesAdded,
                            linesRemoved = applied.linesRemoved,
                        ),
                    )
                }
            } catch (error: HashlineAnchors.ApplyException) {
                AppResult.Failure(AppError(ErrorCode.IO, error.message ?: "hashline edit failed", error))
            }
        }
    }

    private fun AppResult<*>.output(successMessage: String = "", actionName: String): WorkspaceToolOutcome = when (this) {
        is AppResult.Success -> WorkspaceToolOutcome(true, successMessage.ifBlank { data.toString() })
        is AppResult.Failure -> {
            val hint = when (actionName) {
                "edit" -> "\n\n[Text replacement failure: reflection and correction required]\nNo unique match for oldText was found in the target file. Immediately call read to view the file's latest actual content and line numbers, get the exact matching content, then issue edit again. Never guess blindly or repeat the same content!"
                "hashline" -> "\n\n[Hashline edit failure: reflection and correction required]\nThe anchors may be stale or the ops invalid. Re-read to get the latest n:h anchors before edit; do not retry the same spot with a guessed oldText."
                "read" -> "\n\n[File read failure: reflection and correction required]\nUnable to read the file at the specified path. Call base to run ls or find to determine the file's real path; never blindly repeat a wrong path!"
                else -> ""
            }
            WorkspaceToolOutcome(false, error.message + hint)
        }
    }

    private fun imageMime(path: String): String? = when (path.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "ico" -> "image/x-icon"
        else -> null
    }
}
