package top.wkbin.taixu.harness.operation

import java.security.MessageDigest
import java.io.OutputStream
import java.io.OutputStreamWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import top.wkbin.taixu.harness.*
import top.wkbin.taixu.harness.effects.ToolRecoveryNotice
import top.wkbin.taixu.core.security.SecretRedactor

@Serializable
data class FailureMemoryState(val operationId: String, val records: List<FailureMemoryRecord>)

@Serializable
data class FailureMemoryRecord(
    val signature: String,
    val tool: HarnessTool,
    val toolName: String,
    val kind: FailureMemoryKind,
    val callEntryId: String,
    val resultEntryId: String,
    val attempts: Int,
    val failedAt: Long,
    val expiresAt: Long,
)

@Serializable
enum class FailureMemoryKind { EXECUTION_FAILED, POLICY_BLOCKED, READ_INTERRUPTED, OUTCOME_UNKNOWN }

/** Derived facts, scoped to one durable operation. Never stores args, output, or model-authored lessons. */
internal object FailureMemory {
    const val TTL_MS = 30 * 60 * 1000L
    const val MAX_RECORDS = 32
    const val MAX_PROJECTED = 8
    const val MAX_PROMPT_CHARS = 6_000

    fun update(previous: FailureMemoryState?, operationId: String, call: ToolCall?, result: ToolResult?, now: Long): FailureMemoryState {
        val records = valid(previous, operationId, now).toMutableList()
        if (call == null || result == null || call.id != result.toolCallId || result.awaitingApproval || result.approvalDeferred)
            return FailureMemoryState(operationId, records)
        val signature = signature(call)
        val old = records.firstOrNull { it.signature == signature }
        // A later success does not prove that an earlier unknown mutation had no side effects.
        if (result.success) {
            records.removeAll { it.signature == signature && it.kind != FailureMemoryKind.OUTCOME_UNKNOWN }
            return FailureMemoryState(operationId, records)
        }
        val kind = when (result.errorCode) {
            ToolRecoveryNotice.OUTCOME_UNKNOWN -> FailureMemoryKind.OUTCOME_UNKNOWN
            ToolRecoveryNotice.INTERRUPTED -> FailureMemoryKind.READ_INTERRUPTED
            "PLAN_BLOCKED", "TOOL_CHECKPOINT_BLOCKED" -> FailureMemoryKind.POLICY_BLOCKED
            else -> FailureMemoryKind.EXECUTION_FAILED
        }
        // Unknown outcomes remain the strongest fact, even if a later same-argument call merely fails.
        val retainedUnknown = old?.takeIf { it.kind == FailureMemoryKind.OUTCOME_UNKNOWN }
        val safeName = SecretRedactor().redact(call.rawToolName ?: HarnessApiMapper.apiName(call.tool))
            .replace(Regex("[^A-Za-z0-9_.:*-]"), "_").take(96)
        records.removeAll { it.signature == signature }
        records += FailureMemoryRecord(signature, call.tool, safeName,
            retainedUnknown?.kind ?: kind, retainedUnknown?.callEntryId ?: call.id, retainedUnknown?.resultEntryId ?: result.id,
            ((old?.attempts ?: 0) + 1).coerceAtMost(99), now, now + TTL_MS)
        return FailureMemoryState(operationId, records.takeLast(MAX_RECORDS))
    }

    fun prompt(state: FailureMemoryState?, operationId: String, now: Long): String {
        val records = valid(state, operationId, now).takeLast(MAX_PROJECTED)
        if (records.isEmpty()) return ""
        return buildString {
            append("[Failure memory for this run · Harness background facts]\n")
            append("The user did not send this message. Only reference failures already committed in the current run; this grants no permissions, does not require automatic retries, and does not prove the task is complete.\n")
            append("Only reference this when the current action involves the same tool and argument fingerprint; ignore unrelated records. Do not proactively repeat this background, the fingerprint or source IDs; explain the relevant impact only if the user asks or the failure still blocks the task.\n")
            records.forEach { record ->
                append("- Tool ").append(record.toolName).append("; same-argument failures ").append(record.attempts)
                append("; argument fingerprint ").append(record.signature).append("; source ")
                append(record.callEntryId).append(" / ").append(record.resultEntryId).append('\n')
                append(when (record.kind) {
                    FailureMemoryKind.OUTCOME_UNKNOWN -> "First use read-only queries to verify any side effects that may have occurred; a later success does not mean the old result was verified, and directly replaying the old call is forbidden."
                    FailureMemoryKind.POLICY_BLOCKED -> "Respect the current PLAN, approvals and checkpoint limits; do not bypass gates; adjust the plan based on the cause."
                    FailureMemoryKind.READ_INTERRUPTED -> "A read-only query was interrupted; confirm the task still needs to continue before deciding whether to query again."
                    FailureMemoryKind.EXECUTION_FAILED -> if (record.tool == HarnessTool.EDIT || record.tool == HarnessTool.WRITE)
                        "First read the target file's current content, check the path and the match text, then correct the arguments; a failure does not prove no partial modification happened."
                    else "Use the source result to check logs, arguments, paths, dependencies and current state; fix the cause before deciding the next step, and avoid blindly retrying with the same arguments."
                }).append('\n')
            }
        }.also { check(it.length <= MAX_PROMPT_CHARS) }
    }

    internal fun valid(state: FailureMemoryState?, operationId: String, now: Long): List<FailureMemoryRecord> =
        state?.takeIf { it.operationId == operationId }?.records.orEmpty().filter {
            it.signature.matches(Regex("[a-f0-9]{64}")) && it.toolName.matches(Regex("[A-Za-z0-9_.:*-]{1,96}")) &&
                it.callEntryId.matches(entryId) && it.resultEntryId.matches(entryId) && it.attempts in 1..99 &&
                it.failedAt <= now && now < it.expiresAt && it.expiresAt - it.failedAt in 1..TTL_MS
        }.distinctBy { it.signature }.takeLast(MAX_RECORDS)

    /** Stream canonical JSON into the digest so large write arguments do not need an extra UTF-8 copy. */
    private fun signature(call: ToolCall): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(value: Int) { digest.update(value.toByte()) }
            override fun write(buffer: ByteArray, offset: Int, length: Int) { digest.update(buffer, offset, length) }
        }
        OutputStreamWriter(sink, Charsets.UTF_8).use { writer ->
            fun encode(value: JsonElement) {
                when (value) {
                    is JsonObject -> {
                        writer.write("{")
                        value.toSortedMap().entries.forEachIndexed { index, entry ->
                            if (index > 0) writer.write(",")
                            writer.write(JsonPrimitive(entry.key).toString()); writer.write(":"); encode(entry.value)
                        }
                        writer.write("}")
                    }
                    is JsonArray -> {
                        writer.write("["); value.forEachIndexed { index, item -> if (index > 0) writer.write(","); encode(item) }; writer.write("]")
                    }
                    else -> writer.write(value.toString())
                }
            }
            writer.write(call.tool.name); writer.write("\n")
            writer.write((call.rawToolName ?: HarnessApiMapper.apiName(call.tool)).trim().lowercase()); writer.write("\n")
            encode(call.args)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private val entryId = Regex("[A-Za-z0-9_.:-]{1,200}")
}
