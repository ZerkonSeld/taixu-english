package top.wkbin.taixu.ui.settings

import androidx.compose.ui.res.stringResource
import top.wkbin.taixu.feature.settings.R
import androidx.compose.runtime.Composable
import top.wkbin.taixu.ui.components.RuntimeIconName
/**
 * 二级子页 1：智能体与 AI 模型生态
 */
@Composable
fun AgentEcoSettingsScreen(
    onBack: () -> Unit,
    onOpenModelProfiles: () -> Unit,
    onOpenLocalLlm: () -> Unit,
    onOpenAgentSettings: () -> Unit,
    onOpenSubagentSettings: () -> Unit,
    onOpenSkillSettings: () -> Unit,
    onOpenMcpSettings: () -> Unit,
    onOpenQuickPhrases: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenPhoneAgent: () -> Unit,
) {
    PersonalizationScaffold(stringResource(R.string.personal_agents_title), onBack) {
        item {
            PersonalizationSection("Models & Chat") {
                PreferenceSurface(first = true, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Model,
                        title = "Model profile management",
                        subtitle = stringResource(R.string.settings_nav_models_summary),
                        onClick = onOpenModelProfiles, tonalIcon = true,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Cpu,
                        title = "Local LLM",
                        subtitle = stringResource(R.string.settings_nav_local_summary),
                        onClick = onOpenLocalLlm, tonalIcon = true,
                    )
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(
                        icon = RuntimeIconName.Chat,
                        title = "Quick phrases & common commands",
                        subtitle = stringResource(R.string.settings_nav_phrases_summary),
                        onClick = onOpenQuickPhrases, tonalIcon = true,
                    )
                }
                PreferenceSurface(first = false, last = true) {
                    SettingsRow(
                        icon = RuntimeIconName.NavDashboard,
                        title = "Statistics & usage analysis",
                        subtitle = stringResource(R.string.settings_nav_stats_summary),
                        onClick = onOpenStats, tonalIcon = true,
                    )
                }
            }
        }

        item {
            PersonalizationSection("Virtual display") {
                PreferenceSurface(first = true, last = true) {
                    PhoneAgentSettingsEntry(onOpen = onOpenPhoneAgent)
                }
            }
        }

        item {
            PersonalizationSection("Agent capabilities") {
                PreferenceSurface(first = true, last = false) {
                    SettingsRow(icon = RuntimeIconName.Bot, title = "Agent execution & context", subtitle = stringResource(R.string.settings_nav_execution_summary), onClick = onOpenAgentSettings, tonalIcon = true)
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(icon = RuntimeIconName.Bot, title = "Sub-agent roles", subtitle = stringResource(R.string.settings_nav_roles_summary), onClick = onOpenSubagentSettings, tonalIcon = true)
                }
                PreferenceSurface(first = false, last = false) {
                    SettingsRow(icon = RuntimeIconName.Sparkles, title = "Skills library", subtitle = stringResource(R.string.settings_nav_skills_summary), onClick = onOpenSkillSettings, tonalIcon = true)
                }
                PreferenceSurface(first = false, last = true) {
                    SettingsRow(
                        icon = RuntimeIconName.Network,
                        title = "MCP protocol ecosystem & services",
                        subtitle = stringResource(R.string.settings_nav_mcp_summary),
                        onClick = onOpenMcpSettings, tonalIcon = true,
                    )
                }
            }
        }
    }
}
