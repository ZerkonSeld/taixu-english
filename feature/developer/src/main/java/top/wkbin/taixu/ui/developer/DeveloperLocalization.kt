package top.wkbin.taixu.ui.developer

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
import top.wkbin.taixu.feature.developer.R

@StringRes
private fun localizedResource(source: String): Int? = when (source) {
        "Ed25519 public key (Base64)" -> R.string.developer_text_0001
        "Linux environment restored to initial state; workspace projects were not deleted." -> R.string.developer_text_0002
        "Linux environment reset failed" -> R.string.developer_text_0003
        "RootFS is already up to date." -> R.string.developer_text_0004
        "RootFS update complete; user data preserved." -> R.string.developer_text_0005
        "Runtime initialization failed" -> R.string.developer_text_0006
        "Runtime core capabilities checked" -> R.string.developer_text_0007
        "Shell command" -> R.string.developer_text_0008
        "Download and initialize" -> R.string.developer_text_0009
        "Download cache" -> R.string.developer_text_0010
        "Save configuration" -> R.string.developer_text_0011
        "Stop" -> R.string.developer_text_0012
        "Health check" -> R.string.developer_text_0013
        "Health check issues" -> R.string.developer_text_0014
        "Health check passed" -> R.string.developer_text_0015
        "Shared Runtime cleaned up." -> R.string.developer_text_0016
        "Close" -> R.string.developer_text_0017
        "Prepare PRoot" -> R.string.developer_text_0018
        "Prepare PRoot launch components" -> R.string.developer_text_0019
        "Create workspace" -> R.string.developer_text_0020
        "Create runtime directory" -> R.string.developer_text_0021
        "Initializing" -> R.string.developer_text_0022
        "Initialization complete." -> R.string.developer_text_0023
        "Refresh" -> R.string.developer_text_0024
        "Cancel" -> R.string.developer_text_0025
        "Cancel download" -> R.string.developer_text_0026
        "Only deletes inactive downloads and temp files; does not affect the Linux system, tools or workspace." -> R.string.developer_text_0027
        "Cleanable Runtimes" -> R.string.developer_text_0028
        "Background Linux processes & disk usage" -> R.string.developer_text_0029
        "Background processes" -> R.string.developer_text_0030
        "No" -> R.string.developer_text_0031
        "Command cannot be empty." -> R.string.developer_text_0032
        "Command diagnostics" -> R.string.developer_text_0033
        "Run a one-off Shell command in the isolated Linux environment" -> R.string.developer_text_0034
        "Copy" -> R.string.developer_text_0035
        "Copy all" -> R.string.developer_text_0036
        "Failed" -> R.string.developer_text_0037
        "Storage usage" -> R.string.developer_text_0038
        "This will delete the current Linux RootFS, installed tools and sandbox cache, but keep /workspace projects and phone shared storage. This cannot be undone." -> R.string.developer_text_0039
        "Downloads and verifies the new version online, keeping /root and /opt/taixu. Background Linux processes stop during the update; the old version is restored automatically on failure." -> R.string.developer_text_0040
        "This removes shared Runtimes not referenced by any tool and cannot be automatically restored." -> R.string.developer_text_0041
        "Workspace" -> R.string.developer_text_0042
        "Workspace writable" -> R.string.developer_text_0043
        "Tool data" -> R.string.developer_text_0044
        "Tool manifest configuration saved." -> R.string.developer_text_0045
        "Tool source" -> R.string.developer_text_0046
        "Tool programs" -> R.string.developer_text_0047
        "Disabled (no local log file written)" -> R.string.developer_text_0048
        "Ready" -> R.string.developer_text_0049
        "Up to date" -> R.string.developer_text_0050
        "Developer Console" -> R.string.developer_text_0051
        "Error" -> R.string.developer_text_0052
        "Reference count is 0" -> R.string.developer_text_0053
        "No shared Runtime can be safely cleaned right now." -> R.string.developer_text_0054
        "No registered background processes." -> R.string.developer_text_0055
        "Restore Linux to initial state" -> R.string.developer_text_0056
        "Restore Linux to initial state?" -> R.string.developer_text_0057
        "Run command" -> R.string.developer_text_0058
        "Note: whoever controls the manifest URL can also supply the public key; a self-provided key only guards against transfer corruption / verifies content consistency and does not provide end-to-end tamper protection. For a real trust anchor, embed a fixed public key in the APK." -> R.string.developer_text_0059
        "Log copied" -> R.string.developer_text_0060
        "Logs copied to clipboard" -> R.string.developer_text_0061
        "Yes" -> R.string.developer_text_0062
        "Agent execution flow, tool calls and error details persisted locally" -> R.string.developer_text_0063
        "Agent log cleared." -> R.string.developer_text_0064
        "Agent local debug log" -> R.string.developer_text_0065
        "Agent Diagnostics" -> R.string.developer_text_0066
        "No logs yet" -> R.string.developer_text_0067
        "Update Linux RootFS?" -> R.string.developer_text_0068
        "Update RootFS" -> R.string.developer_text_0069
        "Not initialized" -> R.string.developer_text_0070
        "Architecture" -> R.string.developer_text_0071
        "View log" -> R.string.developer_text_0072
        "Check free space" -> R.string.developer_text_0073
        "Check for updates" -> R.string.developer_text_0074
        "A new RootFS version was detected and can be updated." -> R.string.developer_text_0075
        "Update available" -> R.string.developer_text_0076
        "Detect device architecture" -> R.string.developer_text_0077
        "Downloading and verifying tool manifest…" -> R.string.developer_text_0078
        "Checking RootFS OCI manifest…" -> R.string.developer_text_0079
        "Reading" -> R.string.developer_text_0080
        "Reading storage info…" -> R.string.developer_text_0081
        "Manifest HTTPS URL" -> R.string.developer_text_0082
        "Clean up" -> R.string.developer_text_0083
        "Clear download cache" -> R.string.developer_text_0084
        "Clear download cache?" -> R.string.developer_text_0085
        "Clear" -> R.string.developer_text_0086
        "Unknown version" -> R.string.developer_text_0087
        "Confirm update" -> R.string.developer_text_0088
        "Confirm cleanup" -> R.string.developer_text_0089
        "Confirm reset" -> R.string.developer_text_0090
        "Signature HTTPS URL" -> R.string.developer_text_0091
        "System" -> R.string.developer_text_0092
        "Failed to read cleanable Runtimes" -> R.string.developer_text_0093
        "Failed to read background processes" -> R.string.developer_text_0094
        "Failed to read storage usage" -> R.string.developer_text_0095
        "Resource management" -> R.string.developer_text_0096
        "Run health check" -> R.string.developer_text_0097
        "Runtime basics" -> R.string.developer_text_0098
        "Runtime cache cleared." -> R.string.developer_text_0099
        "Only shared dependencies not referenced by any tool are listed here; cleanup runs package manager cleanup inside the Linux sandbox." -> R.string.developer_text_0100
        "Remote manifest update: HTTPS + Ed25519 signature verification (a custom public key only guards against transfer corruption, not a tamper-proof trust anchor)" -> R.string.developer_text_0101
        "Good for quick diagnostics; does not create a persistent Terminal session" -> R.string.developer_text_0102
        "Configure DNS" -> R.string.developer_text_0103
        "Configure Linux system" -> R.string.developer_text_0104
        "Configure environment variables" -> R.string.developer_text_0105
        "Re-check initialization" -> R.string.developer_text_0106
        "Retry initialization" -> R.string.developer_text_0107
        "Error" -> R.string.developer_text_0108
        "Message feedback" -> R.string.developer_text_0109
        "User ratings of assistant messages, read-only (up to 50)" -> R.string.developer_text_0110
        "No feedback yet" -> R.string.developer_text_0111
        "Helpful" -> R.string.developer_text_0112
        "Problem" -> R.string.developer_text_0113
        "Unknown session" -> R.string.developer_text_0114
        "Unattended · Approval bypass" -> R.string.developer_text_0115
        "Allow decisions, failures and approval-exempt bypasses under schedules / delegations / workflows (up to 50)" -> R.string.developer_text_0116
        "No unattended bypass records yet" -> R.string.developer_text_0117
        "Schedule" -> R.string.developer_text_0118
        "Delegation" -> R.string.developer_text_0119
        "Workflow" -> R.string.developer_text_0120
        "Session grant" -> R.string.developer_text_0121
        "Grant exemption" -> R.string.developer_text_0122
        "Lane handoff" -> R.string.developer_text_0123
        "Policy denial" -> R.string.developer_text_0124
        "Allow decision" -> R.string.developer_text_0125
        "Execution failed" -> R.string.developer_text_0126
        else -> null
    }

@Composable
internal fun resolveLocalizedString(source: String): String {
    localizedResource(source)?.let { return stringResource(it) }
    return when {
        source.endsWith(" active processes") -> stringResource(R.string.developer_active_process_count, source.removeSuffix(" active processes"))
        source.startsWith("RootFS update failed: ") -> stringResource(R.string.developer_rootfs_update_failed, source.removePrefix("RootFS update failed: "))
        source.startsWith("RootFS update check failed: ") -> stringResource(R.string.developer_rootfs_check_failed, source.removePrefix("RootFS update check failed: "))
        source.startsWith("Failed to stop process: ") -> stringResource(R.string.developer_stop_process_failed, source.removePrefix("Failed to stop process: "))
        source.startsWith("Health check failed: ") -> stringResource(R.string.developer_health_check_failed, source.removePrefix("Health check failed: "))
        source.startsWith("Initialization failed: ") -> stringResource(R.string.developer_initialization_failed, source.removePrefix("Initialization failed: "))
        source.startsWith("Command execution failed: ") -> stringResource(R.string.developer_command_failed, source.removePrefix("Command execution failed: "))
        source.startsWith("Tool manifest updated: ") -> stringResource(R.string.developer_manifest_updated, source.removePrefix("Tool manifest updated: ").removeSuffix(" tools."))
        source.startsWith("Enabled (file size: ") -> stringResource(R.string.developer_log_enabled_size, source.removePrefix("Enabled (file size: ").removeSuffix(")"))
        source.startsWith("Update failed: ") -> stringResource(R.string.developer_update_failed, source.removePrefix("Update failed: "))
        source.startsWith("Clean ") && source.endsWith("?") -> stringResource(R.string.developer_clean_runtime_confirm, source.removePrefix("Clean ").removeSuffix("?"))
        source.startsWith("Cleanup failed: ") -> stringResource(R.string.developer_cleanup_failed, source.removePrefix("Cleanup failed: "))
        source.startsWith("Device free space ") -> stringResource(R.string.developer_device_space_available, source.removePrefix("Device free space "))
        source.endsWith(" feedback") -> stringResource(R.string.developer_feedback_count, source.removeSuffix(" feedback"))
        source.endsWith(" bypasses") -> stringResource(R.string.developer_unattended_audit_count, source.removeSuffix(" bypasses"))
        source.startsWith("Reset failed: ") -> stringResource(R.string.developer_reset_failed, source.removePrefix("Reset failed: "))
        else -> source
    }
}

@Composable
fun LocalizedText(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified, fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null, fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified, textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = LocalTextStyle.current,
) = top.yukonga.miuix.kmp.basic.Text(
    text = resolveLocalizedString(text), modifier = modifier, color = color,
    fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight,
    fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration,
    textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
    softWrap = softWrap, maxLines = maxLines, minLines = minLines,
    onTextLayout = onTextLayout, style = style,
)

@Composable
fun LocalizedText(
    text: AnnotatedString, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified, fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null, fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified, textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
    inlineContent: Map<String, androidx.compose.foundation.text.InlineTextContent> = mapOf(),
    onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = LocalTextStyle.current,
) = top.yukonga.miuix.kmp.basic.Text(
    text = text, modifier = modifier, color = color, fontSize = fontSize,
    fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
    letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign,
    lineHeight = lineHeight, overflow = overflow, softWrap = softWrap,
    maxLines = maxLines, minLines = minLines, inlineContent = inlineContent,
    onTextLayout = onTextLayout, style = style,
)
