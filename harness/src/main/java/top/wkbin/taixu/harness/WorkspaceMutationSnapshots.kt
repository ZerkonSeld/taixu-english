package top.wkbin.taixu.harness

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import top.wkbin.taixu.harness.checkpoint.CheckpointStore
import top.wkbin.taixu.harness.events.HarnessEvent
import top.wkbin.taixu.harness.events.HarnessEventBus

/** Shared pre/post-image bookkeeping for workspace backends and downloads. */
class WorkspaceMutationSnapshots(
    private val store: CheckpointStore? = null,
    private val events: HarnessEventBus? = null,
) {
    internal fun checkpointPath(path: String, workspace: String): String {
        val segments = path.trim().replace('\\', '/')
        val resolver = HarnessPathResolver()
        val base = resolver.resolveWorkingDirectory(null, workspace.ifBlank { "/workspace" })
        if (segments.startsWith('/')) {
            val resolved = resolver.resolveAbsolutePath(segments, base)
            return if (resolved.startsWith("$base/")) resolved.removePrefix("$base/") else resolved
        }
        val stack = ArrayDeque<String>()
        for (segment in segments.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty() && stack.last() != "..") stack.removeLast() else stack.addLast("..")
                else -> stack.addLast(segment)
            }
        }
        return stack.joinToString("/")
    }

    suspend fun before(sessionId: String, operations: WorkspaceToolOperations, path: String, workspace: String = "") {
        val normalized = checkpointPath(path, workspace)
        val size = operations.fileSizeOrNull(path)
        currentCoroutineContext().ensureActive()
        if (size != null && size > CheckpointStore.SNAPSHOT_MAX_BYTES) {
            events?.emit(HarnessEvent.RecoveryApplied(
                sessionId = sessionId, timestamp = System.currentTimeMillis(), operationId = null,
                outcome = "checkpoint_incomplete",
                detail = "File $normalized exceeds ${CheckpointStore.SNAPSHOT_MAX_BYTES} bytes, so a full pre-turn snapshot cannot be captured; rewind for this turn cannot guarantee restoring this file.",
            ))
            return
        }
        if (store != null) {
            val content = operations.previewOrNull(path)
            currentCoroutineContext().ensureActive()
            store.capture(sessionId, normalized, content)
        }
        currentCoroutineContext().ensureActive()
    }

    suspend fun after(sessionId: String, operations: WorkspaceToolOperations, path: String, knownContent: String?, workspace: String = "") {
        if (sessionId.isBlank()) return
        val checkpointStore = store ?: return
        val normalized = checkpointPath(path, workspace)
        val size = operations.fileSizeOrNull(path)
        currentCoroutineContext().ensureActive()
        if (size == null || size > CheckpointStore.SNAPSHOT_MAX_BYTES) return
        val content = knownContent ?: operations.previewOrNull(path)
        currentCoroutineContext().ensureActive()
        if (content != null) checkpointStore.captureAfterImage(sessionId, normalized, content)
    }
}
