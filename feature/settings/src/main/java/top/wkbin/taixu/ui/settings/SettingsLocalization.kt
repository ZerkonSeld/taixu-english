package top.wkbin.taixu.ui.settings

import androidx.annotation.StringRes
import top.wkbin.taixu.ui.miuix.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.res.stringResource
import top.wkbin.taixu.feature.settings.R

@StringRes
private fun legacyStringResource(source: String): Int? = hashlineLegacyString(source) ?: when (source) {
        "Close" -> R.string.settings_legacy_0001
        "Cancel" -> R.string.settings_legacy_0002
        "Save" -> R.string.settings_legacy_0003
        "Delete" -> R.string.settings_legacy_0004
        "OK" -> R.string.settings_legacy_0005
        "Done" -> R.string.settings_legacy_0006
        "Plain Light (Light)" -> R.string.settings_legacy_0007
        "Clear and elegant, suited to bright daytime environments" -> R.string.settings_legacy_0008
        "Deep Obsidian (Dark)" -> R.string.settings_legacy_0009
        "Provider presets" -> R.string.settings_legacy_0010
        "Base URL (API endpoint)" -> R.string.settings_legacy_0011
        "Later" -> R.string.settings_legacy_0012
        "Downloading…" -> R.string.settings_legacy_0013
        "TaiXu · Qiankun" -> R.string.settings_legacy_0014
        "TaiXu" -> R.string.settings_legacy_0015
        "System Settings and control center" -> R.string.settings_legacy_0016
        "System and configuration categories" -> R.string.settings_legacy_0017
        "Agents and AI Models" -> R.string.settings_legacy_0018
        "Agents and Models" -> R.string.settings_legacy_0019
        "Model profiles · Plugin & Tool center · Skills and MCP ecosystem" -> R.string.settings_legacy_0020
        "Model Profiles" -> R.string.settings_legacy_0021
        "Model profile management" -> R.string.settings_legacy_0022
        "Model profiles and Providers" -> R.string.settings_legacy_0023
        "Configure keys and endpoints for OpenAI / DeepSeek / Claude / local LLMs" -> R.string.settings_legacy_0024
        "Add model" -> R.string.settings_legacy_0025
        "New Model profile" -> R.string.settings_legacy_0026
        "Edit model" -> R.string.settings_legacy_0027
        "Edit Model profile" -> R.string.settings_legacy_0028
        "No model profiles" -> R.string.settings_legacy_0029
        "No models configured" -> R.string.settings_legacy_0030
        "Tap the button above to add OpenAI / DeepSeek / Claude and other model configurations" -> R.string.settings_legacy_0031
        "Profile name" -> R.string.settings_legacy_0032
        "Name" -> R.string.settings_legacy_0033
        "Model ID (select or enter)" -> R.string.settings_legacy_0034
        "Save model configuration" -> R.string.settings_legacy_0035
        "Refresh online models" -> R.string.settings_legacy_0036
        "Refreshing…" -> R.string.settings_legacy_0037
        "Test connection" -> R.string.settings_legacy_0038
        "Testing…" -> R.string.settings_legacy_0039
        "Connected successfully" -> R.string.settings_legacy_0040
        "Advanced settings" -> R.string.settings_legacy_0041
        "Sampling, context, reasoning, Tools and request headers" -> R.string.settings_legacy_0042
        "API Key pool (one per line)" -> R.string.settings_legacy_0043
        "Multiple Keys for the same endpoint rotate automatically per request and switch on 429" -> R.string.settings_legacy_0044
        "Requests per minute limit per Key" -> R.string.settings_legacy_0045
        "0 or empty means unlimited; when the limit is reached, other Keys are rotated in first" -> R.string.settings_legacy_0046
        "Reasoning / thinking mode" -> R.string.settings_legacy_0047
        "Enable deep reasoning (think more deeply)" -> R.string.settings_legacy_0048
        "Follow model default" -> R.string.settings_legacy_0049
        "Supports function calling (Tool Call)" -> R.string.settings_legacy_0050
        "Use OpenAI-standard function calling to run Sandbox and extension commands" -> R.string.settings_legacy_0051
        "Vision support" -> R.string.settings_legacy_0052
        "When on, images are sent directly to the AI; when off, a Tool is called automatically to read images" -> R.string.settings_legacy_0053
        "Context Token limit" -> R.string.settings_legacy_0054
        "Custom request headers (optional)" -> R.string.settings_legacy_0055
        "Don't inject Tools and prompts" -> R.string.settings_legacy_0056
        "Disable system prompt and Tool definition injection, send only user messages (for troubleshooting)" -> R.string.settings_legacy_0057
        "Agent management" -> R.string.settings_legacy_0059
        "Thinking stream display, context compression strategy and Skill plugins" -> R.string.settings_legacy_0060
        "Tool and Plugin ecosystem" -> R.string.settings_legacy_0061
        "Plugin and Tool ecosystem center" -> R.string.settings_legacy_0062
        "One-tap install of Claude Code, OpenClaw and other AI CLIs and dev environments" -> R.string.settings_legacy_0063
        "MCP protocol ecosystem & services" -> R.string.settings_legacy_0064
        "Manage Model Context Protocol services such as SQLite, Git and Fetch" -> R.string.settings_legacy_0065
        "Linux containers and storage" -> R.string.settings_legacy_0066
        "Container systems and Sandbox management" -> R.string.settings_legacy_0067
        "Multi-distro management · Host storage mapping · privileged run mode" -> R.string.settings_legacy_0068
        "Linux distro management" -> R.string.settings_legacy_0069
        "Multiple Sandboxes · Image pulls · One-tap primary system switch" -> R.string.settings_legacy_0070
        "Storage mounts and sharing" -> R.string.settings_legacy_0071
        "PRoot Host storage mapping (-b /sdcard)" -> R.string.settings_legacy_0072
        "System run privilege mode" -> R.string.settings_legacy_0073
        "PRoot user-space Sandbox · Shizuku · Root" -> R.string.settings_legacy_0074
        "Appearance, font size and Terminal customization" -> R.string.settings_legacy_0075
        "Light/dark theme · app font scaling · Terminal colors and font" -> R.string.settings_legacy_0076
        "System keep-alive and developer diagnostics" -> R.string.settings_legacy_0077
        "Keep-alive and diagnostics" -> R.string.settings_legacy_0078
        "Battery optimization and background running" -> R.string.settings_legacy_0079
        "Exempt from system battery restrictions to prevent the Agent from being frozen when the screen is off" -> R.string.settings_legacy_0080
        "Android 12 child process limit" -> R.string.settings_legacy_0081
        "Lift the background limit of at most 32 Phantom Processes" -> R.string.settings_legacy_0082
        "Lifted" -> R.string.settings_legacy_0083
        "Not lifted" -> R.string.settings_legacy_0084
        "No action needed" -> R.string.settings_legacy_0085
        "Pending check" -> R.string.settings_legacy_0086
        "Limit lifted" -> R.string.settings_legacy_0087
        "Limit still in effect" -> R.string.settings_legacy_0088
        "No action needed on this system" -> R.string.settings_legacy_0089
        "Cannot check right now" -> R.string.settings_legacy_0090
        "Checking" -> R.string.settings_legacy_0091
        "Not checked yet" -> R.string.settings_legacy_0092
        "Read the actual system configuration to confirm whether the phantom process limit is still in effect." -> R.string.settings_legacy_0093
        "Lift with Shizuku / Root in one tap" -> R.string.settings_legacy_0094
        "Processing" -> R.string.settings_legacy_0095
        "You can also run this in a terminal on a computer connected to the phone:" -> R.string.settings_legacy_0096
        "Copy command" -> R.string.settings_legacy_0097
        "Command copied" -> R.string.settings_legacy_0098
        "Developer diagnostic mode" -> R.string.settings_legacy_0099
        "Enable low-level health monitoring and debug console" -> R.string.settings_legacy_0100
        "Developer Console" -> R.string.settings_legacy_0101
        "Developer debugging and console" -> R.string.settings_legacy_0102
        "Live view of PRoot processes and command tracing" -> R.string.settings_legacy_0103
        "About & Community" -> R.string.settings_legacy_0104
        "About TaiXu" -> R.string.settings_legacy_0105
        "About, updates and official community" -> R.string.settings_legacy_0106
        "App version & updates" -> R.string.settings_legacy_0107
        "Check for updates" -> R.string.settings_legacy_0108
        "Checking…" -> R.string.settings_legacy_0109
        "Already the latest version" -> R.string.settings_legacy_0110
        "Update check failed" -> R.string.settings_legacy_0111
        "Check for updates on startup" -> R.string.settings_legacy_0112
        "Silently check for new versions in the background when the app starts" -> R.string.settings_legacy_0113
        "Official community & open source" -> R.string.settings_legacy_0114
        "GitHub open-source project" -> R.string.settings_legacy_0115
        "TaiXu official community group" -> R.string.settings_legacy_0116
        "Official QQ group" -> R.string.settings_legacy_0117
        "Download from GitHub" -> R.string.settings_legacy_0118
        "Running smoothly" -> R.string.settings_legacy_0119
        "Not configured" -> R.string.settings_legacy_0120
        "Currently active" -> R.string.settings_legacy_0121
        "Set as active" -> R.string.settings_legacy_0122
        "Light" -> R.string.settings_legacy_0123
        "Obsidian" -> R.string.settings_legacy_0124
        "Follow system" -> R.string.settings_legacy_0125
        "Choose appearance theme" -> R.string.settings_legacy_0126
        "Choose system run mode" -> R.string.settings_legacy_0127
        "Low-level system privileges" -> R.string.settings_legacy_0128
        "Probing privileges and requesting authorization…" -> R.string.settings_legacy_0129
        "Run mode authorization failed" -> R.string.settings_legacy_0130
        "Environment variables" -> R.string.settings_legacy_0131
        "Inject encrypted variables into the Terminal, Agent and Tools" -> R.string.settings_legacy_0132
        "Add environment variable" -> R.string.settings_legacy_0133
        "Edit environment variable" -> R.string.settings_legacy_0134
        "Delete environment variable" -> R.string.settings_legacy_0135
        "No environment variables" -> R.string.settings_legacy_0136
        "Value" -> R.string.settings_legacy_0137
        "New value (leave empty to keep current value)" -> R.string.settings_legacy_0138
        "Note (optional)" -> R.string.settings_legacy_0139
        "Privacy mode" -> R.string.settings_legacy_0140
        "Mask configured variable values before sending to the Agent" -> R.string.settings_legacy_0141
        "Got it" -> R.string.settings_legacy_0142
        "Copy" -> R.string.settings_legacy_0143
        "Ask for approval" -> R.string.settings_legacy_0144
        "Approve for me" -> R.string.settings_legacy_0145
        "Failed" -> R.string.settings_legacy_0146
        "Full access" -> R.string.settings_legacy_0147
        "- Related specialty: @Linux Sandbox Ops Specialist" -> R.string.settings_text_0001
        "- Failure context and log output:" -> R.string.settings_text_0002
        "AI Plugin" -> R.string.settings_text_0003
        "AI self-heal" -> R.string.settings_text_0004
        "Agent management and configuration" -> R.string.settings_text_0005
        "Android 12 child process limit command" -> R.string.settings_text_0006
        "Native Android Linux PRoot Sandbox and AI pairing hub" -> R.string.settings_text_0007
        "Native Android Linux PRoot Sandbox and AI pair-programming hub" -> R.string.settings_text_0008
        "GGUF download URL" -> R.string.settings_text_0009
        "GGUF file path" -> R.string.settings_text_0010
        "JSON syntax error" -> R.string.settings_text_0011
        "JSON config copied" -> R.string.settings_text_0012
        "Dark and immersive, focused reading" -> R.string.settings_text_0013
        "MCP JSON config" -> R.string.settings_text_0014
        "MCP JSON config (Cursor / Claude format)" -> R.string.settings_text_0015
        "MCP Plugin and protocol ecosystem" -> R.string.settings_text_0016
        "Max Tokens must be a positive integer" -> R.string.settings_text_0017
        "PRoot Host storage mapping (-b)" -> R.string.settings_text_0018
        "SHA-256 (optional)" -> R.string.settings_text_0019
        "SSE endpoint URL" -> R.string.settings_text_0020
        "Temperature must be a number from 0.0 to 2.0" -> R.string.settings_text_0021
        "Top P must be a number from 0.0 to 1.0" -> R.string.settings_text_0022
        "Web gateway service" -> R.string.settings_text_0023
        "llama.cpp Sandbox offline model" -> R.string.settings_text_0024
        "mcpServers is not a valid JSON object" -> R.string.settings_text_0025
        "v0.3.0 stable" -> R.string.settings_text_0026
        "✓ Ready" -> R.string.settings_text_0027
        "[Agent self-heal goals and action guide]:" -> R.string.settings_text_0028
        "[System Tool install failure diagnosis and Sandbox self-heal Task]" -> R.string.settings_text_0029
        "One-shot command" -> R.string.settings_text_0030
        "One-tap install" -> R.string.settings_text_0031
        "Context Tokens must be a positive integer" -> R.string.settings_text_0032
        "Context Token budget cap" -> R.string.settings_text_0033
        "Context memory & smart compaction" -> R.string.settings_text_0034
        "Download" -> R.string.settings_text_0035
        "Downloads (Download)" -> R.string.settings_text_0036
        "Download route and mirror acceleration:" -> R.string.settings_text_0037
        "The main Agent autonomously picks roles and delegates in parallel as the Task requires" -> R.string.settings_text_0038
        "Primary system" -> R.string.settings_text_0039
        "Interactive Terminal" -> R.string.settings_text_0040
        "Only used as the initial value for new Sessions; existing Sessions can be switched individually at the top of the chat." -> R.string.settings_text_0041
        "Dispatch only when the user explicitly asks for parallel or sub-agent collaboration" -> R.string.settings_text_0042
        "Only letters, digits, underscores and hyphens are allowed" -> R.string.settings_text_0043
        "Import from path" -> R.string.settings_text_0044
        "Optimize Token usage for long Tasks and avoid hitting the Model's context window limit" -> R.string.settings_text_0045
        "Transport protocol type" -> R.string.settings_text_0046
        "Best for low memory · everyday Chinese/English chat" -> R.string.settings_text_0047
        "Use the buttons above to download or import a GGUF model" -> R.string.settings_text_0048
        "e.g. Photos, Project source" -> R.string.settings_text_0049
        "Dependencies" -> R.string.settings_text_0050
        "Fake running" -> R.string.settings_text_0051
        "Stop" -> R.string.settings_text_0052
        "Failed to stop service" -> R.string.settings_text_0053
        "Full-stack dev bundle" -> R.string.settings_text_0054
        "All ecosystems" -> R.string.settings_text_0055
        "All components ready" -> R.string.settings_text_0056
        "Insufficient memory" -> R.string.settings_text_0057
        "freeze the process, causing Agent reasoning or command execution to stall midway. We recommend enabling both of the following:" -> R.string.settings_text_0058
        "Preparing to pull image..." -> R.string.settings_text_0059
        "Switching privilege mode automatically starts an authorization check; once authorized, the corresponding advanced system and hardware capabilities are unlocked immediately." -> R.string.settings_text_0060
        "Delete sub-agent" -> R.string.settings_text_0061
        "Delete service" -> R.string.settings_text_0062
        "Failed to delete model" -> R.string.settings_text_0063
        "Join the QQ group (964382207)" -> R.string.settings_text_0064
        "Assistant name" -> R.string.settings_text_0065
        "License: GNU GPL-3.0 License" -> R.string.settings_text_0066
        "Per-Key RPM must be a non-negative integer" -> R.string.settings_text_0067
        "Max Tool rounds per turn" -> R.string.settings_text_0068
        "Max tool calls per turn" -> R.string.settings_text_0069
        "Uninstall" -> R.string.settings_text_0070
        "Uninstall Tool" -> R.string.settings_text_0071
        "Compaction strategy" -> R.string.settings_text_0072
        "Arguments (space-separated)" -> R.string.settings_text_0074
        "Call the TaiXu Agent to troubleshoot and self-heal autonomously inside the PRoot Sandbox" -> R.string.settings_text_0075
        "Update available" -> R.string.settings_text_0076
        "Assembling dev bundle in the background..." -> R.string.settings_text_0077
        "Background battery optimization whitelist · debug monitoring · PRoot console" -> R.string.settings_text_0078
        "Inject domain-specific standards and operating guidance into the Agent system prompt" -> R.string.settings_text_0079
        "otherwise the vendor's power-saving policy will still kill the process." -> R.string.settings_text_0080
        "Start" -> R.string.settings_text_0081
        "Starting" -> R.string.settings_text_0082
        "Starting…" -> R.string.settings_text_0083
        "Start command" -> R.string.settings_text_0084
        "Failed to start" -> R.string.settings_text_0085
        "Startup type" -> R.string.settings_text_0086
        "Accessible links will appear here after the gateway starts" -> R.string.settings_text_0087
        "Call self-heal" -> R.string.settings_text_0088
        "China mirror" -> R.string.settings_text_0089
        "Enter a custom system prompt here, supports macro variables like {{cur_datetime}}..." -> R.string.settings_text_0090
        "Automatic detection and online upgrade via GitHub Releases" -> R.string.settings_text_0091
        "Copy JSON" -> R.string.settings_text_0092
        "The main Agent decides on its own whether to dispatch complex, parallelizable Tasks" -> R.string.settings_text_0093
        "Multiple Sandboxes side by side with dynamic switching" -> R.string.settings_text_0094
        "When history exceeds the Token fold line, a structured summary is generated automatically, keeping recent original text, Task state and key file footprints" -> R.string.settings_text_0095
        "e.g. sqlite / github / fetch" -> R.string.settings_text_0096
        "Install" -> R.string.settings_text_0097
        "Installing" -> R.string.settings_text_0098
        "Install failed" -> R.string.settings_text_0099
        "Installed successfully" -> R.string.settings_text_0100
        "Install new Linux distro" -> R.string.settings_text_0101
        "Install new system" -> R.string.settings_text_0102
        "Install method" -> R.string.settings_text_0103
        "Receiving install log..." -> R.string.settings_text_0104
        "Install path" -> R.string.settings_text_0105
        "Full shared storage (/sdcard)" -> R.string.settings_text_0106
        "Customize the Agent's initial persona, environment notes and dynamic macro variable injection" -> R.string.settings_text_0107
        "Container mount path (Linux)" -> R.string.settings_text_0108
        "Host path (Android)" -> R.string.settings_text_0109
        "Import" -> R.string.settings_text_0110
        "Import or download GGUF for offline inference on ARM64 devices via llama.cpp" -> R.string.settings_text_0111
        "LAN IP" -> R.string.settings_text_0112
        "Tool ID" -> R.string.settings_text_0113
        "Tool info" -> R.string.settings_text_0114
        "Tool install / environment self-check failed" -> R.string.settings_text_0115
        "Tool not installed yet, please install it in the Tool center first" -> R.string.settings_text_0116
        "Tool not found" -> R.string.settings_text_0117
        "Tool call limits" -> R.string.settings_text_0118
        "Downloaded" -> R.string.settings_text_0119
        "Stopped" -> R.string.settings_text_0120
        "Installed Plugins" -> R.string.settings_text_0121
        "Imported models" -> R.string.settings_text_0122
        "Ready" -> R.string.settings_text_0123
        "Applied" -> R.string.settings_text_0124
        "llama.cpp inference engine install Task submitted; check progress in the Tool Center" -> R.string.settings_text_0125
        "A model transfer Task is already in progress" -> R.string.settings_text_0126
        "Bound to 0.0.0.0" -> R.string.settings_text_0127
        "Exempted" -> R.string.settings_text_0128
        "Battery optimization exempted" -> R.string.settings_text_0129
        "Connected" -> R.string.settings_text_0130
        "Apps" -> R.string.settings_text_0131
        "Update in-app now" -> R.string.settings_text_0132
        "Dev bundle install log" -> R.string.settings_text_0133
        "Developer full-stack bundles (Dev Bundles)" -> R.string.settings_text_0134
        "Enable smart Context Compaction" -> R.string.settings_text_0135
        "Start download" -> R.string.settings_text_0136
        "Start install" -> R.string.settings_text_0137
        "Error" -> R.string.settings_text_0138
        "When a Session is linked to a Workspace, base commands run with that directory as the working path (cwd) by default" -> R.string.settings_text_0141
        "When Session history exceeds this many rounds, smart trimming starts; the latest 4 rounds stay lossless" -> R.string.settings_text_0142
        "Currently active" -> R.string.settings_text_0143
        "Required base" -> R.string.settings_text_0144
        "Thinking display" -> R.string.settings_text_0146
        "Thinking stream, sub-Agents, Skills and Plugins" -> R.string.settings_text_0147
        "Thinking stream & execution behavior" -> R.string.settings_text_0148
        "Thinking (including in-progress content) is collapsed by default; tap to expand" -> R.string.settings_text_0149
        "All preset Linux distros are already installed!" -> R.string.settings_text_0150
        "Recommended small models for phones" -> R.string.settings_text_0151
        "Open app details (autostart/background running)" -> R.string.settings_text_0152
        "Open Terminal" -> R.string.settings_text_0153
        "Execution context" -> R.string.settings_text_0154
        "Command (e.g. npx / uvx / python3)" -> R.string.settings_text_0155
        "Skill name (e.g.: Rust Build Expert)" -> R.string.settings_text_0156
        "Skill management" -> R.string.settings_text_0157
        "Mount point name" -> R.string.settings_text_0158
        "Authorization failed" -> R.string.settings_text_0159
        "Probe Tools" -> R.string.settings_text_0160
        "Control how the thinking process of reasoning Models like DeepSeek is shown and the Tool execution limits" -> R.string.settings_text_0161
        "Console log copied" -> R.string.settings_text_0162
        "Description (optional)" -> R.string.settings_text_0163
        "Prompt template content:" -> R.string.settings_text_0164
        "Edit prompt" -> R.string.settings_text_0165
        "Plugin and Tool center" -> R.string.settings_text_0166
        "Actions" -> R.string.settings_text_0167
        "Operation not completed" -> R.string.settings_text_0168
        "Quality first · for phones with 6 GB+" -> R.string.settings_text_0169
        "Data directory" -> R.string.settings_text_0170
        "Documents (Documents)" -> R.string.settings_text_0171
        "Next-gen general model · currently running in text mode" -> R.string.settings_text_0172
        "Default Tool permissions for new Sessions" -> R.string.settings_text_0173
        "Add sub-agent role" -> R.string.settings_text_0174
        "Add storage mount point" -> R.string.settings_text_0175
        "Add mount" -> R.string.settings_text_0176
        "Add custom Skill" -> R.string.settings_text_0177
        "Unable to read the selected file" -> R.string.settings_text_0178
        "Logs" -> R.string.settings_text_0179
        "Logs copied to clipboard" -> R.string.settings_text_0180
        "Date" -> R.string.settings_text_0181
        "Date and time" -> R.string.settings_text_0182
        "Time zone" -> R.string.settings_text_0183
        "Time" -> R.string.settings_text_0184
        "Display name" -> R.string.settings_text_0185
        "Agent ecosystem" -> R.string.settings_text_0186
        "Agent ecosystem and services (Agents & Services)" -> R.string.settings_text_0187
        "No service logs yet. After you tap [Start] on the gateway, console output and errors will stream here in real time." -> R.string.settings_text_0188
        "No models yet" -> R.string.settings_text_0189
        "No related event logs" -> R.string.settings_text_0190
        "No custom mount points" -> R.string.settings_text_0191
        "Update" -> R.string.settings_text_0192
        "Changelog:" -> R.string.settings_text_0193
        "Last dev bundle assembly" -> R.string.settings_text_0194
        "Service name" -> R.string.settings_text_0195
        "Live service console log" -> R.string.settings_text_0196
        "Service not started" -> R.string.settings_text_0197
        "Service port" -> R.string.settings_text_0198
        "Service endpoint URL" -> R.string.settings_text_0199
        "Not enabled" -> R.string.settings_text_0200
        "Not installed" -> R.string.settings_text_0201
        "No valid MCP service config found" -> R.string.settings_text_0202
        "Not checked" -> R.string.settings_text_0203
        "Not exempted" -> R.string.settings_text_0204
        "Not exempted · may be frozen in background" -> R.string.settings_text_0205
        "Not running" -> R.string.settings_text_0206
        "Local LLM" -> R.string.settings_text_0207
        "Local LLM inference" -> R.string.settings_text_0208
        "Permissions:" -> R.string.settings_text_0209
        "Permission list" -> R.string.settings_text_0210
        "View install log" -> R.string.settings_text_0211
        "View guidance (Prompt)" -> R.string.settings_text_0212
        "View details" -> R.string.settings_text_0213
        "Check for new versions · GitHub open-source repo · official QQ group" -> R.string.settings_text_0214
        "Update check failed, please check the network" -> R.string.settings_text_0215
        "Checking" -> R.string.settings_text_0216
        "Model ID" -> R.string.settings_text_0217
        "Model transfer failed" -> R.string.settings_text_0218
        "Model discovery failed" -> R.string.settings_text_0219
        "Model name" -> R.string.settings_text_0220
        "Failed to start model" -> R.string.settings_text_0221
        "Model service started and set as the current chat Model" -> R.string.settings_text_0222
        "Model configuration" -> R.string.settings_text_0223
        "Downloading and configuring RootFS..." -> R.string.settings_text_0224
        "Downloading update package..." -> R.string.settings_text_0225
        "Downloading model" -> R.string.settings_text_0226
        "Installing Linux Sandbox..." -> R.string.settings_text_0227
        "Importing model" -> R.string.settings_text_0228
        "Running the background batch assembly pipeline; you can freely switch to other pages" -> R.string.settings_text_0229
        "Running batch atomic assembly pipeline..." -> R.string.settings_text_0230
        "Verifying GGUF" -> R.string.settings_text_0231
        "One request header per line, format \"Key: Value\", appended to API requests" -> R.string.settings_text_0232
        "Sandbox Runtime detection, high-risk operation security blocking and extensions" -> R.string.settings_text_0233
        "Sandbox processes" -> R.string.settings_text_0234
        "Sandbox connectivity & Tool probe" -> R.string.settings_text_0235
        "Guidance prompt injected into the system (System Prompt):" -> R.string.settings_text_0236
        "Add" -> R.string.settings_text_0237
        "Add MCP service" -> R.string.settings_text_0238
        "Add and enable" -> R.string.settings_text_0239
        "Add mount" -> R.string.settings_text_0240
        "Add service" -> R.string.settings_text_0241
        "Clear" -> R.string.settings_text_0242
        "Clear Token" -> R.string.settings_text_0243
        "Tap \"Add mount\" above to map any Android directory into the Linux Sandbox" -> R.string.settings_text_0244
        "Tap + in the top-right corner to add" -> R.string.settings_text_0245
        "Tap to quickly insert dynamic macro variables:" -> R.string.settings_text_0246
        "Version: v0.3.0" -> R.string.settings_text_0247
        "Generate secure Token" -> R.string.settings_text_0248
        "User name" -> R.string.settings_text_0249
        "Request battery optimization exemption" -> R.string.settings_text_0251
        "Battery optimization and background keep-alive" -> R.string.settings_text_0252
        "Battery level" -> R.string.settings_text_0253
        "Paste a standard Claude Desktop / Cursor config directly:" -> R.string.settings_text_0254
        "Confirm uninstall" -> R.string.settings_text_0255
        "Offline" -> R.string.settings_text_0256
        "Mobile coding assistant · for phones with 6 GB+" -> R.string.settings_text_0257
        "High-quality mobile model · currently running in text mode" -> R.string.settings_text_0258
        "The endpoint returned no usable Agent models" -> R.string.settings_text_0259
        "Short description" -> R.string.settings_text_0260
        "System prompt & persona customization" -> R.string.settings_text_0261
        "System prompt rules (System Prompt)" -> R.string.settings_text_0262
        "System core, always loaded" -> R.string.settings_text_0263
        "System version" -> R.string.settings_text_0264
        "System preset quick mounts" -> R.string.settings_text_0265
        "Component management and configuration" -> R.string.settings_text_0266
        "Coding assistant" -> R.string.settings_text_0267
        "Edit sub-Agent role" -> R.string.settings_text_0268
        "Gateway service" -> R.string.settings_text_0269
        "Download from network" -> R.string.settings_text_0270
        "Download GGUF from network" -> R.string.settings_text_0271
        "Group: 964382207 · Tap to join / copy group number" -> R.string.settings_text_0272
        "Newly generated thinking will be expanded by default in the chat view" -> R.string.settings_text_0273
        "Responsibilities" -> R.string.settings_text_0274
        "Auto (Auto)" -> R.string.settings_text_0275
        "Auto-detect and split Tasks" -> R.string.settings_text_0276
        "Auto accelerate" -> R.string.settings_text_0277
        "Auto-delegation strategy" -> R.string.settings_text_0278
        "Auto-inject linked Workspace path" -> R.string.settings_text_0279
        "Custom" -> R.string.settings_text_0280
        "Custom sub-Agent roles" -> R.string.settings_text_0281
        "Custom skills" -> R.string.settings_text_0282
        "Custom mounts" -> R.string.settings_text_0283
        "Custom mapping bindings" -> R.string.settings_text_0284
        "Custom system prompt (System Prompt)" -> R.string.settings_text_0285
        "English (English)" -> R.string.settings_text_0286
        "Assembly Task finished, you can view the full log" -> R.string.settings_text_0287
        "Assemble bundle" -> R.string.settings_text_0288
        "Override the global default System Prompt, supports dynamic macro variable injection" -> R.string.settings_text_0289
        "Role list" -> R.string.settings_text_0290
        "Role instructions" -> R.string.settings_text_0291
        "Role identifier" -> R.string.settings_text_0292
        "Unlock command succeeded, system state re-read." -> R.string.settings_text_0293
        "Trigger command (optional, e.g. /rust)" -> R.string.settings_text_0294
        "Set as primary" -> R.string.settings_text_0295
        "Device info" -> R.string.settings_text_0296
        "Access link" -> R.string.settings_text_0297
        "Diagnostic mode enabled" -> R.string.settings_text_0298
        "The service is connected but returned no Tool definitions" -> R.string.settings_text_0299
        "This role identifier already exists" -> R.string.settings_text_0300
        "Detailed configuration" -> R.string.settings_text_0301
        "Locale" -> R.string.settings_text_0302
        "Please enter the GGUF HTTPS download URL first" -> R.string.settings_text_0303
        "Please select components to assemble" -> R.string.settings_text_0304
        "Please enter the GGUF file path" -> R.string.settings_text_0305
        "Please enter JSON content" -> R.string.settings_text_0306
        "Automatically compress old messages when exceeded (sliding window + summary memory)" -> R.string.settings_text_0307
        "Lightweight code completion and simple explanations" -> R.string.settings_text_0308
        "Running" -> R.string.settings_text_0309
        "Process keep-alive and wake-up" -> R.string.settings_text_0310
        "Remote HTTP" -> R.string.settings_text_0311
        "Connection failed" -> R.string.settings_text_0312
        "Stop proactively when all tool calls fail for several consecutive turns, to avoid spinning in an endless loop" -> R.string.settings_text_0313
        "Consecutive failure circuit-breaker threshold" -> R.string.settings_text_0314
        "Fits this device" -> R.string.settings_text_0315
        "Choose a model below to start the service; once started it is automatically set as the current chat Model" -> R.string.settings_text_0316
        "Choose file" -> R.string.settings_text_0317
        "Choose a Linux system to download and install:" -> R.string.settings_text_0318
        "Config must contain a command or url field" -> R.string.settings_text_0319
        "Configuration details" -> R.string.settings_text_0320
        "Regenerate Token" -> R.string.settings_text_0321
        "Reset template" -> R.string.settings_text_0322
        "Retry" -> R.string.settings_text_0323
        "Link copied" -> R.string.settings_text_0324
        "Error" -> R.string.settings_text_0325
        "Prevents the model from getting stuck in endless loops on complex Tasks; once the round limit is reached, it outputs a summary and asks the user to proceed step by step" -> R.string.settings_text_0326
        "Prevents the model from bursting many tool calls at once, exhausting context or looping out of control" -> R.string.settings_text_0327
        "Automatically switch light/dark with the Android device system" -> R.string.settings_text_0328
        "Start with app" -> R.string.settings_text_0329
        "The llama.cpp inference engine must be installed first" -> R.string.settings_text_0330
        "Preset" -> R.string.settings_text_0331
        "Verify command" -> R.string.settings_text_0332
        "Expand Model thinking by default" -> R.string.settings_text_0333
        "📋 JSON import" -> R.string.settings_text_0334
        "📝 Form mode" -> R.string.settings_text_0335
        "🧠 AI self-heal" -> R.string.settings_text_0336
        "Prevents the Model from getting stuck in endless loops on complex Tasks; when the limit is reached, the auto-continue checkpoint below takes over" -> R.string.settings_text_0337
        "Auto-continue after rounds run out" -> R.string.settings_text_0338
        "Stop and wait for user confirmation when rounds run out; suitable when you want to review each segment" -> R.string.settings_text_0339
        "Names and persona" -> R.string.settings_text_0342
        "View default system prompt" -> R.string.settings_text_0343
        "Model's self-name" -> R.string.settings_text_0344
        "TaiXu Hub" -> R.string.settings_text_0345
        "How to address the user" -> R.string.settings_text_0346
        "User" -> R.string.settings_text_0347
        "Takes effect immediately for all chats (leave empty to restore default); the {{char}} / {{user}} macro variables in custom prompts will also use these two values." -> R.string.settings_text_0348
        "Default system prompt (core.md)" -> R.string.settings_text_0349
        "(Failed to load default system prompt)" -> R.string.settings_text_0350
        ", target.sizeBytes.toDouble() / (1024 * 1024))} MB of space). Code files in the /workspace Workspace will not be affected in any way." -> R.string.settings_long_001
        "1. Analyze the failure errors above inside the PRoot Sandbox (e.g. broken dpkg dependencies, leftover locks, blocked network downloads, missing commandLinks symlinks or missing environment);" -> R.string.settings_long_002
        "2. Directly call the base Tool to run targeted fix commands (e.g. clear /var/lib/dpkg locks, dpkg --configure -a, apt-get --fix-broken install, manually pull from a fallback source or restore symlinks);" -> R.string.settings_long_003
        "Android 12+ monitors child processes spawned by apps, and may kill PRoot, compilers or Agent Tasks once the system limit is exceeded. This lifts the child process limit, not the Java/Kotlin thread count." -> R.string.settings_long_004
        "MCP is the open standard Model Context Protocol. When enabled, TaiXu starts the corresponding Stdio service inside the PRoot Sandbox or connects to a local SSE endpoint, and dynamically injects specialized Tool capabilities into the Hub Agent." -> R.string.settings_long_005
        "https://github.com/taixu-lab/taixu · Stars appreciated" -> R.string.settings_long_006
        "TaiXu starts a foreground service and holds a CPU wake lock while the Agent runs, but system battery optimization may still, after the screen turns off," -> R.string.settings_long_007
        "TaiXu supports multiple Linux systems side by side. All systems automatically mount the /workspace code projects, /sdcard external storage is injected according to the toggle on the \"Storage mounts and sharing\" page, and each distro's software ecosystem and package manager are fully isolated." -> R.string.settings_long_008
        "No model profiles configured yet; go to [Settings → Model profile management] to add Claude, OpenAI or DeepSeek models" -> R.string.settings_long_009
        "Mounts only apply to processes inside the Linux Sandbox (Terminal, Hub Agent, Build Tasks and background services), not the file browser—the file browser always accesses Host storage directly. Mounts are injected when a Session starts; after changes, only newly created Terminals / Build Tasks apply them. Full read/write also requires granting \"All files access\" in system Settings." -> R.string.settings_long_010
        "Tip: Xiaomi/Huawei/OPPO and other vendor systems also require manually allowing \"Autostart\" and \"Background running\" in app details," -> R.string.settings_long_012
        "The service hasn't started yet. Tap Start in the [Gateway service] card first; accessible links will appear here once it starts. The Token can be generated in advance and is injected automatically on start." -> R.string.settings_long_013
        "Architecture: aarch64 · chroot-less user-space virtualization" -> R.string.settings_long_014
        "Applies when a model has no contextTokens configured; long Session history beyond the budget will automatically fold earlier content" -> R.string.settings_long_015
        "Paste an HTTPS direct link ending in .gguf. On a Hugging Face file page, copy the Download link." -> R.string.settings_long_017
        "The gateway service is bound to all interfaces (0.0.0.0). Devices on the same LAN can open the [LAN IP link] to operate directly, no localhost mapping needed." -> R.string.settings_long_018
        "Enter an absolute path the app can read, e.g. /storage/emulated/0/Download/model.gguf. If blocked by Android storage permissions, use \"Choose file\" instead." -> R.string.settings_long_019
        "Runs GGUF models inside the Linux Sandbox via llama.cpp; inference data never leaves the device. Supports resumable downloads from HTTPS / Hugging Face direct links, or import from the phone's file picker." -> R.string.settings_long_020
        else -> null
    }

@Composable
internal fun resolveLegacyString(source: String): String {
    legacyStringResource(source)?.let { return stringResource(it) }
    // NOTE: raw 字符串不做转义处理，此处必须写 \d；写成 \\d 会匹配字面 "\d" 导致永不命中。
    legacySystemModeRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_system_mode, it.groupValues[1], it.groupValues[2])
    }
    legacySystemCountRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_system_count, it.groupValues[1])
    }
    legacyModelSkillCountRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_model_skill_count, it.groupValues[1], it.groupValues[2])
    }
    legacyModelCountRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_model_count, it.groupValues[1])
    }
    legacySkillCountRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_skill_count, it.groupValues[1])
    }
    legacyItemCountRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_item_count, it.groupValues[1])
    }
    legacyRoundCountRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_round_count, it.groupValues[1])
    }
    legacyDownloadProgressRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_download_progress, it.groupValues[1], it.groupValues[2])
    }
    legacyDownloadedRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_downloaded, it.groupValues[1])
    }
    if (source.startsWith("New version available v")) {
        return stringResource(R.string.settings_dynamic_new_version, source.removePrefix("New version available v"))
    }
    if (source.startsWith("Delete ") && source.endsWith("?")) {
        return stringResource(R.string.settings_dynamic_delete_confirm, source.removePrefix("Delete ").removeSuffix("?"))
    }
    legacyToolDiscoveredRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_dynamic_tool_count, it.groupValues[1])
    }
    legacyRoundBudgetRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_text_0340, it.groupValues[1])
    }
    legacyTimesRegex.matchEntire(source)?.also {
        return stringResource(R.string.settings_text_0341, it.groupValues[1])
    }
    return source
}

/** Compatibility bridge while settings call sites move to direct R.string references. */
@Composable
fun LocalizedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) = top.yukonga.miuix.kmp.basic.Text(
    text = resolveLegacyString(text), modifier = modifier, color = color,
    fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight,
    fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration,
    textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
    softWrap = softWrap, maxLines = maxLines, minLines = minLines,
    onTextLayout = onTextLayout, style = style,
)

@Composable
fun LocalizedText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, androidx.compose.foundation.text.InlineTextContent> = mapOf(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) = top.yukonga.miuix.kmp.basic.Text(
    text = text, modifier = modifier, color = color, fontSize = fontSize,
    fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
    letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign,
    lineHeight = lineHeight, overflow = overflow, softWrap = softWrap,
    maxLines = maxLines, minLines = minLines, inlineContent = inlineContent,
    onTextLayout = onTextLayout, style = style,
)
