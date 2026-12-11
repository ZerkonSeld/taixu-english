package top.wkbin.taixu.core.common.logging

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 进程历史退出摘要记录（仅保留系统退出码、重要级与 PSS/RSS 内存水位，不读取原始异常或描述正文，
 * 参考 dsh-Go DiagnosticsEvidence 的内容无害诊断设计）。
 */
data class ProcessExitRecord(
    val timestampMs: Long,
    val reasonCode: Int,
    val reasonLabel: String,
    val status: Int,
    val importance: Int,
    val importanceLabel: String,
    val pssKb: Long,
    val rssKb: Long,
)

data class ProcessExitSnapshot(
    val supported: Boolean,
    val available: Boolean,
    val records: List<ProcessExitRecord>,
)

object ProcessExitDiagnostics {
    const val MAX_ENTRIES = 8

    // Android ApplicationExitInfo.REASON_* 标准常量值（便于纯 JVM 映射与单测，不绑定高版本 API 符号）
    const val REASON_UNKNOWN = 0
    const val REASON_EXIT_SELF = 1
    const val REASON_SIGNALED = 2
    const val REASON_LOW_MEMORY = 3
    const val REASON_CRASH = 4
    const val REASON_CRASH_NATIVE = 5
    const val REASON_ANR = 6
    const val REASON_INITIALIZATION_FAILURE = 7
    const val REASON_PERMISSION_CHANGE = 8
    const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
    const val REASON_USER_REQUESTED = 10
    const val REASON_USER_STOPPED = 11
    const val REASON_DEPENDENCY_DIED = 12
    const val REASON_OTHER = 13
    const val REASON_FREEZER = 14

    fun isAbnormalExit(reasonCode: Int): Boolean = reasonCode in setOf(
        REASON_SIGNALED,
        REASON_LOW_MEMORY,
        REASON_CRASH,
        REASON_CRASH_NATIVE,
        REASON_ANR,
        REASON_INITIALIZATION_FAILURE,
        REASON_EXCESSIVE_RESOURCE_USAGE,
        REASON_FREEZER,
    )

    fun snapshot(context: Context, maxEntries: Int = MAX_ENTRIES): ProcessExitSnapshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ProcessExitSnapshot(supported = false, available = false, records = emptyList())
        }
        val uid = context.applicationInfo.uid
        val rows = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching emptyList()
            am.getHistoricalProcessExitReasons(context.packageName, 0, maxEntries.coerceIn(1, 32))
                .asSequence()
                .filter { it.packageUid == uid }
                .take(maxEntries)
                .map { info ->
                    ProcessExitRecord(
                        timestampMs = info.timestamp,
                        reasonCode = info.reason,
                        reasonLabel = reasonLabel(info.reason),
                        status = info.status,
                        importance = info.importance,
                        importanceLabel = importanceLabel(info.importance),
                        pssKb = info.pss.coerceAtLeast(0L),
                        rssKb = info.rss.coerceAtLeast(0L),
                    )
                }
                .sortedByDescending { it.timestampMs }
                .toList()
        }
        return ProcessExitSnapshot(
            supported = true,
            available = rows.isSuccess,
            records = rows.getOrDefault(emptyList()),
        )
    }

    fun reasonLabel(reasonCode: Int): String = when (reasonCode) {
        REASON_EXIT_SELF -> "Process exited voluntarily"
        REASON_SIGNALED -> "Terminated by system signal"
        REASON_LOW_MEMORY -> "Killed by system low memory killer (LMK)"
        REASON_CRASH -> "Uncaught JVM crash"
        REASON_CRASH_NATIVE -> "Native crash"
        REASON_ANR -> "Main thread not responding (ANR)"
        REASON_INITIALIZATION_FAILURE -> "Startup initialization failed"
        REASON_PERMISSION_CHANGE -> "Restarted due to permission change"
        REASON_EXCESSIVE_RESOURCE_USAGE -> "Killed for exceeding background resource limits"
        REASON_USER_REQUESTED -> "Stopped manually by user"
        REASON_USER_STOPPED -> "Force-stopped by system background restrictions"
        REASON_DEPENDENCY_DIED -> "Dependent process exited"
        REASON_FREEZER -> "Terminated while frozen by system"
        REASON_OTHER -> "Other system termination"
        else -> "Unknown reason ($reasonCode)"
    }

    fun importanceLabel(importance: Int): String = when (importance) {
        RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "Foreground"
        RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "Foreground service"
        RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "Visible window"
        RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "Perceptible"
        RunningAppProcessInfo.IMPORTANCE_SERVICE -> "Background service"
        RunningAppProcessInfo.IMPORTANCE_CACHED -> "Cached background"
        RunningAppProcessInfo.IMPORTANCE_GONE -> "Reclaimed"
        else -> "Unknown ($importance)"
    }

    fun formatSummary(snapshot: ProcessExitSnapshot): String {
        if (!snapshot.supported) return "This Android version is below Android 11; process exit reason history is not supported."
        if (!snapshot.available) return "Process exit reason query unavailable."
        if (snapshot.records.isEmpty()) return "No recent process exit records."
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("TaiXu recent process exit history (${snapshot.records.size} entries, non-sensitive metadata only):")
            snapshot.records.forEachIndexed { index, r ->
                val pssMb = "%.1f".format(Locale.US, r.pssKb / 1024.0)
                val rssMb = "%.1f".format(Locale.US, r.rssKb / 1024.0)
                appendLine(
                    "${index + 1}. [${formatter.format(Date(r.timestampMs))}] ${r.reasonLabel} " +
                        "(code=${r.reasonCode}, status=${r.status}, importance=${r.importanceLabel}, " +
                        "PSS=${pssMb}MB, RSS=${rssMb}MB)",
                )
            }
        }.trimEnd()
    }
}
