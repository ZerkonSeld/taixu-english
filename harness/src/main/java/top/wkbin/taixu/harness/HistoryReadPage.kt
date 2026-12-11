package top.wkbin.taixu.harness

import kotlinx.serialization.json.Json
import top.wkbin.taixu.harness.effects.safePrefixEnd
import top.wkbin.taixu.harness.task.TaskDeliveryReport
import top.wkbin.taixu.harness.text.SearchSnippetWindow

/** Read-only UTF-16 text pages over a stable call/result group, before any display truncation. */
internal object HistoryReadPage {
    const val DEFAULT_LIMIT = 8_000
    const val MAX_LIMIT = 16_000

    /**
     * Preview the target message after ONE redaction pass over its whole related group: a bare echo
     * whose label lives in a sibling message cannot be learned from the target text alone.
     */
    fun preview(messages: List<HarnessMessage>, targetId: String, redact: (String) -> String = { it }, query: String? = null): String {
        require(messages.isNotEmpty()) { "Specified history message not found" }
        val full = redact(groupText(messages))
        val marker = "id=$targetId\n"
        val start = full.indexOf(marker)
        // A rare redaction hit on the id marker itself degrades to the single-message scope.
        val body = if (start >= 0) full.substring(start + marker.length)
        else messages.firstOrNull { it.id == targetId }?.let { redact(parts(it).joinToString("")) }.orEmpty()
        return if (!query.isNullOrBlank()) SearchSnippetWindow.extract(body, query = query, maxChars = 240)
        else body.substring(0, safePrefixEnd(body, 240))
    }

    fun render(messages: List<HarnessMessage>, offset: Int, limit: Int, redact: (String) -> String = { it }): String {
        require(messages.isNotEmpty()) { "Specified history message not found" }
        require(offset >= 0 && limit in 1..MAX_LIMIT) { "Invalid history pagination range" }
        // Redact the complete related text in ONE pass before slicing: SecretRedactor learns echoed
        // values only within a single call, so per-message passes erase the key hint in the call and
        // leave a bare echo in a later result unredacted.
        val full = redact(groupText(messages))
        val total = full.length.toLong()
        require(offset.toLong() <= total) { "offset exceeds history text length $total" }
        var end = minOf(total, offset.toLong() + limit)
        require(offset.toLong() >= total || !(offset > 0 && full[offset].isLowSurrogate() &&
            full[offset - 1].isHighSurrogate())) { "offset falls in the middle of a UTF-16 surrogate pair, subtract 1" }
        if (end < total && full[end.toInt() - 1].isHighSurrogate() && full[end.toInt()].isLowSurrogate()) end--
        require(end > offset || offset.toLong() == total) { "limit too small to hold a complete UTF-16 surrogate pair" }
        return "[history_read message_id=${messages.first().id} offset=$offset total_chars=$total " +
            "truncated=${end < total} next_offset=${if (end < total) end else "null"}; " +
            "offset/limit are UTF-16 character counts of the redacted associated text including id and labels; continue reading with the same message_id]\n" +
            full.substring(offset, end.toInt())
    }

    /** Layout shared by [render] and [preview] so both redact the exact same text scope. */
    private fun groupText(messages: List<HarnessMessage>): String = messages.mapIndexed { index, message ->
        (if (index == 0) "" else "\n\n") + "id=${message.id}\n" + parts(message).joinToString("")
    }.joinToString("")

    private fun parts(message: HarnessMessage): List<String> = when (message) {
        is CapabilityEvent -> listOf("Capability event ${message.name}: ", message.details)
        is SkillSuggestion -> listOf("Skill suggestion ${message.skillName}: ", message.description)
        is TaskDelivery -> listOf("Task delivery record: ", Json.encodeToString(TaskDeliveryReport.serializer(), message.report))
        is ModelSwitchEvent -> listOf("Switched model ${message.fromLabel} → ${message.toLabel}")
        is TurnChangesEvent -> listOf(" round file changes: ", (message.created + message.modified + message.touched).joinToString(", "))
        is UserMessage -> listOf("User: ", message.text, if (message.imageUrls.isEmpty()) "" else
            "\n[history_media=NOT_RESTORED count=${message.imageUrls.size}: this tool only reads back text, not image content; if the original image is needed, ask the user to provide it again, and do not infer visual facts from this]")
        is AssistantText -> listOf("Assistant: ", message.text, "\nreasoning:\n", message.reasoning.orEmpty())
        is ToolCall -> listOf("Tool call ${message.rawToolName ?: message.tool}: ", message.args.toString(),
            "\nreasoning:\n", message.reasoning.orEmpty())
        is ToolResult -> listOf("Tool result: ", message.output, artifactReference(message),
            if (message.imageAttachments.isEmpty() && message.imageDataUrl == null) "" else
                "\n[history_media=NOT_RESTORED: image payload not restored; only re-read with read in the current environment if the original file is still accessible]")
    }

    private fun artifactReference(message: ToolResult): String =
        ToolOutputArtifact.decode(message.metadata[ToolOutputArtifact.METADATA_KEY])?.let { artifact ->
            "\n[history_artifact status=UNVERIFIED path=${artifact.path} sha256=${artifact.sha256} bytes=${artifact.bytes} complete=${artifact.complete}; " +
                "Verify with read(path, expected_sha256, offset=1, limit=200) then read page by page; the reference may be invalid due to 7-day/64MiB/256-file cleanup, is not guaranteed to still exist, and the original operation is not replayed automatically]"
        }.orEmpty()
}
