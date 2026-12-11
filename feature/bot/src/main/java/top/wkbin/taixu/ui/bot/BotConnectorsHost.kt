package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import top.wkbin.taixu.harness.bot.BotCookieSlotManager
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSwitch
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun rememberBrowserTakeoverState(
    takeoverBus: BotBrowserTakeoverBus = koinInject(),
): Pair<BrowserTakeoverUiState, BotBrowserTakeoverBus> {
    val state by takeoverBus.state.collectAsStateWithLifecycle()
    return state to takeoverBus
}

@Composable
internal fun BotConnectorsOverlayHost(
    showHub: Boolean,
    takeoverUrl: String?,
    targetBotId: String? = null,
    onDismissHub: () -> Unit,
    onOpenTakeoverUrl: (String) -> Unit,
    onDismissTakeover: () -> Unit,
    onOpenBotTemplates: (() -> Unit)? = null,
    onHandbackResume: ((String) -> Unit)? = null,
    takeoverBus: BotBrowserTakeoverBus = koinInject(),
    connectorController: BotConnectorController = koinInject(),
) {
    val cookieSlotManager = getKoin().getOrNull<BotCookieSlotManager>()
    val takeoverState by takeoverBus.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    if (showHub) {
        BotConnectorsHubSheet(
            targetBotId = targetBotId,
            onDismiss = onDismissHub,
            onOpenWebUrl = { url -> onOpenTakeoverUrl(url) },
            onOpenBotTemplates = onOpenBotTemplates,
        )
    }

    if (takeoverUrl != null) {
        BotBrowserTakeoverSheet(
            initialUrl = takeoverUrl,
            takeoverBus = takeoverBus,
            state = takeoverState,
            targetBotId = targetBotId,
            cookieSlotManager = cookieSlotManager,
            onDismiss = onDismissTakeover,
            onOAuthCallback = { uri ->
                scope.launch {
                    connectorController.completeOAuthCallback(uri)
                    cookieSlotManager?.exitUiTakeover()
                    takeoverBus.releaseControlToBot()
                    onDismissTakeover()
                }
            },
            onHandbackAndResume = onHandbackResume,
        )
    }
}

@Composable
internal fun BotCookieIsolationCard(
    botId: String,
    isPrivate: Boolean,
    enabled: Boolean,
) {
    val koin = getKoin()
    val cookieSlotManager = remember(koin) { koin.getOrNull<BotCookieSlotManager>() } ?: return
    val scope = rememberCoroutineScope()
    val emptyIds = remember { MutableStateFlow(emptySet<String>()) }
    val isolatedIds by (cookieSlotManager.isolatedBotIds ?: emptyIds).collectAsStateWithLifecycle()
    var clearCountTick by remember { mutableIntStateOf(0) }
    val isolated = isPrivate || botId in isolatedIds
    val domainCount = remember(botId, isolatedIds, clearCountTick) { cookieSlotManager.slotDomainCount(botId) }

    RuntimeCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RuntimeIcon(RuntimeIconName.Globe, Modifier.size(20.dp), tint = RuntimeTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Private web account slot (cookie isolation)", style = RuntimeTheme.typography.titleSmall)
                    Text(
                        if (isPrivate) "Private Bot has a forced private cookie slot, not shared with the global web sign-in session"
                        else "When on, this Bot has encrypted, isolated web cookies; it can sign in to a secondary account and cannot read the main account's sign-in session",
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RuntimeSwitch(
                    checked = isolated,
                    onCheckedChange = { next -> scope.launch { cookieSlotManager.setBotIsolated(botId, next) } },
                    enabled = enabled && !isPrivate,
                )
            }
            if (isolated && domainCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Private slot has saved sign-in sessions for $domainCount sites",
                        style = RuntimeTheme.typography.labelSmall,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                    BotCompactPill(
                        text = "Clear slot",
                        onClick = {
                            scope.launch {
                                cookieSlotManager.clearBotSlot(botId)
                                clearCountTick++
                            }
                        },
                    )
                }
            }
        }
    }
}
