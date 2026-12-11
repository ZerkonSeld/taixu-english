package top.wkbin.taixu.ui.workflow

import top.wkbin.taixu.core.model.workflow.WorkflowNodeType
import top.wkbin.taixu.ui.components.RuntimeIconName

data class NodeTypeMeta(
    val type: WorkflowNodeType,
    val label: String,
    val icon: RuntimeIconName,
    val summary: String,
    val guide: String,
)

fun WorkflowNodeType.metadata(): NodeTypeMeta = when (this) {
    WorkflowNodeType.PLUGIN_ACTION -> NodeTypeMeta(this, "Plugin action", RuntimeIconName.Extension, "Invoke a Plugin node registered at compile time", "Fill in the Plugin and extension identity and JSON parameters. Every run requires confirmation; unknown side effects are never replayed automatically.")
    WorkflowNodeType.TRIGGER -> NodeTypeMeta(
        type = this,
        label = "Trigger",
        icon = RuntimeIconName.Play,
        summary = "Flow entry point, supports manual tap or external event trigger",
        guide = "Serves as the start node of the DAG. When you tap \"Run debug\" at the top or a trigger signal arrives, the Workflow starts executing downward from here.",
    )
    WorkflowNodeType.BASH_COMMAND -> NodeTypeMeta(
        type = this,
        label = "Shell command",
        icon = RuntimeIconName.Terminal,
        summary = "Run a Shell command or script in the Linux PRoot Sandbox",
        guide = "Can run any command installed in the Sandbox (e.g. git, make, python, curl). Use \${WORKSPACE_PATH} to reference the project root, or \${previous.output} to get upstream output.",
    )
    WorkflowNodeType.PROCESS_SERVICE -> NodeTypeMeta(
        type = this,
        label = "Background resident service",
        icon = RuntimeIconName.Server,
        summary = "Start a resident background daemon in the Sandbox without blocking the rest of the flow",
        guide = "Suited for starting http-server, web services or listener processes. The process ID is saved automatically in the variable \${PROCESS_ID} for later steps.",
    )
    WorkflowNodeType.AGENT_INFERENCE -> NodeTypeMeta(
        type = this,
        label = "AI Agent reasoning",
        icon = RuntimeIconName.Sparkles,
        summary = "Dispatch an AI Agent to analyze the Task instructions and upstream output and generate a result",
        guide = "Hands the Task instructions (Prompt) and upstream output to an AI Agent. Can combine \${previous.output} for code review, troubleshooting or generating fix patches.",
    )
    WorkflowNodeType.SUBAGENT_DELEGATE -> NodeTypeMeta(
        type = this,
        label = "Sub-Agent delegation",
        icon = RuntimeIconName.Hub,
        summary = "Delegate a dedicated independent sub-Agent to run a finer-grained Task",
        guide = "Delegate a sub-Agent with a specific role (e.g. unit test generator, Build error analyst) to handle a dedicated Task, isolating the main Agent's context.",
    )
    WorkflowNodeType.TAIXU_BUILD -> NodeTypeMeta(
        type = this,
        label = "TaiXu offline Build",
        icon = RuntimeIconName.Package,
        summary = "Invoke the offline Build engine in the Sandbox to compile and package Android/C++/Rust",
        guide = "Invokes the Sandbox's built-in taixu-build engine. Supports android, cmake, cargo and other types, and can directly produce APK packages or executable binaries.",
    )
    WorkflowNodeType.CONDITION_BRANCH -> NodeTypeMeta(
        type = this,
        label = "Conditional branch routing",
        icon = RuntimeIconName.GitBranch,
        summary = "Evaluate an expression and route by true/false",
        guide = "Supports exitCode, output contains, \${variable} comparisons, and && / ||. When true exitCode=0, otherwise 1; use edge conditions or the success/failure ports to handle branches.",
    )
    WorkflowNodeType.HUMAN_APPROVAL -> NodeTypeMeta(
        type = this,
        label = "Manual approval gate",
        icon = RuntimeIconName.Alert,
        summary = "Pause the flow and show a confirmation dialog, continuing after manual confirmation or parameter input",
        guide = "A safety gate before important steps (e.g. release, destructive cleanup or going live). When the flow reaches this point it pauses automatically and shows a dialog, waiting for you to confirm manually or fill in required parameters.",
    )
    WorkflowNodeType.HOST_ACTION -> NodeTypeMeta(
        type = this,
        label = "Host system action",
        icon = RuntimeIconName.Android,
        summary = "Android Host capabilities such as opening apps, sending broadcasts, changing settings and controlling the screen",
        guide = "Reach through the Sandbox to Android: app management, Intent/broadcasts, system settings, GUI automation, notifications and privileged shell. Actions marked \"requires privileges\" need Shizuku or Root.",
    )
    WorkflowNodeType.DELAY -> NodeTypeMeta(
        type = this,
        label = "Delay",
        icon = RuntimeIconName.Alarm,
        summary = "Pause for a number of seconds before continuing to the next nodes",
        guide = "Used to wait for screen transitions, broadcasts to land, or to give a human time to observe.",
    )
    WorkflowNodeType.SET_VARIABLE -> NodeTypeMeta(
        type = this,
        label = "Set variables",
        icon = RuntimeIconName.Tune,
        summary = "Inject KEY=value variables into downstream nodes",
        guide = "One assignment per line; the right side supports \${VAR} interpolation. Written variables go into the global context and can be referenced by conditions and Host actions.",
    )
    WorkflowNodeType.TERMINAL_OUTPUT -> NodeTypeMeta(
        type = this,
        label = "Result archive output",
        icon = RuntimeIconName.Check,
        summary = "Workflow end point, automatically summarizes all output logs, durations and produced files",
        guide = "The final closing node of the DAG flow. Automatically collects and displays the Terminal stdout, exit codes and generated artifact file list from all upstream stages.",
    )
}
