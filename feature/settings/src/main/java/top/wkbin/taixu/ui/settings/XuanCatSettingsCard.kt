package top.wkbin.taixu.ui.settings

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import top.wkbin.taixu.core.common.mascot.XuanCatOverlayController
import top.wkbin.taixu.core.datastore.XuanCatConfig
import top.wkbin.taixu.core.datastore.XuanCatPreferences
import top.wkbin.taixu.core.model.XuanCatDisplayMode
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOverlayDropdownPreference
import top.wkbin.taixu.ui.components.RuntimeTextButton
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun XuanCatSettingsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = previewOrNull { koinInject<XuanCatPreferences>() }
    val overlayController = previewOrNull { koinInject<XuanCatOverlayController>() }
    val config by prefs?.config?.collectAsStateWithLifecycle(XuanCatConfig())
        ?: previewStateOf(XuanCatConfig())
    var showPermissionDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Settings.canDrawOverlays(context)) {
            scope.launch {
                prefs?.setOverlayEnabled(true)
                overlayController?.syncOverlay(true)
            }
        } else {
            Toast.makeText(context, "Overlay permission not granted", Toast.LENGTH_SHORT).show()
        }
    }

    PersonalizationSection("Xuan Kitty") {
        PreferenceSegments {
            row {
                PersonalizationToggle(
                    icon = RuntimeIconName.Chat,
                    title = "Show Xuan Kitty on chat page",
                    subtitle = "On the welcome page and above the input box",
                    checked = config.showInChatWelcome || config.perchOnComposer,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            prefs?.setShowInChatWelcome(enabled)
                            prefs?.setPerchOnComposer(enabled)
                        }
                    },
                )
            }
            row {
                PersonalizationToggle(
                    icon = RuntimeIconName.Brain,
                    title = "Use Xuan Kitty avatar for floating chat",
                    subtitle = "Shown when the floating window is collapsed",
                    checked = config.floatingChatAvatar,
                    onCheckedChange = { enabled -> scope.launch { prefs?.setFloatingChatAvatar(enabled) } },
                )
            }
            row {
                PersonalizationToggle(
                    icon = RuntimeIconName.OpenInNew,
                    title = "Floating Desktop Xuan Kitty",
                    subtitle = "Show over other apps",
                    checked = config.overlayEnabled,
                    onCheckedChange = { enabled ->
                        when {
                            !enabled -> scope.launch {
                                prefs?.setOverlayEnabled(false)
                                overlayController?.stopOverlay()
                            }
                            Settings.canDrawOverlays(context) -> scope.launch {
                                prefs?.setOverlayEnabled(true)
                                overlayController?.syncOverlay(true)
                            }
                            else -> showPermissionDialog = true
                        }
                    },
                )
            }
            if (config.overlayEnabled) {
                row {
                    val modes = XuanCatDisplayMode.entries
                    RuntimeOverlayDropdownPreference(
                        items = modes.map { resolveLegacyString(it.label) },
                        selectedIndex = modes.indexOf(config.displayMode).coerceAtLeast(0),
                        title = resolveLegacyString("Display mode"),
                        startAction = { SettingsRowIcon(RuntimeIconName.Tune) },
                        onSelectedIndexChange = { idx ->
                            scope.launch {
                                prefs?.setDisplayMode(modes[idx])
                                overlayController?.syncOverlay(true)
                            }
                        },
                    )
                }
            }
        }
    }

    if (showPermissionDialog) {
        RuntimeAlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("Overlay permission required") },
            confirmButton = {
                RuntimeTextButton(onClick = {
                    showPermissionDialog = false
                    runCatching {
                        permissionLauncher.launch(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()),
                        )
                    }
                }) { Text("Grant") }
            },
            dismissButton = {
                RuntimeTextButton(onClick = { showPermissionDialog = false }) { Text("Cancel") }
            },
        )
    }
}
