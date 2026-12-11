package top.wkbin.taixu.ui.bot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotRuntimeMode
import top.wkbin.taixu.core.model.bot.ExternalAgentRuntimeToken
import top.wkbin.taixu.runtime.webchat.ExternalAgentRuntimeServerStatus
import top.wkbin.taixu.ui.components.RuntimeButton
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeFilterChip
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSwitch
import top.wkbin.taixu.ui.components.StatusBadge
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.RuntimeSpacing
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun BotExternalRuntimePanel(
    bot: Bot,
    busy: Boolean,
    tokens: List<ExternalAgentRuntimeToken>,
    issuedPlaintext: String?,
    serverStatus: ExternalAgentRuntimeServerStatus,
    onIssue: (label: String, expiresAt: Long?) -> Unit,
    onRevoke: (tokenId: String) -> Unit,
    onRevokeExpired: () -> Unit,
    onRestoreLocal: () -> Unit,
    onToggleServer: (Boolean) -> Unit,
    onClearIssued: () -> Unit,
) {
    if (bot.isMainBot) return
    val context = LocalContext.current
    var label by remember(bot.id) { mutableStateOf("laptop") }
    /** null = unlimited; otherwise days until expiry. */
    var expiryDays by remember(bot.id) { mutableStateOf<Int?>(null) }
    val now = System.currentTimeMillis()
    val openTokens = tokens.filter { it.revokedAt == null }
    val activeTokens = openTokens.filter { it.isActive(now) }
    val expiredTokens = openTokens.filter { !it.isActive(now) }
    Column(verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("External Runtime", style = RuntimeTheme.typography.bodyMedium)
            StatusBadge(if (bot.runtimeMode == BotRuntimeMode.EXTERNAL) "EXTERNAL" else "LOCAL")
        }
        Text(
            "An executor on a computer or server uses a Runtime token to claim this member's group inbox. Authentication uses only the token, not the Web console PIN.",
            style = RuntimeTheme.typography.labelSmall,
            color = RuntimeTheme.colorScheme.onSurfaceVariant,
        )
        if (bot.runtimeMode == BotRuntimeMode.EXTERNAL && activeTokens.isEmpty()) {
            Text(
                "No usable Runtime token: the local pump won't claim this member's inbox. Issue a new token, or switch back to on-phone execution.",
                style = RuntimeTheme.typography.labelSmall,
                color = RuntimeTheme.colorScheme.error,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("LAN Runtime service", style = RuntimeTheme.typography.bodyMedium)
                if (serverStatus.isRunning) {
                    Text(
                        serverStatus.accessUrl,
                        style = RuntimeTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = RuntimeTheme.colorScheme.primary,
                    )
                    Text(
                        "claim ${serverStatus.claimUrl}",
                        style = RuntimeTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            RuntimeSwitch(
                checked = serverStatus.isRunning,
                onCheckedChange = onToggleServer,
                enabled = !busy,
            )
        }
        RuntimeFilledTextField(
            value = label,
            onValueChange = { label = it.take(40) },
            labelText = "Token note",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Token validity", style = RuntimeTheme.typography.bodyMedium)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RuntimeFilterChip(
                    selected = expiryDays == null,
                    onClick = { expiryDays = null },
                    enabled = !busy,
                    label = { Text("No limit") },
                )
                listOf(7 to "7 days", 30 to "30 days").forEach { (days, chip) ->
                    RuntimeFilterChip(
                        selected = expiryDays == days,
                        onClick = { expiryDays = days },
                        enabled = !busy,
                        label = { Text(chip) },
                    )
                }
            }
            val previewExpiresAt = expiryDays?.let { System.currentTimeMillis() + it * 24L * 60L * 60L * 1000L }
            Text(
                previewExpiresAt?.let { "Expires around ${formatCapabilityDeadline(it)}; the token becomes invalid immediately after expiry." }
                    ?: "No expiry; you can revoke it or switch back to on-phone execution at any time.",
                style = RuntimeTheme.typography.labelSmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant,
            )
        }
        RuntimeButton(
            onClick = {
                val expiresAt = expiryDays?.let { System.currentTimeMillis() + it * 24L * 60L * 60L * 1000L }
                onIssue(label, expiresAt)
            },
            enabled = !busy && label.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Issue Runtime token") }
        issuedPlaintext?.let { token ->
            Text("Plaintext is shown only once; copy it to the external executor now.", style = RuntimeTheme.typography.labelSmall,
                color = RuntimeTheme.colorScheme.onSurfaceVariant)
            Text(
                token,
                style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                color = RuntimeTheme.colorScheme.primary,
            )
            top.wkbin.taixu.ui.components.RuntimeActionRow(modifier = Modifier.fillMaxWidth()) {
                RuntimeOutlinedButton(onClick = {
                    copyText(context, "TaiXu external Runtime token", token)
                    onClearIssued()
                }) { Text("Copy token") }
                if (serverStatus.isRunning) {
                    RuntimeOutlinedButton(onClick = {
                        copyText(context, "TaiXu external Runtime URL", serverStatus.accessUrl)
                    }) { Text("Copy URL") }
                    RuntimeOutlinedButton(onClick = {
                        copyText(
                            context,
                            "TaiXu external Runtime environment variables",
                            "TAIXU_RUNTIME_BASE=${serverStatus.accessUrl}\nTAIXU_RUNTIME_TOKEN=$token\n",
                        )
                    }) { Text("Copy environment variables") }
                }
            }
        }
        openTokens.forEach { token ->
            val expired = !token.isActive(now)
            val expiresAt = token.expiresAt
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(token.label, style = RuntimeTheme.typography.bodyMedium)
                        if (expired) StatusBadge("Expired")
                    }
                    Text(
                        buildString {
                            append(token.id.take(8))
                            when {
                                expired -> append(" · Invalid, can be cleaned up")
                                expiresAt != null -> {
                                    append(" · Expires ")
                                    append(formatCapabilityDeadline(expiresAt))
                                }
                                else -> append(" · No limit")
                            }
                        },
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RuntimeOutlinedButton(onClick = { onRevoke(token.id) }, enabled = !busy) {
                    Text(if (expired) "Clean up" else "Revoke", color = RuntimeTheme.colorScheme.error)
                }
            }
        }
        if (expiredTokens.isNotEmpty()) {
            RuntimeOutlinedButton(
                onClick = onRevokeExpired,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Clean up all expired tokens") }
        }
        if (bot.runtimeMode == BotRuntimeMode.EXTERNAL) {
            RuntimeOutlinedButton(
                onClick = onRestoreLocal,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Switch back to on-phone execution") }
        }
    }
}

private fun copyText(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
