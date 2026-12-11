package top.wkbin.taixu.harness

import kotlinx.serialization.json.Json
import top.wkbin.taixu.harness.effects.OutputRetention
import top.wkbin.taixu.harness.effects.ToolOutputRetention
import top.wkbin.taixu.harness.effects.TerminalOutputCompressor
import top.wkbin.taixu.harness.effects.foldOverlongLines
import top.wkbin.taixu.harness.effects.hasIncompleteCommandOutput
import top.wkbin.taixu.harness.effects.keepHeadWholeLines
import top.wkbin.taixu.runtime.environment.ExecutionArtifacts

private const val MAX_OUTPUT_LENGTH = 64 * 1024
private const val TRUNCATE_KEEP_LENGTH = 60 * 1024

/**
 * 读取类输出保留头部；终端输出归一化后再次脱敏并采样首尾。
 * 已脱敏输入沿 `.taixu-outputs/` 落盘，标记完整性并可用 read 分页回读。
 */
internal suspend fun truncateToolOutput(
    output: String,
    toolName: String?,
    fileAccess: ExecutionArtifacts?,
    metadata: MutableMap<String, String>?,
    redactNormalized: suspend (String) -> String,
): String {
    // 超长单行先折叠（混淆/压缩文件）：否则单行预算退化成保留 60k 字符的整行，
    // 一条 tool result 就可能超出单条消息的传输上限导致连接被重置。归档保留脱敏后的未采样文本。
    val retention = ToolOutputRetention.forTool(toolName)
    // Removing controls can join fragments into a secret: redact again BEFORE sampling.
    val archived = if (retention == OutputRetention.TAIL) redactNormalized(TerminalOutputCompressor.normalize(output)) else output
    val folded = if (retention == OutputRetention.TAIL) TerminalOutputCompressor.compressNormalized(archived) else if (toolName == "history_read") archived else foldOverlongLines(archived)
    if (output.length <= MAX_OUTPUT_LENGTH && folded == output) return folded
    if (retention == OutputRetention.HEAD && output.length <= MAX_OUTPUT_LENGTH) return folded
    val spillPath = fileAccess?.let { ToolOutputSpillStore.spill(it, toolName, archived) }
    if (spillPath != null) metadata?.set(ToolOutputArtifact.METADATA_KEY, Json.encodeToString(
        ToolOutputArtifact.serializer(), ToolOutputArtifact.capture(spillPath, archived).let {
            if (hasIncompleteCommandOutput(output)) it.copy(complete = false) else it }))
    val recoverHint = if (spillPath != null) {
        // 落盘字节量随定位符给出（DSH spill 语义）：模型据此决定 read 分页的步长。
        "${if (hasIncompleteCommandOutput(output)) "Available output" else "Full output"} saved to $spillPath (about ${(archived.toByteArray(Charsets.UTF_8).size + 1023) / 1024}KB); use the read tool (offset/limit paging) to view the rest."
    } else {
        "For the rest, filter by keyword with grep, take head/tail, or use sed -n 'N,Mp' for a line range; do not re-run the same command as-is."
    }
    if (retention == OutputRetention.TAIL) return "$folded\n\n[$recoverHint]"
    val kept = keepHeadWholeLines(folded, TRUNCATE_KEEP_LENGTH)
    val totalLines = output.count { it == '\n' } + 1
    val keptLines = kept.count { it == '\n' } + 1
    return buildString {
        append(kept)
        append("\n\n[Output truncated: full output is ")
        append(totalLines)
        append(" lines / ")
        append(output.length)
        append(" chars; only the first ")
        append(keptLines)
        append(" lines are shown above.")
        append(recoverHint)
        append("]")
    }
}
