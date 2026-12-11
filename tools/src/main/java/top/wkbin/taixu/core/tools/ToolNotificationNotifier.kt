package top.wkbin.taixu.core.tools

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import java.io.File
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import top.wkbin.taixu.core.common.text.safeTake
/**
 * 插件与工具安装系统通知栏控制器
 * 实时同步并发安装进度、完成与失败状态到 Android 系统通知栏。
 */
@SuppressLint("MissingPermission")
class ToolNotificationNotifier(
    private val context: Context,
) : ServiceNotificationSink {
    private val notificationManager = NotificationManagerCompat.from(context)
    private val channelId = "taixu_tool_install"
    private val appLogo: Bitmap? by lazy {
        context.applicationInfo.icon.takeIf { it != 0 }?.let { iconRes ->
            runCatching { BitmapFactory.decodeResource(context.resources, iconRes) }.getOrNull()
        }
    }

    init {
        createChannel()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            channelId,
            "Plugin and Tool installation progress",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows installation and update progress of AI Tools and Plugins inside the TaiXu PRoot Sandbox"
            setShowBadge(false)
        }
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        systemManager?.createNotificationChannel(channel)
    }

    fun showProgress(toolId: String, toolName: String, message: String, progress: Float?) {
        val notificationId = toolNotificationId(toolId)
        val pendingIntent = getLaunchIntent()

        val progressPercent = ((progress ?: 0f) * 100).toInt().coerceIn(0, 100)
        val isIndeterminate = progress == null

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("Installing $toolName")
            .setContentText(message)
            .setLargeIcon(appLogo)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent, isIndeterminate)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        try {
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Android 13+ 通知权限未授权时忽略
        }
    }

    fun showSuccess(toolId: String, toolName: String, version: String?) {
        val notificationId = toolNotificationId(toolId)
        val pendingIntent = getLaunchIntent()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("$toolName installed")
            .setContentText("Version ${version ?: "ready"}, ready to use from the console or Tool Center")
            .setLargeIcon(appLogo)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        try {
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showFailed(toolId: String, toolName: String, error: String) {
        val notificationId = toolNotificationId(toolId)
        val pendingIntent = getLaunchIntent()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("$toolName installation failed")
            .setContentText(error.safeTake(120))
            .setLargeIcon(appLogo)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        try {
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancel(toolId: String) {
        try {
            notificationManager.cancel(toolNotificationId(toolId))
        } catch (_: Exception) {
        }
    }

    // ==================== 工坊工程构建通知 ====================
    private val buildChannelId = "taixu_build_result"

    init {
        createBuildChannel()
    }

    private fun createBuildChannel() {
        val channel = NotificationChannel(
            buildChannelId,
            "Workshop project Build results",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Shows compile success or failure results for Android / Flutter projects in the TaiXu Workshop"
            setShowBadge(true)
        }
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        systemManager?.createNotificationChannel(channel)
    }

    fun showBuildProgress(projectName: String, step: String) {
        val notificationId = buildNotificationId(projectName)
        val pendingIntent = getLaunchIntent()
        val builder = NotificationCompat.Builder(context, buildChannelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("🔨 Compiling $projectName")
            .setContentText(step)
            .setLargeIcon(appLogo)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, 0, true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        try {
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showBuildSuccess(projectName: String, apkPath: String?) {
        val notificationId = buildNotificationId(projectName)
        val pendingIntent = apkPath?.let { getApkInstallIntent(File(it)) } ?: getLaunchIntent()
        val builder = NotificationCompat.Builder(context, buildChannelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("✅ $projectName compiled successfully")
            .setContentText(if (apkPath != null) "APK generated, tap to install on your phone" else "Build complete")
            .setLargeIcon(appLogo)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
        try {
            // Some Android/OEM notification managers keep the previous ongoing
            // notification row when it is changed in-place to a non-ongoing one.
            // Remove the progress row first so a completed build cannot remain
            // stuck on the last "copying to Download" message.
            notificationManager.cancel(notificationId)
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showBuildFailed(projectName: String, error: String) {
        val notificationId = buildNotificationId(projectName)
        val pendingIntent = getLaunchIntent()
        val builder = NotificationCompat.Builder(context, buildChannelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("❌ $projectName compilation failed")
            .setContentText(error.safeTake(120))
            .setLargeIcon(appLogo)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
        try {
            notificationManager.cancel(notificationId)
            notificationManager.notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancelBuildNotification(projectName: String) {
        try {
            notificationManager.cancel(buildNotificationId(projectName))
        } catch (_: Exception) {
        }
    }

    private fun buildNotificationId(projectName: String): Int {
        return 30000 + (projectName.hashCode() and 0x7FFF)
    }

    private fun toolNotificationId(toolId: String): Int {
        return 20000 + (toolId.hashCode() and 0x7FFF)
    }

    private fun getLaunchIntent(): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun getApkInstallIntent(apk: File): PendingIntent? {
        if (!apk.isFile || apk.length() <= 0L) return null
        val stagedApk = runCatching { stageApkForInstall(apk) }.getOrNull() ?: return getLaunchIntent()
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", stagedApk)
        }.getOrNull() ?: return getLaunchIntent()
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("APK", uri)
        }
        return PendingIntent.getActivity(
            context,
            (stagedApk.absolutePath.hashCode() and 0x7FFF) + 40000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun stageApkForInstall(apk: File): File {
        val dir = File(context.cacheDir, "notification-apk-installs").apply { mkdirs() }
        val now = System.currentTimeMillis()
        dir.listFiles()
            .orEmpty()
            .filter { it.isFile && now - it.lastModified() > 24 * 60 * 60 * 1000L }
            .forEach { it.delete() }
        val staged = File(dir, "${apk.nameWithoutExtension}-$now-${apk.length()}.apk")
        apk.inputStream().use { input -> staged.outputStream().use { output -> input.copyTo(output) } }
        check(staged.isFile && staged.length() == apk.length()) { "APK temporary copy is incomplete" }
        return staged
    }

    // ==================== 插件网关服务常驻通知 ====================
    private val serviceChannelId = "taixu_tool_service"

    init {
        createServiceChannel()
    }

    private fun createServiceChannel() {
        val channel = NotificationChannel(
            serviceChannelId,
            "Plugin gateway service",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows the running status of the in-Sandbox Plugin local gateway; disappears automatically when the service stops"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        systemManager?.createNotificationChannel(channel)
    }

    /** 网关启动后贴一条常驻通知；停止时由 [hideService] 撤销。内容不含 Token 或任何凭据。 */
    override fun showService(distroId: String, toolId: String, toolName: String, detail: String) {
        rememberService(distroId, toolId)
        val stop = PendingIntent.getBroadcast(
            context,
            serviceNotificationId(distroId, toolId),
            Intent(ToolServiceNotificationContract.ACTION_STOP)
                .setPackage(context.packageName)
                .putExtra(ToolServiceNotificationContract.EXTRA_TOOL_ID, toolId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, serviceChannelId)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle("$toolName gateway running")
            .setContentText(detail)
            .setLargeIcon(appLogo)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(getLaunchIntent())
            .addAction(context.applicationInfo.icon, "Stop", stop)
        try {
            notificationManager.notify(serviceNotificationId(distroId, toolId), builder.build())
        } catch (_: SecurityException) {
        }
    }

    override fun hideService(distroId: String, toolId: String) {
        forgetService(distroId, toolId)
        try {
            notificationManager.cancel(serviceNotificationId(distroId, toolId))
        } catch (_: Exception) {
        }
    }

    override fun hideAllServices() = serviceNotifications().forEach { (distroId, toolId) -> hideService(distroId, toolId) }

    /**
     * 已贴出但尚未撤销的服务通知，以 `distro:toolId` 记账。通知在 App 进程死后仍留在通知栏，
     * 因此跨进程用 SharedPreferences 保留，供崩溃/换代/切发行版后的对账。
     */
    override fun serviceNotifications(): Set<Pair<String, String>> = servicePreferences()
        .getStringSet(SERVICE_KEY, emptySet()).orEmpty()
        .mapNotNull { entry -> entry.split(':', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
        .toSet()

    private fun rememberService(distroId: String, toolId: String) {
        val current = servicePreferences().getStringSet(SERVICE_KEY, emptySet()).orEmpty().toMutableSet()
        if (current.add("$distroId:$toolId")) servicePreferences().edit().putStringSet(SERVICE_KEY, current).apply()
    }

    private fun forgetService(distroId: String, toolId: String) {
        val current = servicePreferences().getStringSet(SERVICE_KEY, emptySet()).orEmpty().toMutableSet()
        if (current.remove("$distroId:$toolId")) servicePreferences().edit().putStringSet(SERVICE_KEY, current).apply()
    }

    private fun servicePreferences() = context.getSharedPreferences(SERVICE_PREFS, Context.MODE_PRIVATE)

    private fun serviceNotificationId(distroId: String, toolId: String): Int =
        50000 + ("$distroId:$toolId".hashCode() and 0x7FFF)

    private companion object {
        const val SERVICE_PREFS = "taixu_tool_service_notifications"
        const val SERVICE_KEY = "posted"
    }
}
