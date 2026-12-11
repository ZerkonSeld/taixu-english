package top.wkbin.taixu.ui.workflow

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import top.wkbin.taixu.core.model.workflow.WorkflowNodeType
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.theme.semanticColors

data class NodeVisualTheme(
    val accentColor: Color,
    val icon: RuntimeIconName,
    val tag: String,
)

@Composable
fun WorkflowNodeType.visualTheme(): NodeVisualTheme {
    val sem = semanticColors()
    return when (this) {
        WorkflowNodeType.PLUGIN_ACTION -> NodeVisualTheme(sem.agent, RuntimeIconName.Extension, "Plugin action")
        WorkflowNodeType.TRIGGER -> NodeVisualTheme(sem.success, RuntimeIconName.Play, "Trigger")
        WorkflowNodeType.BASH_COMMAND -> NodeVisualTheme(sem.info, RuntimeIconName.Terminal, "Shell command")
        WorkflowNodeType.PROCESS_SERVICE -> NodeVisualTheme(RuntimeTheme.colorScheme.primary, RuntimeIconName.Server, "Resident service")
        WorkflowNodeType.AGENT_INFERENCE -> NodeVisualTheme(sem.agent, RuntimeIconName.Sparkles, "AI reasoning")
        WorkflowNodeType.SUBAGENT_DELEGATE -> NodeVisualTheme(sem.categorical[10], RuntimeIconName.Hub, "sub-agent")
        WorkflowNodeType.TAIXU_BUILD -> NodeVisualTheme(sem.warning, RuntimeIconName.Package, "offline build")
        WorkflowNodeType.CONDITION_BRANCH -> NodeVisualTheme(sem.categorical[3], RuntimeIconName.GitBranch, "Conditional branch")
        WorkflowNodeType.HUMAN_APPROVAL -> NodeVisualTheme(RuntimeTheme.colorScheme.error, RuntimeIconName.Alert, "Manual gate")
        WorkflowNodeType.HOST_ACTION -> NodeVisualTheme(sem.categorical[8], RuntimeIconName.Android, "Host system")
        WorkflowNodeType.DELAY -> NodeVisualTheme(RuntimeTheme.colorScheme.onSurfaceVariant, RuntimeIconName.Alarm, "Delay")
        WorkflowNodeType.SET_VARIABLE -> NodeVisualTheme(sem.code, RuntimeIconName.Tune, "Set variables")
        WorkflowNodeType.TERMINAL_OUTPUT -> NodeVisualTheme(sem.categorical[5], RuntimeIconName.Check, "Result output")
    }
}
