package top.wkbin.taixu.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.feature.settings.R
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimePreview

/** Mirrors the four navigation entries in the user's density comparison, without a ViewModel. */
@Preview(name = "Default density · 360dp", widthDp = 360, heightDp = 760, locale = "zh")
@Preview(name = "Small screen · 320dp", widthDp = 320, heightDp = 760, locale = "zh")
@Preview(name = "Large font · 360dp", widthDp = 360, heightDp = 760, fontScale = 1.3f, locale = "zh")
@Preview(name = "English", widthDp = 360, heightDp = 760, locale = "en")
@Composable
private fun SettingsDensityPreview() {
    RuntimePreview {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            PersonalizationSection("Model profiles and Providers") {
                PreferenceSurface(last = false) {
                    SettingsRow(RuntimeIconName.Model, "Model profile management",
                        stringResource(R.string.settings_nav_models_summary), onClick = {})
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(RuntimeIconName.Cpu, "Local LLM",
                        stringResource(R.string.settings_nav_local_summary), onClick = {})
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(RuntimeIconName.Chat, "Quick phrases & common commands",
                        stringResource(R.string.settings_nav_phrases_summary), onClick = {})
                }
                PreferenceSurface(first = false) {
                    SettingsRow(RuntimeIconName.NavDashboard, "Statistics & usage analysis",
                        stringResource(R.string.settings_nav_stats_summary), onClick = {})
                }
            }
            // Same rows as the settings home, so nav-entry density is judged side by side.
            PersonalizationSection("Home navigation entries · tinted icons") {
                PreferenceSurface(last = false) {
                    SettingsRow(RuntimeIconName.Brain, "Agents and ecosystem",
                        stringResource(R.string.settings_nav_agents_summary),
                        onClick = {}, tonalIcon = true)
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(RuntimeIconName.Server, "Linux environment",
                        stringResource(R.string.settings_nav_linux_summary),
                        onClick = {}, tonalIcon = true)
                }
                PreferenceSurface(first = false) {
                    SettingsRow(RuntimeIconName.Admin, "Diagnostics and system",
                        stringResource(R.string.settings_nav_diagnostics_summary),
                        onClick = {}, tonalIcon = true)
                }
            }
        }
    }
}
