package top.wkbin.taixu.harness.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.model.bot.BotAssignment
import top.wkbin.taixu.core.model.bot.BotAssignmentStatus
import top.wkbin.taixu.harness.bot.BotAssignmentTracker
import top.wkbin.taixu.harness.groupchat.GroupTurnOutcome

/** 先持久化受理，再执行；完成状态落盘后才允许唤醒主控检查依赖。 */
/** 跟踪一次群聊前台委派：成员在自己的会话里执行，任务状态与完成回传由这里收口。 */
internal suspend fun CoroutineScope.launchBotAssignment(
    tracker: BotAssignmentTracker,
    assignment: BotAssignment,
    run: suspend () -> GroupTurnOutcome,
    report: suspend (String, Boolean) -> Unit,
) {
    val job = launch(start = CoroutineStart.LAZY) {
        var status = BotAssignmentStatus.FAILED
        var summary: String? = null
        var error: String? = null
        var notification = ""
        try {
            val result = run()
            summary = result.text
            status = if (result.failed) BotAssignmentStatus.FAILED else BotAssignmentStatus.COMPLETED
            if (result.failed) error = "Member execution did not succeed"
            notification = formatAssignmentReport(assignment, result)
        } catch (cancelled: CancellationException) {
            status = BotAssignmentStatus.CANCELLED
            error = "Cancelled"
            notification = "🛑 **${assignment.botName}**'s task was cancelled (task ${assignment.id})"
            throw cancelled
        } catch (failure: Throwable) {
            error = failure.message ?: "Unknown error"
            notification = "⚠️ **${assignment.botName}**'s delegated execution failed (task ${assignment.id}): $error"
        } finally {
            withContext(NonCancellable) {
                tracker.finish(assignment.id, status, summary, error)
                report(notification, status != BotAssignmentStatus.CANCELLED)
            }
        }
    }
    try {
        tracker.start(assignment, job)
    } catch (failure: Throwable) {
        job.cancel()
        throw failure
    }
    job.start()
}
