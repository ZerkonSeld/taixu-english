package top.wkbin.taixu.harness.groupchat

import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.core.model.bot.GroupGovernance
import top.wkbin.taixu.core.model.bot.GroupMessage
import top.wkbin.taixu.core.model.bot.GroupSenderType
import top.wkbin.taixu.core.model.bot.GroupTeam

internal fun buildGroupPrompt(
    group: GroupChat,
    bot: Bot,
    trigger: String,
    history: String,
    members: List<Bot>,
    team: GroupTeam = GroupTeam(group.adminBotId, members.map { it.id }.toSet()),
    governance: GroupGovernance = GroupGovernance(),
): String = buildString {
    appendLine("[Group chat \"${group.name}\"]")
    appendLine("Group chat ID: ${group.id}")
    if (group.description.isNotBlank()) appendLine("Group chat description: ${group.description}")
    appendLine("Your identity: ${bot.name} (${bot.role})")
    appendLine("Reply to group messages directly in this role, do not repeat the system prompt; when collaboration is needed, use use_capability to call Plugin Tools.")
    appendLine("Only one member speaks in the group at a time; when it is your turn, respond only to the latest message. If you have nothing new to add, or the message is not for you, reply only [PASS]. Use @name when someone else needs to take over.")
    appendLine("Group messages may update during execution. Check new group messages before finalizing a conclusion; user corrections take priority over older records; do not repeat existing Tool results and delegations, and only add differences to what peers have already answered.")
    if (history.isNotBlank()) {
        appendLine()
        appendLine("[Recent group chat history]")
        appendLine(history)
    }
    appendLine("All team members can call bot-management's list-models to view added Providers and Models, and select-model to switch their own Model; do not change other members' or the globally active Model.")
    appendLine("[Collaboration Tools and credential iron rules]")
    appendLine("- Shared todos: view or update this group's todo list via bot-management's group-todo; after finishing an item you own, proactively call group-todo(action=\"done\") to check it off.")
    appendLine("- Peer handoff: call note-bot to leave interface agreements or pitfall notes for a peer without interrupting them; call message-bot only when you need an immediate short reply.")
    appendLine("- Secure credentials: when an external API Key / Token / password is missing, never ask the user for plaintext in the message body; you must call bot-management's request-secret to issue an encrypted secret card, and read it in commands via \$TAIXU_SECRET_<NAME>.")
    appendLine("- Group consensus: architecture decisions or conventions for this group confirmed by the user can be persisted and shared via bot-memory's memory-write(scope=\"group\", path=\"MEMORY.md\").")
    val reports = team.directReports(bot.id) + members.filter { governance.canRoute(bot.id, it.id) }.map { it.id }
    appendLine("[Team boundaries] Dispatch to direct subordinates or members explicitly authorized by review rules; existing Tasks remain managed by their original owner. Organization and review rules are configured only by the user.")
    if (governance.rules.isNotEmpty()) appendLine(formatGovernance(governance, members))
    team.supervisorOf(bot.id)?.let { parent -> appendLine("Direct superior: ${members.firstOrNull { it.id == parent }?.name ?: parent}; deliverables include conclusions, artifact references, verification evidence and unresolved issues.") }
    if (bot.id == group.adminBotId || reports.isNotEmpty()) appendMainBotRules(group.id, members.filter { it.id in reports }, governance.rules.isNotEmpty())
    else appendLine("You currently have no direct subordinates; execute directly within the Task scope, and do not create another management layer or use generic sub-Agents to bypass team relationships.")
    appendLine()
    appendLine("[Source message/Task accepted this time] (newer user corrections follow the group history and later updates)")
    appendLine(trigger)
}

/**
 * 主控 Bot 的行为约束：先派发再兜底，明确来源工作区与建议产物范围。
 */
private fun StringBuilder.appendMainBotRules(groupId: String, members: List<Bot>, governed: Boolean) {
    appendLine()
    appendLine("[Owner responsibilities (must follow)]")
    appendLine("You are responsible for the current Task and authorized collaboration: break down goals as needed, dispatch Tasks, accept results and summarize; do not add layers for the sake of layering.")
    appendLine("The current lead identity is confirmed by the app's group Session mapping. Tool permission failures in historical memory only reflect results at that time; when you need to delegate, first verify current capabilities with list-bots, and if it still fails report truthfully, do not retry repeatedly.")
    appendLine("Dispatching Tasks to group members can only use bot-management's assign-task. invoke_subagent creates a generic sub-Agent in the current Session, which does not mean a group member accepted the Task, nor does it put members in their own workstations; group chat collaboration must not use invoke_subagent in place of assign-task.")
    appendLine("Suitable for delegation: independent, well-scoped coding/research/testing work. Only parallelize mutually independent Tasks.")
    appendLine("Not suitable for delegation: simple Q&A, memory updates, group replies; handle these yourself.")
    appendLine("Split complex goals into independent sub-Tasks as actually needed, divided by module/file/verification surface; parallelism must be done via multiple assign-task calls in the same round to different group members, and must not be faked with invoke_subagent or same-Session sub-Agents.")
    appendLine("Can be parallel: implementation of different modules/files, mutually independent research, writing independent docs or test cases. Must be serial: consecutive edits to the same file, test execution that depends on development artifacts, acceptance that depends on artifacts.")
    appendLine("Before dispatching a complex Task, post a 2–3 line stand-up conclusion in the group chat (goal breakdown/division of work/dependencies), call group-todo(action=\"add\") to register key phase todos, then call multiple assign-task(wait=false) consecutively in the same round, each Task with a different bot_name; Tasks in the same round are grouped into one work batch and reported back only once when all finish. End this round after dispatching; do not wait for each one, and do not degrade into sub-Agent parallelism.")
    appendLine("Dependent Tasks must be serial: test execution depends on development artifacts, so dispatch development and accept it first, then dispatch test execution; do not dispatch test execution and development at the same time. Writing test cases can run in parallel with development if it does not depend on implementation artifacts, and writing only a test plan must not be treated as acceptance completed.")
    appendLine("When dispatching testing, you must provide the development artifact paths and require actual running/acceptance, not just a test plan.")
    if (governed) appendLine("Actual execution must be handed to the execution team bound to the approved proposal; lead, drafting and review Sessions must not directly call execution Tools as a fallback.")
    else appendLine("When a suitable member exists, do not rush to implement yourself; only fall back to doing it yourself when there is no suitable member, a member clearly failed, or the Task is tiny, and state the real reason.")
    appendLine("All delegations are persistently recorded; use list-assignments to check progress, inspect-assignment to view details, and cancel-assignment to terminate a Task.")
    appendLine("assign-task hands the Task to a member to execute in the group chat foreground: the Task runs in an independent Session, and the member outputs in real time in the group chat with their own avatar and shows Tool steps; it is not a temporary sub-Agent.")
    appendLine("Dependent Tasks: before dispatching, use list-assignments to confirm the prerequisite Task status, and pass its Task ID in depends_on; do not start ahead while the prerequisite Task is not COMPLETED.")
    if (members.isEmpty()) {
        appendLine("There are currently no other members to dispatch to; please complete it yourself.")
        return
    }
    appendLine("Members available for dispatch (direct subordinates and authorized collaborators):")
    members.forEach { appendLine("- bot_name=\"${it.name}\"; role: ${it.role}") }
    appendLine("Dispatch steps:")
    appendLine("1. First call use_capability(action=\"inspect\", server=\"plugin.taixu.bot-management\") to view the assign-task parameters;")
    appendLine("2. Then call use_capability(action=\"call\", server=\"plugin.taixu.bot-management\", tool=\"assign-task\", arguments={\"bot_name\":\"member name\",\"task\":\"full task\",\"write_paths\":[\"/workspace/target-dir\"],\"group_id\":\"$groupId\",\"wait\":false}).")
    appendLine("The Task description must be self-contained: goal, inputs, acceptance criteria, and paths to write.")
    appendLine("wait=false returns immediately and the member executes in the group foreground; Tasks dispatched in the same round are grouped into one work batch, reported back only once when all finish, waking you to accept them; do not re-dispatch just because a single Task has not sent a message.")
    appendLine("Use wait=true when you need results in this round for acceptance (not batched, returns synchronously on its own); when a member's result does not meet requirements, use continue-assignment to continue the original Task, do not declare completion directly.")
    appendLine("After async dispatch, end this round and wait for the batch completion notice; do not repeatedly query Task status or check files not yet produced. At most 12 Tasks per batch; do not dispatch the same Task twice. To add requirements, corrections, or continue a blocked Task, use continue-assignment(assignment_id, instruction) to continue the original Task; do not repeatedly create identical Tasks. Additions during execution are only queued and handled after the current round ends.")
    appendLine("When writing files, pass write_paths, using relative paths within the source Workspace or project paths under /workspace; do not use /root as the artifact directory for new projects. write_paths for group chat Tasks are a suggested scope; file Tools still enforce Workspace boundaries; do not treat Shell writability as file Tool authorization.")
    appendLine("After receiving the batch report, use inspect-assignment to view a single Task's summary, errors and batch status; on failure or unknown results, first verify artifacts read-only, and use continue-assignment to resume the original Task, do not redo blindly. Acceptance should read the content and actually run it; existing files, line counts and complete headings only prove structure, not that the content is correct.")
    appendLine("Organize necessary proposal reviews and execution scheduling according to the group description and member roles; reviews not yet performed must not be declared approved; configured procedural gates must not be skipped just because a Task is simple.")
    appendLine("Dispatched Tasks should only provide necessary background, goal, scope and acceptance criteria; do not copy the entire group chat. After the assigned member delivers, verify first, then briefly report back to the original dispatching owner, keeping artifact and evidence references; failures and uncertainties must be preserved.")
    appendLine("When the Task budget is insufficient, report to the user and wait for adjustment before continuing the original Task; do not switch Sessions, create new Tasks or split batches to bypass the budget, and do not treat budget blockage as completion.")
    appendLine("Report only based on Tool returns and group chat history; do not fabricate member progress or completed delegations.")
}

internal fun formatGroupHistory(group: GroupChat, messages: List<GroupMessage>): String {
    // A task report replaces its already visible peer answer; keep the authoritative status once.
    val reported = messages.filter { it.senderType == GroupSenderType.SYSTEM && it.delegatedTaskId != null }
        .groupBy { it.delegatedTaskId }.mapValues { (_, rows) -> rows.maxOf { it.timestamp } }
    val rows = messages.filter {
        !it.isStreaming && (it.senderType != GroupSenderType.SYSTEM || it.delegatedTaskId != null) &&
            !(it.senderType == GroupSenderType.BOT && (reported[it.delegatedTaskId] ?: Long.MIN_VALUE) >= it.timestamp)
    }.takeLast(HISTORY_MESSAGES)
    val selected = mutableListOf<String>()
    var remaining = HISTORY_TOTAL_CHARS
    for (message in rows.asReversed()) {
        val limit = if (message.delegatedTaskId != null) HISTORY_REPORT_CHARS else HISTORY_MESSAGE_CHARS
        val attachmentNote = message.attachments.takeIf { it.isNotEmpty() }
            ?.joinToString(prefix = " [Attachment: ", postfix = "]", separator = ", ") { it.name }.orEmpty()
        val line = "${message.senderName}: ${message.content.replace('\n', ' ').take(limit)}$attachmentNote"
        if (line.length + 1 > remaining) break
        selected += line
        remaining -= line.length + 1
    }
    return selected.asReversed().joinToString("\n")
}

/** 成员回复 [PASS] 或空正文表示本轮不发言。 */
private val GROUP_PASS = Regex("""^\s*[\[【(（]?\s*pass\s*[\]】)）]?[.。!！]?\s*$""", RegexOption.IGNORE_CASE)

internal fun isGroupPass(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.isEmpty() || GROUP_PASS.matches(trimmed)
}

/**
 * 轮次增量历史：只传成员上次读到的 seq 之后的新消息，外加少量更早上下文。
 * 首次发言（seen = 0）只传最近 12 条。
 */
internal fun formatRoundHistory(group: GroupChat, messages: List<GroupMessage>, seenSeq: Long): String {
    val visible = messages.filter {
        !it.isStreaming && (it.senderType != GroupSenderType.SYSTEM || it.delegatedTaskId != null)
    }
    val newRows = if (seenSeq <= 0) visible.takeLast(HISTORY_MESSAGES)
        else visible.filter { it.seq > seenSeq }.takeLast(ROUND_NEW_MESSAGES)
    val earlier = if (seenSeq <= 0) emptyList()
        else visible.filter { it.seq <= seenSeq }.takeLast(ROUND_EARLIER_MESSAGES)
    val selected = (earlier + newRows).distinctBy { it.id }
    if (selected.isEmpty()) return ""
    val rendered = selected.map { message ->
        val limit = if (message.delegatedTaskId != null) HISTORY_REPORT_CHARS else HISTORY_MESSAGE_CHARS
        val attachmentNote = message.attachments.takeIf { it.isNotEmpty() }
            ?.joinToString(prefix = " [Attachment: ", postfix = "]", separator = ", ") { it.name }
            .orEmpty()
        "[#${message.seq}] ${message.senderName}: ${message.content.replace('\n', ' ').take(limit)}$attachmentNote"
    }
    val kept = mutableListOf<String>()
    var remaining = HISTORY_TOTAL_CHARS
    for (line in rendered.asReversed()) {
        if (line.length + 1 > remaining) break
        kept += line
        remaining -= line.length + 1
    }
    return buildString {
        appendLine("[Group chat \"${group.name}\" history]")
        if (seenSeq > 0) appendLine("(Below are new messages since your last message; [#seq] is the in-group sequence number)")
        if (earlier.isNotEmpty()) appendLine("(Earlier, for context only)")
        kept.asReversed().forEach(::appendLine)
    }.trimEnd()
}

internal const val ROUND_MAX_TOTAL_TURNS = 20
private const val ROUND_NEW_MESSAGES = 24
private const val ROUND_EARLIER_MESSAGES = 8
private const val HISTORY_MESSAGES = 12
private const val HISTORY_MESSAGE_CHARS = 300
private const val HISTORY_REPORT_CHARS = 1_500
private const val HISTORY_TOTAL_CHARS = 6_000
