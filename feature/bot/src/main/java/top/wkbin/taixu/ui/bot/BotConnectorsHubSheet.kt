package top.wkbin.taixu.ui.bot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeFilterChip
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeSectionTitle
import top.wkbin.taixu.ui.components.RuntimeSwitch
import top.wkbin.taixu.ui.components.RuntimeWidthClass
import top.wkbin.taixu.ui.components.widthClassOf
import top.wkbin.taixu.ui.miuix.ModalBottomSheet
import top.wkbin.taixu.ui.miuix.RuntimeTheme
import top.wkbin.taixu.ui.miuix.rememberModalBottomSheetState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleSurface

@Composable
internal fun BotConnectorsHubSheet(
    targetBotId: String? = null,
    onDismiss: () -> Unit,
    onOpenWebUrl: (String) -> Unit,
    onOpenBotTemplates: (() -> Unit)? = null,
    controller: BotConnectorController = koinInject(),
) {
    val snapshot by remember(controller, targetBotId) {
        controller.observeHubSnapshot(targetBotId)
    }.collectAsStateWithLifecycle(initialValue = BotConnectorsHubSnapshot())

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var editingItem by remember { mutableStateOf<BotConnectorLiveStatus?>(null) }
    var oauthError by remember { mutableStateOf<String?>(null) }

    val term = query.trim()
    val filteredItems = remember(snapshot.items, term, selectedCategory) {
        snapshot.items.filter { item ->
            (selectedCategory == null || item.spec.category.name == selectedCategory) &&
                (term.isEmpty() ||
                    item.spec.name.contains(term, ignoreCase = true) ||
                    item.spec.summary.contains(term, ignoreCase = true))
        }
    }
    val connectedCount = remember(snapshot.items) { snapshot.items.count { it.isConnected } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        title = if (connectedCount > 0) "Connectors & Skills ($connectedCount connected)" else "Connectors & Skills Center",
        scrollState = scrollState,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            val useTwoColumns = widthClassOf(maxWidth.value) != RuntimeWidthClass.Compact

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BotSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search apps, web authorizations or Skills…",
                        modifier = Modifier.weight(1f),
                    )
                    if (onOpenBotTemplates != null) {
                        BotCompactPill(
                            text = "Bot Market",
                            onClick = {
                                onDismiss()
                                onOpenBotTemplates()
                            },
                        )
                    }
                }

                // 人工接管浏览器快捷控制台
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleSurface(
                            RuntimeTheme.colorScheme.primary.copy(alpha = 0.08f),
                            cornerRadius = 13.dp,
                        )
                        .clickable { onOpenWebUrl(snapshot.takeover.activeUrl) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RuntimeIcon(
                        RuntimeIconName.Globe,
                        Modifier.size(19.dp),
                        tint = RuntimeTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (snapshot.takeover.humanInControl) {
                                "🖐️ Manual takeover · Co-browsing paused"
                            } else {
                                "Built-in browser co-browsing & manual takeover"
                            },
                            style = RuntimeTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Take over at any time for QR scans, captchas or payment confirmations",
                            style = RuntimeTheme.typography.labelSmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BotCompactPill(
                        text = "Open web page",
                        primary = snapshot.takeover.humanInControl,
                        onClick = { onOpenWebUrl(snapshot.takeover.activeUrl) },
                    )
                }

                // 后台无人值守安全门禁
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleBackground(
                            RuntimeTheme.colorScheme.surfaceContainerLow,
                            cornerRadius = 12.dp,
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Unattended domain safety lock", style = RuntimeTheme.typography.labelLarge, maxLines = 1)
                        Text(
                            "Prevent scheduled tasks from opening new sites in the background on their own",
                            style = RuntimeTheme.typography.labelSmall,
                            color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RuntimeSwitch(
                        checked = snapshot.blockUnattendedNav,
                        onCheckedChange = { controller.setBlockUnattendedNav(it) },
                    )
                }

                // 分类筛选胶囊
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RuntimeFilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All") },
                    )
                    BotConnectorCategory.entries.forEach { cat ->
                        RuntimeFilterChip(
                            selected = selectedCategory == cat.name,
                            onClick = { selectedCategory = cat.name },
                            label = { Text(cat.title) },
                        )
                    }
                    RuntimeFilterChip(
                        selected = selectedCategory == "PHONE_SKILLS",
                        onClick = { selectedCategory = "PHONE_SKILLS" },
                        label = { Text("Phone Skills (${snapshot.phoneSkills.size})") },
                    )
                }

                // 应用连接器列表（窄屏手机单列完整展示不截断，宽屏平板双列排布）
                if (selectedCategory != "PHONE_SKILLS") {
                    val grouped = remember(filteredItems) { filteredItems.groupBy { it.spec.category } }
                    BotConnectorCategory.entries.forEach { cat ->
                        val sectionList = grouped[cat].orEmpty()
                        if (sectionList.isNotEmpty()) {
                            RuntimeSectionTitle(cat.title)
                            if (useTwoColumns) {
                                sectionList.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        pair.forEach { item ->
                                            ConnectorGridTile(
                                                item = item,
                                                onClick = { editingItem = item },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                sectionList.forEach { item ->
                                    ConnectorGridTile(
                                        item = item,
                                        onClick = { editingItem = item },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                if (selectedCategory == null || selectedCategory == "PHONE_SKILLS") {
                    RuntimeSectionTitle("On-device app control Skills")
                    if (snapshot.phoneSkills.isEmpty()) {
                        top.wkbin.taixu.ui.components.RuntimeSheetCard(
                            contentPadding = PaddingValues(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "After the Bot completes at least 3 phone app steps on the virtual screen, a Skill draft is saved automatically; it stops and hands back to you on password and payment pages.",
                                style = RuntimeTheme.typography.labelSmall,
                                color = RuntimeTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        snapshot.phoneSkills.forEach { skill ->
                            PhoneSkillRowCard(
                                skill = skill,
                                onAccept = { controller.acceptPhoneSkill(skill.name) },
                                onDisable = { controller.disablePhoneSkill(skill.name) },
                            )
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { current ->
        BotConnectorConfigDialog(
            status = current,
            hasTargetBot = targetBotId != null,
            oauthError = oauthError,
            onDismiss = {
                editingItem = null
                oauthError = null
            },
            onOpenWebLogin = { url ->
                scope.launch { controller.authorizeBrowserForBot(targetBotId) }
                onDismiss()
                onOpenWebUrl(url)
            },
            onClearWebCookie = {
                controller.clearConnectorWebCookies(current.spec)
            },
            onStartOAuth = { mcpUrl ->
                oauthError = null
                scope.launch {
                    controller.beginMcpOAuth(current.spec, mcpUrl, targetBotId)
                        .onSuccess { authUrl ->
                            editingItem = null
                            onDismiss()
                            onOpenWebUrl(authUrl)
                        }
                        .onFailure { err ->
                            oauthError = err.message ?: "This endpoint doesn't support automatic OAuth discovery; use a static token or web sign-in instead"
                        }
                }
            },
            onSaveApiConnection = { token, mcpUrl, onlyThisBot ->
                scope.launch {
                    controller.connectApiOrMcp(current.spec, token, mcpUrl, targetBotId, onlyThisBot)
                }
            },
            onDisconnect = {
                scope.launch { controller.disconnect(current.spec) }
            },
        )
    }
}
