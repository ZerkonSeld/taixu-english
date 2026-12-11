package top.wkbin.taixu.harness.bot.schedule

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.repository.BotScheduleRepository
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotInboxSource
import top.wkbin.taixu.core.model.bot.BotScheduleDelivery
import top.wkbin.taixu.harness.bot.inbox.BotInboxProjection

fun interface BotScheduledSubmission {
    suspend fun submit(bot: Bot, instruction: String, groupId: String?, scheduleId: String): Boolean
}

/** Schedules stage durable occurrences before attempting durable Harness admission. */
class BotScheduleRunner(
    private val scheduleRepository: BotScheduleRepository,
    private val botRepository: PersonaBotRepository,
    private val logger: AppLogger,
    private val submit: BotScheduledSubmission,
    private val inbox: BotInboxProjection? = null,
) {
    private val mutex = Mutex()
    private var recovered = false

    suspend fun recover() = mutex.withLock { recoverOnce() }

    private suspend fun recoverOnce() {
        if (!recovered) {
            scheduleRepository.recoverInterruptedDeliveries()
            recovered = true
        }
    }

    suspend fun runDue(now: Long = System.currentTimeMillis()): Int = mutex.withLock {
        recoverOnce()
        scheduleRepository.listDue(now).take(MAX_DUE_PER_RUN).forEach { schedule ->
            val parsed = runCatching { CronSchedule.parse(schedule.cron).nextAfter(now) }
            if (parsed.isFailure) {
                logger.e("[BotScheduleRunner] Schedule ${schedule.id} has an invalid cron expression (${schedule.cron}); the schedule was disabled to stop invalid repeated triggers", parsed.exceptionOrNull())
                scheduleRepository.setScheduleEnabled(schedule.id, false)
                return@forEach
            }
            val next = parsed.getOrThrow()
            if (next == null) {
                // 解析成功但两年窗口内没有下一拍（如闰日 cron）。当前 occurrence 仍要投递，
                // nextRunAt 必须用 MAX 离开 listDue；禁用要等 claim 之后，pending/claim 都要求 enabled = 1。
                logger.e("[BotScheduleRunner] Schedule ${schedule.id} cron (${schedule.cron}) has no next trigger within the scan window; delivered the current occurrence and disabled further scheduling")
                scheduleRepository.stageDelivery(schedule, now, Long.MAX_VALUE)
                return@forEach
            }
            scheduleRepository.stageDelivery(schedule, now, next)
        }
        var admitted = 0
        scheduleRepository.pendingDeliveries(MAX_DUE_PER_RUN).forEach { delivery ->
            if (!scheduleRepository.claimDelivery(delivery.id)) return@forEach
            inbox?.admit(delivery.botId, BotInboxSource.SCHEDULE, delivery.id, "Scheduled trigger")
            try {
                val bot = botRepository.getBot(delivery.botId)
                val accepted = bot != null &&
                    submit.submit(bot, delivery.instruction, delivery.groupId, delivery.scheduleId)
                scheduleRepository.finishDelivery(
                    delivery.id,
                    if (accepted) BotScheduleDelivery.ADMITTED else BotScheduleDelivery.REJECTED,
                    if (accepted) null else "Session not accepted; check the Bot, group members and target Session",
                )
                disableWhenNoNextOccurrence(delivery.scheduleId)
                if (accepted) {
                    inbox?.observe(delivery.botId, BotInboxSource.SCHEDULE, delivery.id)
                    admitted++
                } else {
                    inbox?.ignore(delivery.botId, BotInboxSource.SCHEDULE, delivery.id)
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    scheduleRepository.finishDelivery(delivery.id, BotScheduleDelivery.UNKNOWN, "Delivery interrupted; please verify the Session log")
                    inbox?.defer(delivery.botId, BotInboxSource.SCHEDULE, delivery.id)
                    disableWhenNoNextOccurrence(delivery.scheduleId)
                }
                throw cancelled
            } catch (failure: Exception) {
                // Submission can throw after committing admission. Retrying would risk duplicate effects.
                scheduleRepository.finishDelivery(delivery.id, BotScheduleDelivery.UNKNOWN, "Delivery result needs verification")
                inbox?.defer(delivery.botId, BotInboxSource.SCHEDULE, delivery.id)
                disableWhenNoNextOccurrence(delivery.scheduleId)
                logger.e("[BotScheduleRunner] Delivery result unknown for schedule ${delivery.scheduleId}", failure)
            }
        }
        admitted
    }

    /** 当前 occurrence 已经落库后，把没有下一拍的排期关掉，避免它以 enabled 停在哨兵时刻。 */
    private suspend fun disableWhenNoNextOccurrence(scheduleId: String) {
        if (scheduleRepository.getSchedule(scheduleId)?.nextRunAt == Long.MAX_VALUE) {
            scheduleRepository.setScheduleEnabled(scheduleId, false)
        }
    }

    suspend fun nextRunAt(): Long? = scheduleRepository.nextWakeAt()

    private companion object { const val MAX_DUE_PER_RUN = 8 }
}
