package top.wkbin.taixu.core.model.workflow

/** Persisted IDs share the HOST tool's virtual-screen primitives. Coordinates are always 0–1000. */
object VirtualScreenWorkflowActions {
    private fun field(key: String, label: String, hint: String = "", required: Boolean = false) =
        HostWorkflowField(key, label, hint, required, multiline = key == "text")

    private fun action(id: String, label: String, description: String, vararg fields: HostWorkflowField) =
        HostWorkflowActionDef(
            id, label, "Virtual display", HostWorkflowPrivilege.NONE, description,
            listOf(field("session", "Virtual display session", "Leave empty to isolate per workflow run; steps in the same run share the screen")) + fields +
                field("wait_ms", "Wait after action (ms)", "Default 0; 0–600000, variables allowed"),
        )

    val all = listOf(
        action("virtual_screen_ensure", "Create virtual display", "Create an isolated virtual display; requires the Shower service to be available."),
        action("virtual_screen_launch", "Virtual display open app", "Launch app by package name, without calling the Model.",
            field("package", "App package name", "e.g. com.android.settings or \${PACKAGE}", true)),
        action("virtual_screen_click", "Virtual display tap", "0–1000 relative coordinates, independent of screenshot scaling.",
            field("x", "X (0–1000)", required = true), field("y", "Y (0–1000)", required = true)),
        action("virtual_screen_double_click", "Virtual display double-tap", "0–1000 relative coordinates.",
            field("x", "X (0–1000)", required = true), field("y", "Y (0–1000)", required = true)),
        action("virtual_screen_long_press", "Virtual display long-press", "Coordinates and hold duration can be adjusted separately.",
            field("x", "X (0–1000)", required = true), field("y", "Y (0–1000)", required = true),
            field("duration_ms", "Hold duration (ms)", "Default 800; 200–5000")),
        action("virtual_screen_swipe", "Virtual display swipe", "Start and end points are both 0–1000; gesture duration is separate from post-action wait.",
            field("x1", "Start X (0–1000)", required = true), field("y1", "Start Y (0–1000)", required = true),
            field("x2", "End X (0–1000)", required = true), field("y2", "End Y (0–1000)", required = true),
            field("duration_ms", "Gesture duration (ms)", "Default 300; 50–5000")),
        action("virtual_screen_input_text", "Virtual display append input", "Appends to the current focus, preserving leading/trailing whitespace.",
            field("text", "Input content", "Supports multi-line or \${TEXT_1}", true)),
        action("virtual_screen_set_text", "Virtual display replace input", "Sends select-all and paste keys; the target view must support them; empty text clears it.",
            field("text", "Replacement content", "Supports multi-line or \${TEXT_1}")),
        action("virtual_screen_type_secret", "Virtual display credential input", "Injects sensitive content by ID from the zero-plaintext credential vault, never writing plaintext to disk.",
            field("secret_id", "Credential ID", "e.g. work_email_pwd", true)),
        action("virtual_screen_key", "Virtual display key", "Send a key to the virtual display.",
            field("key", "Key", "back / home / enter / delete / paste / recents", true)),
        action("virtual_screen_wait", "Virtual display wait", "Wait only, without calling the Model.",
            field("duration_ms", "Wait duration (ms)", "Default 1000; 0–600000", true)),
        action("virtual_screen_close", "Close virtual display", "Release the screen for this run."),
    )

    fun template(): WorkflowDefinition = PhoneOperationWorkflow.create(
        id = "virtual_screen_template", name = "Virtual display operation template",
        operations = listOf(
            PhoneWorkflowOperation("virtual_screen_launch", mapOf("package" to "\${PACKAGE}"), 900),
        ),
    ).copy(
        isBuiltin = true,
        description = "After copying, add tap, swipe, input and wait nodes; each step can be fine-tuned independently. Fixed-step replay does not call the Model; confirm the app page before running.",
        defaultVariables = mapOf("PACKAGE" to "com.android.settings"),
    )
}
