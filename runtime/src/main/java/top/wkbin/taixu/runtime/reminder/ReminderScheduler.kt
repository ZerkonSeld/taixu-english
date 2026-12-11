package top.wkbin.taixu.runtime.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.io.File

interface ReminderAlarmGateway {
    fun schedule(id: String, triggerAtMs: Long): Boolean
    fun cancel(id: String)
    fun notifyReminder(entry: ReminderEntry, missed: Boolean)
}

internal class AndroidReminderAlarmGateway(
    private val context: Context,
) : ReminderAlarmGateway {
    private val app = context.applicationContext
    private val alarmManager by lazy { app.getSystemService(Context.ALARM_SERVICE) as AlarmManager }
    private val notificationManager by lazy { app.getSystemService(NotificationManager::class.java) }

    override fun schedule(id: String, triggerAtMs: Long): Boolean {
        val pi = alarmPendingIntent(id, PendingIntent.FLAG_UPDATE_CURRENT)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        return runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
            true
        }.getOrDefault(false)
    }

    override fun cancel(id: String) {
        runCatching {
            val pi = PendingIntent.getBroadcast(
                app,
                id.hashCode(),
                fireIntent(id),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    override fun notifyReminder(entry: ReminderEntry, missed: Boolean) {
        ensureChannel()
        val launchIntent = app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentPi = launchIntent?.let {
            PendingIntent.getActivity(app, entry.id.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val title = if (missed) "Missed TaiXu scheduled reminders" else "TaiXu scheduled reminder"
        val sub = "${entry.localDate} ${entry.localTime} · ${entry.id}"
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(entry.text)
            .setSubText(sub)
            .setStyle(NotificationCompat.BigTextStyle().bigText(entry.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .apply { contentPi?.let(::setContentIntent) }
            .build()
        runCatching {
            notificationManager.notify(TAG_PREFIX + entry.id, NOTIFY_ID, notification)
        }
    }

    private fun alarmPendingIntent(id: String, extraFlags: Int): PendingIntent =
        PendingIntent.getBroadcast(app, id.hashCode(), fireIntent(id), extraFlags or PendingIntent.FLAG_IMMUTABLE)

    private fun fireIntent(id: String): Intent =
        Intent(app, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER_FIRE
            putExtra(EXTRA_REMINDER_ID, id)
        }

    private fun ensureChannel() {
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "TaiXu offline reminder",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Used to trigger offline scheduled reminders set by the user through the TaiXu Agent, and to re-send notifications after reboot"
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_REMINDER_FIRE = "top.wkbin.taixu.action.REMINDER_FIRE"
        const val EXTRA_REMINDER_ID = "reminder_id"
        private const val CHANNEL_ID = "taixu_reminders"
        private const val TAG_PREFIX = "taixu-reminder:"
        private const val NOTIFY_ID = 9401
    }
}

/**
 * 离线精确闹钟提醒调度器（支持绝对本地日期时间 + 相对分钟延时 + 关机重启恢复补发）。
 */
class ReminderScheduler(
    private val ledger: ReminderLedger,
    private val gateway: ReminderAlarmGateway,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    fun scheduleLocal(
        text: String,
        localDate: String,
        localTime: String,
        zoneId: String = java.time.ZoneId.systemDefault().id,
    ): Result<ReminderEntry> = runCatching {
        val now = clockMs()
        val resolved = ReminderTimeResolver.resolveLocal(localDate, localTime, zoneId)
        val epochMs = when (resolved.kind) {
            ReminderTimeResolver.ResolutionKind.GAP ->
                error("Local time $localDate $localTime does not exist in time zone ${resolved.zoneId} due to a daylight saving time jump")
            ReminderTimeResolver.ResolutionKind.OVERLAP ->
                resolved.moments.first().epochMs
            ReminderTimeResolver.ResolutionKind.UNIQUE ->
                resolved.singleEpochMs()!!
        }
        require(epochMs > now + 5_000L) { "Reminder time must be after the current time (at least 5 seconds later)" }
        val entry = ledger.create(text, epochMs, resolved.zoneId, resolved.localDate, resolved.localTime, now)
        gateway.schedule(entry.id, entry.triggerEpochMs)
        entry
    }

    fun scheduleAfterMinutes(text: String, delayMinutes: Long): Result<ReminderEntry> = runCatching {
        val now = clockMs()
        val resolved = ReminderTimeResolver.resolveDelayMinutes(delayMinutes, now)
        val epochMs = resolved.singleEpochMs()!!
        val entry = ledger.create(text, epochMs, resolved.zoneId, resolved.localDate, resolved.localTime, now)
        gateway.schedule(entry.id, entry.triggerEpochMs)
        entry
    }

    fun cancel(id: String): ReminderEntry? {
        gateway.cancel(id.trim())
        return ledger.cancel(id, clockMs())
    }

    fun onAlarmFired(id: String): ReminderEntry? {
        val updated = ledger.markFired(id, clockMs()) ?: return null
        if (updated.state == ReminderState.FIRED) {
            gateway.notifyReminder(updated, missed = false)
        }
        return updated
    }

    fun recoverAll(): Pair<Int, Int> {
        val now = clockMs()
        val (dueMissed, future) = ledger.partitionForRecovery(now)
        var missedCount = 0
        var rescheduled = 0
        for (item in dueMissed) {
            val updated = ledger.markMissed(item.id, now)
            if (updated != null && updated.state == ReminderState.MISSED) {
                gateway.notifyReminder(updated, missed = true)
                missedCount++
            }
        }
        for (item in future) {
            if (gateway.schedule(item.id, item.triggerEpochMs)) {
                rescheduled++
            }
        }
        return missedCount to rescheduled
    }

    fun listActive(): List<ReminderEntry> = ledger.listActive()

    fun formatSummary(includeHistory: Boolean = false): String {
        val active = ledger.listActive()
        val list = if (includeHistory) ledger.listRecent(20) else active
        if (list.isEmpty()) return "No ${if (includeHistory) "" else "pending "}offline reminders."
        return buildString {
            appendLine(if (includeHistory) "TaiXu offline reminder ledger (latest ${list.size}):" else "Pending offline reminders (${list.size}):")
            list.forEachIndexed { idx, item ->
                appendLine("${idx + 1}. [${item.id}] (${item.state.name}) ${item.localDate} ${item.localTime} · ${item.text}")
            }
        }.trimEnd()
    }
}

object ReminderCenter {
    @Volatile
    private var cachedScheduler: ReminderScheduler? = null

    fun initialize(context: Context): ReminderScheduler {
        cachedScheduler?.let { return it }
        synchronized(this) {
            cachedScheduler?.let { return it }
            val app = context.applicationContext
            val ledger = ReminderLedger(File(app.filesDir, "reminders/ledger.json"))
            val created = ReminderScheduler(ledger, AndroidReminderAlarmGateway(app))
            cachedScheduler = created
            return created
        }
    }

    fun onAlarmFired(context: Context, id: String) {
        initialize(context).onAlarmFired(id)
    }

    fun recoverAfterBoot(context: Context): Pair<Int, Int> =
        initialize(context).recoverAll()

    fun formatListSummary(includeHistory: Boolean = false): String {
        val s = cachedScheduler ?: return "Offline reminder center is not initialized yet."
        return s.formatSummary(includeHistory)
    }

    fun currentScheduler(): ReminderScheduler? = cachedScheduler
}
