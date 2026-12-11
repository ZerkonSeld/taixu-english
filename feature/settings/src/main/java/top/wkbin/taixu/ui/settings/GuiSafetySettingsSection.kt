package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.runtime.gui.GuiSafetyMode
import top.wkbin.taixu.runtime.gui.GuiSafetyUnlocks
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeRadioPreference
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.settings.LocalizedText as Text

@Composable
internal fun GuiSafetySettingsSection(
    mode: GuiSafetyMode,
    unlocks: GuiSafetyUnlocks,
    onSelectMode: (GuiSafetyMode) -> Unit,
    onUpdateUnlocks: (GuiSafetyUnlocks) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RuntimeSectionTitle("GUI native safety fence")
        RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            RuntimeRadioPreference(
                title = "Confirm every time (ASK)",
                summary = "Every sensitive button involving payment, transfer, deletion, authorization, etc. requires confirmation every time",
                selected = mode == GuiSafetyMode.ASK,
                onClick = { onSelectMode(GuiSafetyMode.ASK) },
            )
            RuntimeRadioPreference(
                title = "Allow per turn (TASK · recommended)",
                summary = "After one confirmation in a Task, ordinary actions are allowed; resets automatically when the Task ends",
                selected = mode == GuiSafetyMode.TASK,
                onClick = { onSelectMode(GuiSafetyMode.TASK) },
            )
            RuntimeRadioPreference(
                title = "Always allow (ALWAYS)",
                summary = "Skips sensitive-button confirmation; hard blocks on protected system pages and password fields still apply",
                selected = mode == GuiSafetyMode.ALWAYS,
                onClick = { onSelectMode(GuiSafetyMode.ALWAYS) },
            )
        }
        RuntimeCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
            ToggleRow(
                icon = RuntimeIconName.Shield,
                title = "Allow operating protected system pages",
                subtitle = "When off, blocks system permission dialogs, accessibility/developer options, package installers and security center (off by default)",
                checked = unlocks.allowSystemPages,
                change = { onUpdateUnlocks(unlocks.copy(allowSystemPages = it)) },
            )
            ToggleRow(
                icon = RuntimeIconName.Shield,
                title = "Allow auto-typing into secret fields",
                subtitle = "When off, blocks pasting into password, payment PIN and verification code fields (off by default)",
                checked = unlocks.allowSecretFields,
                change = { onUpdateUnlocks(unlocks.copy(allowSecretFields = it)) },
            )
            ToggleRow(
                icon = RuntimeIconName.Terminal,
                title = "Allow operating TaiXu's own UI",
                subtitle = "When off, prevents Host GUI tools from tapping TaiXu's own settings or chat screens (off by default)",
                checked = unlocks.allowOwnApp,
                change = { onUpdateUnlocks(unlocks.copy(allowOwnApp = it)) },
            )
        }
        Text(
            "The safety fence intercepts Prompt Injection lures before taps and pastes, and masks password field echoes in the floating HUD as ••••.",
            style = RuntimeTheme.typography.bodySmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
    }
}
