package top.wkbin.taixu.runtime.notice

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import java.security.SecureRandom
import java.util.Locale

/**
 * 系统通知收件箱运行时中心：
 * 管理开关状态、系统通知使用权检测、匿名键摘要以及只读摘要格式化。
 */
object NoticeInboxCenter {
    private const val PREFS_NAME = "taixu_notice_inbox_prefs"
    private const val KEY_ENABLED = "enabled"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    var listenerConnected: Boolean = false
        internal set

    private val inbox = NoticeInbox()
    private val ids: NoticeIds by lazy {
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        NoticeIds(secret)
    }

    fun initialize(context: Context) {
        val app = context.applicationContext
        appContext = app
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        enabled = prefs.getBoolean(KEY_ENABLED, false)
    }

    fun isEnabled(): Boolean = enabled

    fun setEnabled(context: Context, value: Boolean) {
        val app = context.applicationContext
        appContext = app
        enabled = value
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, value)
            .apply()
        if (!value) {
            inbox.clear()
        }
    }

    fun isListenerGranted(context: Context): Boolean = runCatching {
        val component = ComponentName(context.packageName, TaiXuNotificationListenerService::class.java.name)
        val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        if (raw.isBlank()) return@runCatching false
        raw.split(':').any { token ->
            val parsed = ComponentName.unflattenFromString(token.trim())
            parsed != null && parsed.packageName == component.packageName && parsed.className == component.className
        }
    }.getOrDefault(false)

    fun isDeviceUnlocked(context: Context): Boolean = runCatching {
        val kg = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        kg == null || !kg.isDeviceLocked
    }.getOrDefault(true)

    fun access(context: Context): NoticeAccess = NoticeAccess(
        enabled = enabled,
        granted = isListenerGranted(context),
        unlocked = isDeviceUnlocked(context),
    )

    fun cachedCount(): Int = inbox.size()

    fun clear() {
        inbox.clear()
    }

    fun statusSummary(context: Context): String {
        val acc = access(context)
        return when {
            !acc.enabled -> "Disabled (when enabled together with system notification access, lets the Agent read recent non-sensitive system notifications)"
            !acc.granted -> "Switch is on, but system \"Notification access\" has not been granted yet"
            !listenerConnected -> "Notification access granted; waiting for the system to bind the listener service"
            else -> "Running · ${inbox.size()} notifications cached in memory (verification code and password notifications are blocked automatically)"
        }
    }

    fun openListenerSettings(context: Context): Boolean = runCatching {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    internal fun recordNotification(
        packageName: String,
        appLabel: String,
        rawKey: String,
        postedAtMs: Long,
        text: String,
    ) {
        inbox.add(
            packageName = packageName,
            appLabel = appLabel,
            anonKey = ids.digest("notice", "$packageName\u0000$rawKey"),
            postedAtMs = postedAtMs,
            text = text,
        )
    }

    internal fun removeNotification(packageName: String, rawKey: String) {
        inbox.remove(ids.digest("notice", "$packageName\u0000$rawKey"))
    }

    fun readRecentSummary(
        context: Context? = null,
        packageFilter: String? = null,
        limit: Int = 15,
    ): String {
        val ctx = context?.applicationContext ?: appContext
            ?: return "System notification inbox has not finished app initialization."
        val acc = access(ctx)
        if (!acc.enabled) {
            return "System notification inbox is not enabled. Guide the user to enable it in \"Settings → Phone Operation Model → System Notification Inbox\"."
        }
        if (!acc.granted) {
            return "System \"Notification access\" not granted yet. Guide the user to authorize TaiXu to read notifications in Settings, then retry."
        }
        if (!acc.unlocked) {
            return "The device is locked; reading system notifications is refused for privacy protection. Unlock the device and retry."
        }
        val items = inbox.snapshot(packageFilter = packageFilter, limit = limit)
        if (items.isEmpty()) {
            val hint = if (packageFilter.isNullOrBlank()) "No readable system notifications recently" else "No readable notifications from app $packageFilter recently"
            return "$hint (note: verification codes, dynamic codes, passwords and persistent foreground notifications are filtered automatically)."
        }
        val now = System.currentTimeMillis()
        return buildString {
            appendLine("Recent system notifications (${items.size} total, verification code/password ones blocked automatically):")
            items.forEachIndexed { idx, item ->
                val agoSec = ((now - item.latestAtMs).coerceAtLeast(0L)) / 1000L
                val timeTag = when {
                    agoSec < 60L -> "${agoSec}s ago"
                    agoSec < 3600L -> "${agoSec / 60L} min ago"
                    else -> String.format(Locale.ROOT, "%.1f h ago", agoSec / 3600.0)
                }
                val body = item.segments.joinToString(" | ") { it.text }
                appendLine("${idx + 1}. [${item.appLabel}] (${item.packageName}) · $timeTag")
                appendLine("   $body")
            }
        }.trimEnd()
    }
}
