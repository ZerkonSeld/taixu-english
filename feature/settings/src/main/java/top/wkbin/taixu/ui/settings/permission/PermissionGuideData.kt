package top.wkbin.taixu.ui.settings.permission

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.settings.RomAutostartHelper

/**
 * 厂商保活引导步骤模型
 */
data class PermissionStep(
    val title: String,
    val description: String,
    val tip: String? = null,
)

/**
 * 品牌定义与识别模型
 */
enum class OemBrand(val id: String, val label: String, val osName: String) {
    XIAOMI("xiaomi", "Xiaomi / Redmi", "HyperOS / MIUI"),
    HUAWEI("huawei", "Huawei / Honor", "HarmonyOS / MagicOS"),
    VIVO("vivo", "vivo / iQOO", "OriginOS / Funtouch"),
    OPPO("oppo", "OPPO / OnePlus / realme", "ColorOS / RealmeUI"),
    MEIZU("meizu", "Meizu", "Flyme"),
    SAMSUNG("samsung", "Samsung", "One UI"),
    GENERIC("generic", "Stock / Other brands", "AOSP / Android");

    companion object {
        fun detect(): OemBrand {
            val manufacturer = Build.MANUFACTURER?.lowercase().orEmpty()
            val brand = Build.BRAND?.lowercase().orEmpty()
            val fingerprint = Build.FINGERPRINT?.lowercase().orEmpty()
            val hardware = Build.HARDWARE?.lowercase().orEmpty()
            val combined = "$manufacturer $brand $fingerprint $hardware"

            return when {
                combined.contains("xiaomi") || combined.contains("redmi") ||
                    combined.contains("poco") || combined.contains("miui") -> XIAOMI
                combined.contains("huawei") || combined.contains("honor") ||
                    combined.contains("emui") || combined.contains("magic") -> HUAWEI
                combined.contains("vivo") || combined.contains("iqoo") ||
                    combined.contains("funtouch") || combined.contains("origin") -> VIVO
                combined.contains("oppo") || combined.contains("realme") ||
                    combined.contains("oneplus") || combined.contains("coloros") -> OPPO
                combined.contains("meizu") || combined.contains("flyme") -> MEIZU
                combined.contains("samsung") -> SAMSUNG
                else -> GENERIC
            }
        }
    }
}

/**
 * 保活与权限专题枚举
 */
enum class KeepaliveTopic(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: RuntimeIconName,
) {
    AUTOSTART(
        id = "autostart",
        title = "Auto-start & Background Wake-up",
        subtitle = "Allow the system to automatically start the Sandbox and Agent services at boot or when needed in the background",
        icon = RuntimeIconName.Cpu,
    ),
    BATTERY_UNRESTRICTED(
        id = "battery_unrestricted",
        title = "Unrestricted Battery Optimization",
        subtitle = "Exempt from system power saving and Doze mode to prevent PRoot processes from being frozen when the screen is off",
        icon = RuntimeIconName.Battery,
    ),
    LOCK_RECENTS(
        id = "lock_recents",
        title = "Lock Recent-Apps Card",
        subtitle = "Lock TaiXu in the recent apps list to prevent one-tap cleanup from killing the foreground service",
        icon = RuntimeIconName.Shield,
    ),
    FLOATING_OVERLAY(
        id = "floating_overlay",
        title = "Overlay & Background Pop-ups",
        subtitle = "Allow Build-complete or Agent interaction notifications and windows to pop up while running in the background",
        icon = RuntimeIconName.Terminal,
    ),
    NOTIFICATION(
        id = "notification",
        title = "Notifications & Foreground Persistence",
        subtitle = "Keep the foreground keep-alive service notification visible so the Linux Runtime survives at top priority",
        icon = RuntimeIconName.Chat,
    ),
}

/**
 * 厂商保活与权限引导知识库仓储
 */
object PermissionGuideRepository {

    fun getSteps(brand: OemBrand, topic: KeepaliveTopic): List<PermissionStep> {
        return when (topic) {
            KeepaliveTopic.AUTOSTART -> when (brand) {
                OemBrand.XIAOMI -> listOf(
                    PermissionStep("Open \"App settings\"", "Open system [Settings] ➔ [App settings] ➔ [Permissions] ➔ [Autostart management]."),
                    PermissionStep("Enable \"TaiXu\" auto-start", "Find [TaiXu] in the app list and switch auto-start to [On]."),
                    PermissionStep("Allow apps to wake each other", "Tap into TaiXu details and enable [Allow associated start / wake by other apps] (recommended on HyperOS)."),
                )
                OemBrand.HUAWEI -> listOf(
                    PermissionStep("Open \"App launch management\"", "Go to [Phone Manager] ➔ [App launch management]."),
                    PermissionStep("Switch to manual management", "Find [TaiXu], turn off \"Manage automatically\", and in the pop-up enable all three: [Allow auto-launch], [Allow secondary launch] and [Allow background activity]."),
                )
                OemBrand.VIVO -> listOf(
                    PermissionStep("Open \"Auto-start permission\"", "Go to system [Settings] ➔ [Apps & permissions] ➔ [Permission management] ➔ [Permissions] tab ➔ [Auto-start]."),
                    PermissionStep("Enable TaiXu auto-start", "Find [TaiXu] and allow auto-start."),
                    PermissionStep("Allow high background power usage", "In [Settings] ➔ [Battery] ➔ [High background power consumption], allow TaiXu to keep running in the background."),
                )
                OemBrand.OPPO -> listOf(
                    PermissionStep("Open \"Auto-start management\"", "Go to system [Settings] ➔ [Apps] ➔ [Auto-start management]."),
                    PermissionStep("Allow auto-start and associated start", "Find [TaiXu] and turn on [Allow auto-start] and [Allow associated start]."),
                )
                OemBrand.MEIZU -> listOf(
                    PermissionStep("Open \"Background management\"", "Go to [Phone Manager] ➔ [Permission management] ➔ [Background management]."),
                    PermissionStep("Keep running in background", "Set [TaiXu] to [Allow background running] or [Keep awake in background]."),
                )
                OemBrand.SAMSUNG -> listOf(
                    PermissionStep("Check \"Auto-run apps\"", "Go to [Settings] ➔ [Battery] ➔ [Background usage limits]."),
                    PermissionStep("Remove from sleeping list", "Make sure TaiXu is not in \"Deep sleeping apps\", and add it to the [Never sleeping apps] list."),
                )
                OemBrand.GENERIC -> listOf(
                    PermissionStep("Check system startup items", "In the app details in system Settings, check for an \"Auto-start\" or \"Launch at boot\" permission and allow it."),
                )
            }
            KeepaliveTopic.BATTERY_UNRESTRICTED -> when (brand) {
                OemBrand.XIAOMI -> listOf(
                    PermissionStep("App details power saving policy", "Long-press the TaiXu home screen icon ➔ [App info] ➔ scroll down to [Power saving policy]."),
                    PermissionStep("Set to \"Unrestricted\"", "Choose [Unrestricted] (no background limits; best for PRoot compilation and long Agent thinking)."),
                )
                OemBrand.HUAWEI -> listOf(
                    PermissionStep("Ignore battery optimization", "Go to [Settings] ➔ [Apps] ➔ [Permission management] ➔ top-right menu [Special access] ➔ [Battery optimization]."),
                    PermissionStep("Set to \"Don't optimize\"", "Filter by \"All apps\", find [TaiXu] and set it to [Don't allow]."),
                )
                OemBrand.VIVO -> listOf(
                    PermissionStep("Allow high background power usage", "Go to [Settings] ➔ [Battery] ➔ [Background power management]."),
                    PermissionStep("Enable high power usage", "Find [TaiXu] and choose [Allow high background power usage]."),
                )
                OemBrand.OPPO -> listOf(
                    PermissionStep("Battery power management", "Long-press the TaiXu icon ➔ [App details] ➔ [Power management]."),
                    PermissionStep("Enable all background options", "Check [Allow full background activity] and [Allow foreground wake-up], and turn off \"Deep power saving optimization\"."),
                )
                OemBrand.SAMSUNG -> listOf(
                    PermissionStep("Battery usage mode", "Go to system [Settings] ➔ [Apps] ➔ [TaiXu] ➔ [Battery]."),
                    PermissionStep("Set to \"Unrestricted\"", "Switch from the default \"Optimized\" to [Unrestricted]."),
                )
                else -> listOf(
                    PermissionStep("Ignore battery optimization", "Go to App info ➔ [Battery] ➔ set to [Unrestricted] or request to ignore system battery optimization."),
                )
            }
            KeepaliveTopic.LOCK_RECENTS -> listOf(
                PermissionStep("Open recent apps", "Swipe up from the bottom of the screen and hold (or tap the recent apps button) to open the recent apps card view."),
                PermissionStep("Lock the TaiXu card", "Long-press the TaiXu task card (or pull it down) and tap the small lock 🔒 icon to lock it, preventing the system from killing it during one-tap background cleanup."),
            )
            KeepaliveTopic.FLOATING_OVERLAY -> listOf(
                PermissionStep("Enable overlay / Display over other apps", "Go to [App info] ➔ [Advanced] ➔ [Display over other apps / Floating window] and switch to [Allow]."),
                PermissionStep("Background pop-up permission", "On systems like Xiaomi/vivo, enable [Display pop-up windows while running in background] or [Home screen shortcuts] permission under [Permission management]."),
            )
            KeepaliveTopic.NOTIFICATION -> listOf(
                PermissionStep("Allow notifications & persistent foreground service", "Make sure TaiXu has notification permission. TaiXu starts a persistent foreground service when launching the PRoot Sandbox and the Agent loop, to keep system process priority."),
            )
        }
    }

    /**
     * 检查某项权限在当前系统中的状态
     */
    fun checkStatus(context: Context, topic: KeepaliveTopic): Boolean {
        return when (topic) {
            KeepaliveTopic.BATTERY_UNRESTRICTED -> {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
            KeepaliveTopic.NOTIFICATION -> {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
            KeepaliveTopic.FLOATING_OVERLAY -> {
                Settings.canDrawOverlays(context)
            }
            KeepaliveTopic.AUTOSTART,
            KeepaliveTopic.LOCK_RECENTS -> {
                // Android 无公开 API 直接读取 OEM 私有自启动/最近任务加锁状态
                false
            }
        }
    }

    /**
     * 构建跳转至该专题设置页的 Intent 列表（按优先级降级尝试）
     */
    fun buildLaunchIntents(context: Context, brand: OemBrand, topic: KeepaliveTopic): List<Intent> {
        val pkg = context.packageName
        val label = runCatching {
            context.applicationInfo.loadLabel(context.packageManager).toString()
        }.getOrDefault("TaiXu")
        val romBrand = toRomBrand(brand)
        return when (topic) {
            KeepaliveTopic.AUTOSTART ->
                RomAutostartHelper.buildIntents(pkg, label, romBrand, RomAutostartHelper.RomSettingTopic.AUTOSTART) +
                    appDetailsIntent(pkg)
            KeepaliveTopic.BATTERY_UNRESTRICTED ->
                RomAutostartHelper.buildIntents(pkg, label, romBrand, RomAutostartHelper.RomSettingTopic.BACKGROUND_HIGH_POWER) +
                    listOf(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                        appDetailsIntent(pkg),
                    )
            KeepaliveTopic.FLOATING_OVERLAY -> listOf(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg")),
            ) + RomAutostartHelper.buildIntents(pkg, label, romBrand, RomAutostartHelper.RomSettingTopic.BACKGROUND_POPUP) +
                appDetailsIntent(pkg)
            KeepaliveTopic.NOTIFICATION -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                },
                appDetailsIntent(pkg),
            )
            KeepaliveTopic.LOCK_RECENTS -> listOf(
                // 最近任务加锁不需要跳转，用户直接呼出多任务即可
                appDetailsIntent(pkg),
            )
        }
    }

    private fun toRomBrand(brand: OemBrand): RomAutostartHelper.RomBrand = when (brand) {
        OemBrand.XIAOMI -> RomAutostartHelper.RomBrand.XIAOMI
        OemBrand.HUAWEI -> if (RomAutostartHelper.detectRom() == RomAutostartHelper.RomBrand.HONOR) {
            RomAutostartHelper.RomBrand.HONOR
        } else {
            RomAutostartHelper.RomBrand.HUAWEI
        }
        OemBrand.VIVO -> RomAutostartHelper.RomBrand.VIVO
        OemBrand.OPPO -> RomAutostartHelper.RomBrand.OPPO
        OemBrand.MEIZU -> RomAutostartHelper.RomBrand.MEIZU
        OemBrand.SAMSUNG -> RomAutostartHelper.RomBrand.SAMSUNG
        OemBrand.GENERIC -> RomAutostartHelper.RomBrand.OTHER
    }

    private fun appDetailsIntent(pkg: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
