package top.wkbin.taixu.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import top.wkbin.taixu.core.model.ApprovalMode
import top.wkbin.taixu.core.model.RunMode
import top.wkbin.taixu.core.model.RunningSendMode
import top.wkbin.taixu.feature.settings.R
import top.wkbin.taixu.ui.components.RuntimeIconName

@Composable
internal fun ApprovalModeSelectorRow(mode: ApprovalMode, onModeChange: (ApprovalMode) -> Unit) {
    val options = listOf(ApprovalMode.REQUEST, ApprovalMode.ASSISTED, ApprovalMode.FULL_ACCESS)
    top.wkbin.taixu.ui.components.RuntimeOverlayDropdownPreference(
        title = resolveLegacyString("Global Tool permissions"),
        summary = resolveLegacyString("Changes sync immediately and override all Sessions; per-chat toggles at the top of a chat will be overridden by the next global change."),
        items = listOf("Ask for approval", "Approve for me", "Full access").map { resolveLegacyString(it) },
        selectedIndex = options.indexOf(mode),
        startAction = { SettingsRowIcon(RuntimeIconName.Shield) },
        onSelectedIndexChange = { onModeChange(options[it]) },
    )
}

@Composable
internal fun RunModeSelectorRow(mode: RunMode, onModeChange: (RunMode) -> Unit) {
    val options = listOf(RunMode.BUILD, RunMode.PLAN)
    top.wkbin.taixu.ui.components.RuntimeOverlayDropdownPreference(
        title = resolveLegacyString("Default run intent for new Sessions"),
        summary = resolveLegacyString("Only used as the initial value for new Sessions; existing Sessions can be switched individually at the top of the chat."),
        items = listOf("Build", "Plan").map { resolveLegacyString(it) },
        selectedIndex = options.indexOf(mode),
        startAction = { SettingsRowIcon(RuntimeIconName.Code) },
        onSelectedIndexChange = { onModeChange(options[it]) },
    )
}

@Composable
internal fun RunningSendModeSelectorRow(mode: RunningSendMode, onModeChange: (RunningSendMode) -> Unit) {
    val options = listOf(RunningSendMode.QUEUE, RunningSendMode.STEER)
    top.wkbin.taixu.ui.components.RuntimeOverlayDropdownPreference(
        title = stringResource(R.string.agent_running_send_mode_title),
        summary = stringResource(when (mode) {
            RunningSendMode.QUEUE -> R.string.agent_running_send_mode_queue_description
            RunningSendMode.STEER -> R.string.agent_running_send_mode_steer_description
        }),
        items = listOf(stringResource(R.string.agent_running_send_mode_queue), stringResource(R.string.agent_running_send_mode_steer)),
        selectedIndex = options.indexOf(mode),
        startAction = { SettingsRowIcon(RuntimeIconName.Tune) },
        onSelectedIndexChange = { onModeChange(options[it]) },
    )
}
