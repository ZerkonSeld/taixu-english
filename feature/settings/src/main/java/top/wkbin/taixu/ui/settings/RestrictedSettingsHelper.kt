package top.wkbin.taixu.ui.settings

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

enum class RestrictedSettingsState {
    /** 商店安装、Android 13 以下或已在应用信息页放行「允许受限制的设置」。 */
    CLEAR,

    /** 侧载包仍处于受限锁定状态，且尚未触发过灰显弹窗（应用详情右上角暂不显示放行项）。 */
    GUARDED,

    /** 用户已点击过灰色受限开关，系统详情右上角 ⋮ 现已可点击「允许受限制的设置」。 */
    ACKNOWLEDGED,

    /** 系统拒绝读取或返回未知 ROM 状态。 */
    UNKNOWN,
}

/**
 * Android 13+ 侧载安装包「受限制的设置（`android:access_restricted_settings`）」状态探测与解锁指引。
 */
object RestrictedSettingsHelper {
    private const val OP_ACCESS_RESTRICTED_SETTINGS = "android:access_restricted_settings"

    // PackageInstaller.PACKAGE_SOURCE_* (API 33+)
    internal const val PACKAGE_SOURCE_OTHER = 1
    internal const val PACKAGE_SOURCE_STORE = 2
    internal const val PACKAGE_SOURCE_LOCAL_FILE = 3
    internal const val PACKAGE_SOURCE_DOWNLOADED_FILE = 4

    @Volatile
    private var packageSourceLoaded = false

    @Volatile
    private var cachedPackageSource: Int? = null

    private fun readPackageSourceCached(context: Context): Int? {
        if (!packageSourceLoaded) {
            cachedPackageSource = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getInstallSourceInfo(context.packageName).packageSource
                } else {
                    null
                }
            }.getOrNull()
            packageSourceLoaded = true
        }
        return cachedPackageSource
    }

    fun evaluateState(sdkInt: Int, mode: Int?, packageSource: Int?): RestrictedSettingsState {
        if (sdkInt < Build.VERSION_CODES.TIRAMISU) return RestrictedSettingsState.CLEAR
        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> RestrictedSettingsState.CLEAR
            AppOpsManager.MODE_ERRORED -> RestrictedSettingsState.GUARDED
            AppOpsManager.MODE_IGNORED -> RestrictedSettingsState.ACKNOWLEDGED
            AppOpsManager.MODE_DEFAULT -> when (packageSource) {
                PACKAGE_SOURCE_LOCAL_FILE, PACKAGE_SOURCE_DOWNLOADED_FILE -> RestrictedSettingsState.GUARDED
                PACKAGE_SOURCE_STORE, PACKAGE_SOURCE_OTHER -> RestrictedSettingsState.CLEAR
                else -> RestrictedSettingsState.UNKNOWN
            }
            else -> RestrictedSettingsState.UNKNOWN
        }
    }

    fun readState(context: Context): RestrictedSettingsState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return RestrictedSettingsState.CLEAR
        val mode = runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return RestrictedSettingsState.UNKNOWN
            appOps.unsafeCheckOpRawNoThrow(
                OP_ACCESS_RESTRICTED_SETTINGS,
                Process.myUid(),
                context.packageName,
            )
        }.getOrNull() ?: return RestrictedSettingsState.UNKNOWN
        val source = if (mode == AppOpsManager.MODE_DEFAULT) readPackageSourceCached(context) else null
        return evaluateState(Build.VERSION.SDK_INT, mode, source)
    }

    fun guidanceSummary(state: RestrictedSettingsState): String? = when (state) {
        RestrictedSettingsState.CLEAR -> null
        RestrictedSettingsState.GUARDED ->
            "This install triggered Android 13+ \"Restricted settings\" protection: if the Accessibility or overlay toggle is grayed out, tap the gray toggle once to show the system prompt, then tap the button below to open \"App info\", top-right ⋮ → \"Allow restricted settings\"."
        RestrictedSettingsState.ACKNOWLEDGED ->
            "The system restriction prompt has been shown: tap the button below to open TaiXu's \"App info\" page, then tap the ⋮ menu at the top right and choose \"Allow restricted settings\" to enable Accessibility and overlay."
        RestrictedSettingsState.UNKNOWN -> null
    }

    fun openAppDetails(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
}
