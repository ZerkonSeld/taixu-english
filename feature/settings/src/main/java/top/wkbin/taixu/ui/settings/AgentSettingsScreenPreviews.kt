package top.wkbin.taixu.ui.settings

import android.content.res.Configuration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable
import top.wkbin.taixu.ui.components.FoldablePreviews
import top.wkbin.taixu.ui.components.RuntimePreview

@FoldablePreviews
@Preview(name = "Narrow screen · Large font", widthDp = 360, heightDp = 800, fontScale = 1.3f, locale = "zh")
@Preview(name = "Dark · English", widthDp = 412, heightDp = 892, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "en")
@Composable
private fun AgentSettingsScreenPreview() {
    RuntimePreview {
        AgentSettingsScreen(onBack = { })
    }
}

@FoldablePreviews
@Preview(name = "Narrow screen · Large font", widthDp = 360, heightDp = 800, fontScale = 1.3f, locale = "zh")
@Preview(name = "Dark · English", widthDp = 412, heightDp = 892, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "en")
@Composable
private fun AgentSubagentSettingsPreview() {
    RuntimePreview {
        AgentSettingsScreen(onBack = { }, category = AgentSettingsCategory.SUBAGENTS)
    }
}

@FoldablePreviews
@Preview(name = "Narrow screen · Large font", widthDp = 360, heightDp = 800, fontScale = 1.3f, locale = "zh")
@Preview(name = "Dark · English", widthDp = 412, heightDp = 892, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "en")
@Composable
private fun AgentSkillSettingsPreview() {
    RuntimePreview {
        AgentSettingsScreen(onBack = { }, category = AgentSettingsCategory.SKILLS)
    }
}
