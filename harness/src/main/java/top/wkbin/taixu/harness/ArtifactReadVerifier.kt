package top.wkbin.taixu.harness

import kotlinx.serialization.json.JsonObject
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.runtime.environment.ExecutionFiles
import top.wkbin.taixu.runtime.environment.ExecutionArtifacts

/** Verification stays in the selected execution world; never reads a host-side substitute. */
internal object ArtifactReadVerifier {
    suspend fun read(files: ExecutionFiles, path: String, args: JsonObject,
        perform: suspend () -> WorkspaceToolOutcome): WorkspaceToolOutcome {
        val expected = JsonArgs.requireString(args, "expected_sha256")
        require(expected.matches(Regex("[a-f0-9]{64}"))) { "expected_sha256 must be 64 lowercase hex characters" }
        require("query" !in args) { "Artifact integrity verification cannot be combined with query search" }
        val before = files.fingerprint(path, ExecutionArtifacts.MAX_ARTIFACT_BYTES.toLong())
        if (before !is AppResult.Success) return unavailable()
        if (before.data.sha256 != expected) return changed()
        val outcome = perform()
        if (!outcome.success) return unavailable()
        val after = files.fingerprint(path, ExecutionArtifacts.MAX_ARTIFACT_BYTES.toLong())
        if (after !is AppResult.Success) return unavailable()
        if (after.data != before.data) return changed()
        return outcome.copy(output = outcome.output + "\n[artifact_status=VERIFIED: fingerprints matched before and after this read; this does not mean the original output is complete, nor that it will remain available]")
    }

    private fun unavailable() = WorkspaceToolOutcome(false,
        "[artifact_status=UNAVAILABLE] The referenced file has been cleaned up, is inaccessible, exceeds read limits, or verification is not supported in the current environment. For large text artifacts, page with offset/limit; historical references don't guarantee the file still exists. Report it as missing, or re-fetch the source within the user's authorization; do not automatically replay old operations.")
    private fun changed() = WorkspaceToolOutcome(false,
        "[artifact_status=CHANGED] The current file differs from the historical version; no content is returned. Do not treat the current file as historical evidence; report that the version is stale.")
}
