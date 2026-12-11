package top.wkbin.taixu.harness.bot

import kotlinx.coroutines.flow.first
import top.wkbin.taixu.core.database.HarnessRuntimeRepository
import top.wkbin.taixu.core.database.UsageLedgerSessionRow
import top.wkbin.taixu.core.database.repository.BotAssignmentRepository
import top.wkbin.taixu.core.database.repository.TaskBudgetRepository
/** Aggregate ledger scalars for the original task tree, without loading conversation payloads. */
class GroupTaskUsage(
    private val assignments: BotAssignmentRepository,
    private val runtime: HarnessRuntimeRepository,
    private val budgets: TaskBudgetRepository? = null,
) {
    suspend fun describe(id: String): String {
        val root = assignments.get(id) ?: return "Task does not exist; cannot check usage"
        val group = root.groupId ?: return "Legacy shared-session tasks cannot attribute usage independently"
        if (!root.independent) return "Legacy shared-session tasks cannot attribute usage independently"
        val tasks = assignments.observeForGroup(group).first()
        val ids = linkedSetOf(root.id)
        var added: Boolean
        do {
            val next = tasks.filter { it.parentAssignmentId in ids }.map { it.id }
            added = ids.addAll(next)
        } while (added)
        val selected = (tasks.filter { it.id in ids } + root).distinctBy { it.id }
        val sessions = selected.filter { it.independent }.mapNotNull { it.sessionId }.distinct()
        val ledger = sessions.associateWith { session ->
            runtime.aggregateUsageLedgerBySession(null, null, null, null, session)
        }
        val own = root.sessionId?.let { ledger[it] }.orEmpty()
        val all = ledger.values.flatten()
        val budget = root.sessionId?.let { budgets?.forSession(it) }
        return buildString {
            budget?.let { appendLine("Shared delegation budget: limit ${it.limitTokens} (0 = unlimited) / settled ${it.usedTokens} / reserved ${it.heldTokens}; unknown requests ${it.unknownRequests}. The budget includes intercepted compression and retries, and is measured differently from the original session ledger below.") }
            appendLine("[Task tree recorded tokens]")
            appendLine("Current task: ${render(own)}")
            appendLine("Including descendants, ${selected.size} tasks / ${sessions.size} independent sessions: ${render(all)}")
            val withoutLedger = selected.count { task -> task.sessionId == null || ledger[task.sessionId].isNullOrEmpty() }
            if (withoutLedger > 0) appendLine("$withoutLedger tasks have no ledger records yet; zero consumption cannot be concluded from this.")
            append("Source is the persistent usage ledger; retries and continuations accumulate in the original session. Reasoning and cache are listed per the Provider's accounting and are not added again to input/output; usage not reported or not recorded cannot be inferred. This is not billing or a hard budget.")
        }
    }

    private fun render(rows: List<UsageLedgerSessionRow>): String =
        if (rows.isEmpty()) "No recorded usage yet"
        else "Input ${rows.sumOf { it.inputTokens }} / Output ${rows.sumOf { it.outputTokens }} / " +
            "Reasoning ${rows.sumOf { it.reasoningTokens }} / Cache read ${rows.sumOf { it.cacheReadTokens }} / " +
            "Cache write ${rows.sumOf { it.cacheWriteTokens }} (${rows.sumOf { it.calls }} recorded calls)"
}
