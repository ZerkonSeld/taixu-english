package top.wkbin.taixu.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import top.wkbin.taixu.core.common.translation.TranslationModelStatus
import top.wkbin.taixu.core.datastore.AgentPreferences
import top.wkbin.taixu.core.model.AgentDepartments
import top.wkbin.taixu.core.model.AgentSkill
import top.wkbin.taixu.core.model.AgentSubagent
import top.wkbin.taixu.core.model.ApprovalMode
import top.wkbin.taixu.core.model.RunMode
import top.wkbin.taixu.core.model.RunningSendMode
import top.wkbin.taixu.core.model.skill.ClawHubMarketItem
import top.wkbin.taixu.harness.ContextWindowPolicy
import top.wkbin.taixu.ui.components.RuntimeAlertDialog
import top.wkbin.taixu.ui.components.RuntimeButton as Button
import top.wkbin.taixu.ui.components.RuntimeCard
import top.wkbin.taixu.ui.components.RuntimeCircularProgressIndicator as CircularProgressIndicator
import top.wkbin.taixu.ui.components.RuntimeFilledTextField
import top.wkbin.taixu.ui.components.RuntimeIcon
import top.wkbin.taixu.ui.components.RuntimeIconButton as IconButton
import top.wkbin.taixu.ui.components.RuntimeIconName
import top.wkbin.taixu.ui.components.RuntimeOutlinedButton as OutlinedButton
import top.wkbin.taixu.ui.components.RuntimeSwitch as Switch
import top.wkbin.taixu.ui.components.RuntimeTextButton as TextButton
import top.wkbin.taixu.ui.components.RuntimeTopBar
import top.wkbin.taixu.ui.components.SectionHeader
import top.wkbin.taixu.ui.components.previewOrNull
import top.wkbin.taixu.ui.components.previewStateOf
import top.wkbin.taixu.ui.components.runtimeContentPadding
import top.wkbin.taixu.ui.components.runtimeListScrollEffects
import top.wkbin.taixu.ui.components.runtimeScrollContentPadding
import top.wkbin.taixu.ui.components.runtimeScrollViewport
import top.wkbin.taixu.ui.miuix.*
import top.wkbin.taixu.ui.miuix.TopAppBarDefaults
import top.wkbin.taixu.ui.settings.LocalizedText as Text
import top.wkbin.taixu.ui.settings.skill.SkillSecurityAuditDialog

enum class AgentSettingsCategory { EXECUTION, SUBAGENTS, SKILLS }

@Composable
fun AgentSettingsScreen(
    onBack: () -> Unit,
    category: AgentSettingsCategory = AgentSettingsCategory.EXECUTION,
    viewModel: SettingsViewModel? = previewOrNull { koinViewModel() },
) {
    val thinkingExpanded by viewModel?.thinkingExpanded?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val translationModelStatus by viewModel?.translationModelStatus?.collectAsStateWithLifecycle() ?: previewStateOf(TranslationModelStatus.NotDownloaded)
    val thinkingAutoTranslate by viewModel?.thinkingAutoTranslate?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val chatRoundCollapse by viewModel?.chatRoundCollapse?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val customSystemPromptEnabled by viewModel?.customSystemPromptEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val customSystemPrompt by viewModel?.customSystemPrompt?.collectAsStateWithLifecycle() ?: previewStateOf("")
    // 自动标题偏好直连 AgentPreferences（不经 SettingsViewModel，避免顶格文件再增长）
    val agentPrefs = koinInject<AgentPreferences>()
    val autoTitleScope = rememberCoroutineScope()
    val autoTitleEnabled by agentPrefs.autoTitleEnabled.collectAsStateWithLifecycle(initialValue = true)
    val autoTitlePrompt by agentPrefs.autoTitlePrompt.collectAsStateWithLifecycle(initialValue = "")
    val autoTitleModelId by agentPrefs.autoTitleModelId.collectAsStateWithLifecycle(initialValue = "")
    val agentCharName by viewModel?.agentCharName?.collectAsStateWithLifecycle() ?: previewStateOf("")
    val agentUserName by viewModel?.agentUserName?.collectAsStateWithLifecycle() ?: previewStateOf("")
    val compactionEnabled by viewModel?.contextCompactionEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val maxToolRounds by viewModel?.maxToolRounds?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val roundLimitAutoContinuations by viewModel?.roundLimitAutoContinuations?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val autoWorkspaceCwd by viewModel?.autoWorkspaceCwd?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val commandOutputCompressionEnabled by viewModel?.commandOutputCompressionEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val baseCommandTimeoutSeconds by viewModel?.baseCommandTimeoutSeconds?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val approvalMode by viewModel?.approvalMode?.collectAsStateWithLifecycle() ?: previewStateOf(ApprovalMode.ASSISTED)
    val runMode by viewModel?.runMode?.collectAsStateWithLifecycle() ?: previewStateOf(RunMode.BUILD)
    val runningSendMode by viewModel?.runningSendMode?.collectAsStateWithLifecycle() ?: previewStateOf(RunningSendMode.QUEUE)
    val maxToolsPerRound by viewModel?.maxToolsPerRound?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val maxConsecutiveFailures by viewModel?.maxConsecutiveFailures?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val contextBudgetTokens by viewModel?.contextBudgetTokens?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val effectiveContextBudget by viewModel?.effectiveContextBudget?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val activeModelDeclaredTokens by viewModel?.activeModelDeclaredTokens?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val contextFoldingRatioPercent by viewModel?.contextFoldingRatioPercent?.collectAsStateWithLifecycle() ?: previewStateOf(0)
    val skills by viewModel?.allSkills?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val subagents by viewModel?.allSubagents?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val autoSubagentDelegation by viewModel?.autoSubagentDelegationEnabled?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val models by viewModel?.models?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val skillArchiveMessage by viewModel?.skillArchiveMessage?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val skillArchiveMessageIsError by viewModel?.skillArchiveMessageIsError?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val skillEvolutionSuggestions by viewModel?.skillEvolutionSuggestions?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val marketSkills by viewModel?.clawHubMarketSkills?.collectAsStateWithLifecycle() ?: previewStateOf(emptyList())
    val isMarketLoading by viewModel?.isMarketLoading?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val isMarketOfflinePreset by viewModel?.isMarketOfflinePreset?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    val pendingSkillInspection by viewModel?.pendingSkillInspection?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val preparingSkillId by viewModel?.preparingSkillId?.collectAsStateWithLifecycle() ?: previewStateOf(null)
    val isCommittingInstallation by viewModel?.isCommittingInstallation?.collectAsStateWithLifecycle() ?: previewStateOf(false)
    var showAddSkillDialog by remember { mutableStateOf(false) }
    var viewingSkillPrompt by remember { mutableStateOf<AgentSkill?>(null) }
    var editingSubagent by remember { mutableStateOf<AgentSubagent?>(null) }
    var showSubagentDialog by remember { mutableStateOf(false) }
    var deletingSubagent by remember { mutableStateOf<AgentSubagent?>(null) }
    var deletingSkill by remember { mutableStateOf<AgentSkill?>(null) }
    var subagentQuery by rememberSaveable { mutableStateOf("") }
    var skillQuery by rememberSaveable { mutableStateOf("") }
    var expandedDepartmentIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val visibleSubagentGroups = remember(subagents, subagentQuery) {
        val query = subagentQuery.trim().lowercase()
        subagents.asSequence()
            .filter { profile ->
                query.isBlank() || profile.name.lowercase().contains(query) ||
                    profile.id.lowercase().contains(query) || profile.description.lowercase().contains(query)
            }
            .groupBy { it.departmentId }
            .entries
            .sortedBy { AgentDepartments.find(it.key).sortOrder }
    }
    val visibleSkills = remember(skills, skillQuery) {
        val query = skillQuery.trim().lowercase()
        if (query.isBlank()) {
            skills
        } else {
            skills.filter { skill ->
                skill.name.lowercase().contains(query) || skill.id.lowercase().contains(query) ||
                    skill.description.lowercase().contains(query) || skill.category.lowercase().contains(query)
            }
        }
    }
    val skillArchivePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.size == 1) {
            viewModel?.inspectLocalSkillZip(uris.first())
        } else if (uris.isNotEmpty()) {
            viewModel?.importSkillArchives(uris)
        }
    }
    val skillDirPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) viewModel?.importSkillsFromTree(uri) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        containerColor = RuntimeTheme.colorScheme.surface,
        topBar = {
            RuntimeTopBar(
                title = when (category) {
                    AgentSettingsCategory.EXECUTION -> "Agent execution & context"
                    AgentSettingsCategory.SUBAGENTS -> "Sub-agent roles"
                    AgentSettingsCategory.SKILLS -> "Skills library"
                },
                onBack = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(runtimeScrollViewport(padding))
                .runtimeListScrollEffects(scrollBehavior.nestedScrollConnection),
            contentPadding = runtimeScrollContentPadding(padding, runtimeContentPadding(top = RuntimeSpacing.pageTop, bottom = RuntimeSpacing.pageBottom)),
            verticalArrangement = Arrangement.spacedBy(RuntimeSpacing.cardGap),
        ) {
            if (category == AgentSettingsCategory.EXECUTION) {
            // ---- 模块 1：模型思考与交互表现 ----
            item {
                SectionHeader(
                    title = "Thinking stream & execution behavior",
                    subtitle = "Control how the thinking process of reasoning Models like DeepSeek is shown and the Tool execution limits",
                )
            }
            item {
                AgentBlockTitle("Thinking display & translation")
            }
            item {
                PreferenceSegments {
                    row {
                        AgentToggleRow(RuntimeIconName.Brain, "Expand Model thinking by default",
                            if (thinkingExpanded) "Newly generated thinking will be expanded by default in the chat view" else "Thinking (including in-progress content) is collapsed by default; tap to expand",
                            thinkingExpanded) { viewModel?.setThinkingExpanded(it) }
                    }
                    row {
                        AgentToggleRow(RuntimeIconName.Globe, "Auto-translate English thinking to Chinese when expanded",
                            if (thinkingAutoTranslate) "When a thinking block is expanded and detected as English, it is translated with the local offline Model" else "Translate only when tapping the translate button on a thinking block",
                            thinkingAutoTranslate) { viewModel?.setThinkingAutoTranslate(it) }
                    }
                    row {
                        AgentToggleRow(RuntimeIconName.Compress, "Auto-collapse thinking and Tool steps from past turns",
                            if (chatRoundCollapse) "In finished past turns, thinking and Tool calls with more than 2 steps are collapsed into a \"Show more\" summary; tap to expand. The current turn is always shown in full" else "When off, keeps a natural single-line flow: all thinking and Tool calls are listed one by one",
                            chatRoundCollapse) { viewModel?.setChatRoundCollapse(it) }
                    }
                }
            }
            item {
                AgentBlockTitle("Offline translation language Model for thinking stream")
            }
            item {
                PreferenceSurface {
                    TranslationModelCard(
                        status = translationModelStatus,
                        onDownload = { viewModel?.downloadTranslationModel() },
                        onDelete = { viewModel?.deleteTranslationModel() },
                        onRetry = { viewModel?.downloadTranslationModel() },
                    )
                }
            }
            item {
                AgentBlockTitle("Execution context")
            }
            item {
                PreferenceSegments {
                    row {
                        AgentToggleRow(RuntimeIconName.FolderOpen, "Auto-inject linked Workspace path",
                            "When a Session is linked to a Workspace, base commands run with that directory as the working path (cwd) by default",
                            autoWorkspaceCwd) { viewModel?.setAutoWorkspaceCwd(it) }
                    }
                    row {
                        AgentToggleRow(RuntimeIconName.Compress, "Smart-compress Agent command output",
                            "Reduces context usage when the Agent reads git, search, test and Build logs; the Terminal and raw files are unaffected",
                            commandOutputCompressionEnabled) { viewModel?.setCommandOutputCompressionEnabled(it) }
                    }
                    row { ApprovalModeSelectorRow(approvalMode) { viewModel?.setApprovalMode(it) } }
                    row { RunModeSelectorRow(runMode) { viewModel?.setRunMode(it) } }
                    row { RunningSendModeSelectorRow(runningSendMode) { viewModel?.setRunningSendMode(it) } }
                }
            }
            hashlineSettingsItems(agentPrefs)
            item {
                AgentBlockTitle("Tool call limits")
            }
            item {
                PreferenceSegments {
                    row { BaseCommandTimeoutSliderRow(baseCommandTimeoutSeconds) { viewModel?.setBaseCommandTimeoutSeconds(it) } }
                    row { FirstResponseTimeoutRow() }
                    row { RoundsSliderRow(maxToolRounds) { viewModel?.setMaxToolRounds(it) } }
                    row { AutoContinuationSliderRow(roundLimitAutoContinuations, maxToolRounds) { viewModel?.setRoundLimitAutoContinuations(it) } }
                    row { ToolsPerRoundSliderRow(maxToolsPerRound) { viewModel?.setMaxToolsPerRound(it) } }
                    row { ConsecutiveFailuresSliderRow(maxConsecutiveFailures) { viewModel?.setMaxConsecutiveFailures(it) } }
                }
            }

            // ---- 模块 1.5：自动会话标题 ----
            item {
                SectionHeader(
                    title = "Auto Session titles",
                    subtitle = "After a turn ends, use the Model to generate a semantic title for Sessions with the default title",
                )
            }
            item {
                AutoTitleSettingsCard(
                    enabled = autoTitleEnabled,
                    onEnabledChange = { arg0 -> autoTitleScope.launch { agentPrefs.setAutoTitleEnabled(arg0) } },
                    prompt = autoTitlePrompt,
                    onPromptChange = { arg0 -> autoTitleScope.launch { agentPrefs.setAutoTitlePrompt(arg0) } },
                    modelId = autoTitleModelId,
                    onModelIdChange = { arg0 -> autoTitleScope.launch { agentPrefs.setAutoTitleModelId(arg0) } },
                    models = models,
                )
            }
            // ---- 模块 2：系统提示词与人设自定义 ----
            item {
                SectionHeader(
                    title = "System prompt & persona customization",
                    subtitle = "Customize the Agent's initial persona, environment notes and dynamic macro variable injection",
                )
            }
            item {
                AgentBlockTitle("Edit prompt")
            }
            item {
                SystemPromptCustomCard(
                    enabled = customSystemPromptEnabled,
                    onEnabledChange = { arg0 -> viewModel?.setCustomSystemPromptEnabled(arg0) },
                    prompt = customSystemPrompt,
                    onPromptChange = { arg0 -> viewModel?.setCustomSystemPrompt(arg0) },
                    charName = agentCharName,
                    onCharNameChange = { arg0 -> viewModel?.setAgentCharName(arg0) },
                    userName = agentUserName,
                    onUserNameChange = { arg0 -> viewModel?.setAgentUserName(arg0) },
                )
            }

            // ---- 模块 2：上下文记忆与智能压缩 ----
            item {
                SectionHeader(
                    title = "Context memory & smart compaction",
                    subtitle = "Optimize Token usage for long Tasks and avoid hitting the Model's context window limit",
                )
            }
            item {
                AgentBlockTitle("Compaction strategy")
            }
            item {
                PreferenceSegments {
                    row {
                        AgentToggleRow(RuntimeIconName.Compress, "Enable smart Context Compaction",
                            "When history exceeds the Token fold line, a structured summary is generated automatically, keeping recent original text, Task state and key file footprints",
                            compactionEnabled) { viewModel?.setContextCompactionEnabled(it) }
                    }
                    if (compactionEnabled) {
                        row { ContextBudgetSliderRow(contextBudgetTokens, activeModelDeclaredTokens) { viewModel?.setContextBudgetTokens(it) } }
                        row { ContextFoldingRatioSliderRow(contextFoldingRatioPercent, effectiveContextBudget, activeModelDeclaredTokens) { viewModel?.setContextFoldingRatioPercent(it) } }
                    }
                }
            }

            }

            if (category == AgentSettingsCategory.SUBAGENTS) {
            // ---- 模块 3：内置子智能体 ----
            item {
                SectionHeader(
                    title = "Software development Agents (${subagents.count { it.isEnabled }}/${subagents.size} enabled)",
                    subtitle = "Agency Agents · 9 R&D departments · MIT license · full prompts built in offline",
                )
            }
            item {
                AgentBlockTitle("Auto-delegation strategy")
            }
            item {
                PreferenceSurface {
                    AgentToggleRow(
                        icon = RuntimeIconName.Bot,
                        title = "Auto-detect and split Tasks",
                        subtitle = if (autoSubagentDelegation) {
                            "The main Agent decides on its own whether to dispatch complex, parallelizable Tasks"
                        } else {
                            "Dispatch only when the user explicitly asks for parallel or sub-agent collaboration"
                        },
                        checked = autoSubagentDelegation,
                        onCheckedChange = { arg0 -> viewModel?.setAutoSubagentDelegationEnabled(arg0) },
                    )
                }
            }
            item {
                AgentBlockTitle("Role list")
            }
            item {
                RuntimeFilledTextField(
                    value = subagentQuery,
                    onValueChange = { subagentQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("Search Agents"),
                    placeholder = { Text("Name, role ID or responsibilities") },
                    leadingIcon = { RuntimeIcon(RuntimeIconName.Search, Modifier.size(18.dp)) },
                    singleLine = true,
                )
            }
            item {
                Button(
                    onClick = {
                        editingSubagent = null
                        showSubagentDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = RuntimeTheme.colorScheme.primaryContainer),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuntimeIcon(RuntimeIconName.Plus, Modifier.size(16.dp), RuntimeTheme.colorScheme.onPrimaryContainer)
                        Text("Add sub-agent role", color = RuntimeTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Medium)
                    }
                }
            }
            visibleSubagentGroups.forEach { (departmentId, profiles) ->
                val expanded = subagentQuery.isNotBlank() || departmentId in expandedDepartmentIds
                item(key = "department:$departmentId") {
                    AgentDepartmentCard(
                        departmentId = departmentId,
                        enabledCount = profiles.count { it.isEnabled },
                        agentCount = profiles.size,
                        expanded = expanded,
                        onClick = {
                            if (subagentQuery.isBlank()) {
                                expandedDepartmentIds = if (expanded) {
                                    expandedDepartmentIds - departmentId
                                } else {
                                    expandedDepartmentIds + departmentId
                                }
                            }
                        },
                    )
                }
                if (expanded) {
                    items(profiles, key = { "subagent:${it.id}" }) { profile ->
                        SubagentProfileCard(
                            profile = profile,
                            modelLabel = profile.defaultModelId?.let { modelId ->
                                models.firstOrNull { it.id == modelId }?.let { model ->
                                    "${model.name} · ${profile.defaultModelVariant ?: model.model.substringBefore(',').trim()}"
                                } ?: "Model profile deleted"
                            } ?: "Follow main Agent",
                            onToggle = { enabled -> viewModel?.toggleSubagent(profile.id, enabled) },
                            onEdit = {
                                editingSubagent = profile
                                showSubagentDialog = true
                            },
                            onDelete = { deletingSubagent = profile },
                        )
                    }
                }
            }

            }

            if (category == AgentSettingsCategory.SKILLS) {
            // ---- 模块 4：Skill 专精技能库 ----
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(
                        title = "Skill library (${skills.count { it.isEnabled }}/${skills.size} enabled)",
                        subtitle = "Inject domain-specific standards and operating guidance into the Agent system prompt",
                    )
                }
            }
            item {
                AgentBlockTitle("Skill evolution")
            }
            item {
                PreferenceSurface {
                    AgentToggleRow(
                        icon = RuntimeIconName.Sparkles,
                        title = "Suggest saving or fixing Skills after chats",
                        subtitle = if (skillEvolutionSuggestions) {
                            "After successfully completing a round of work involving Tool calls, suggest creating a new Skill or fixing an existing custom Skill"
                        } else {
                            "Off: Skill evolution suggestion cards will no longer pop up after chats"
                        },
                        checked = skillEvolutionSuggestions,
                        onCheckedChange = { arg0 -> viewModel?.setSkillEvolutionSuggestions(arg0) },
                    )
                }
            }
            item {
                AgentBlockTitle("Skill management")
            }
            item {
                OutlinedButton(onClick = { skillArchivePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuntimeIcon(RuntimeIconName.FolderDownload, Modifier.size(16.dp))
                        Text("Import Skills from ZIP (multi-select supported)")
                    }
                }
            }
            item {
                OutlinedButton(onClick = { viewModel?.scanSkillDirectories() }, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuntimeIcon(RuntimeIconName.FolderOpen, Modifier.size(16.dp))
                        Text("Scan Skill directory for batch import")
                    }
                }
                Text(
                    text = "You can copy the whole skills directory from tools like rikkahub or aicode into attachments/skills or the Workspace skills directory; restart the app to batch import automatically. If you copy while running, tap the button above to scan now; already imported Skills won't be registered twice",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }
            item {
                OutlinedButton(onClick = { skillDirPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuntimeIcon(RuntimeIconName.Search, Modifier.size(16.dp))
                        Text("Import from a chosen directory (any location)")
                    }
                }
                Text(
                    text = "You can choose a single Skill or a Skill collection directory. A directory containing SKILL.md is imported as one complete Skill; its sub-documents and scripts are kept as resources and not listed separately",
                    style = RuntimeTheme.typography.bodySmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }
            item {
                Button(
                    onClick = { showAddSkillDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RuntimeTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = RuntimeTheme.colorScheme.primaryContainer),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RuntimeIcon(RuntimeIconName.Sparkles, Modifier.size(16.dp), RuntimeTheme.colorScheme.onPrimaryContainer)
                        Text("Add custom Skill", color = RuntimeTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Medium)
                    }
                }
            }

            item {
                RuntimeFilledTextField(
                    value = skillQuery,
                    onValueChange = { skillQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    labelText = resolveLegacyString("Search Skills"),
                    placeholder = { Text("Name, ID, category or description") },
                    leadingIcon = { RuntimeIcon(RuntimeIconName.Search, Modifier.size(18.dp)) },
                    singleLine = true,
                )
            }

            items(visibleSkills, key = { it.id }) { skill ->
                SkillCard(
                    skill = skill,
                    onToggle = { enabled -> viewModel?.toggleSkill(skill.id, enabled) },
                    onViewPrompt = { viewingSkillPrompt = skill },
                    onDelete = if (!skill.isBuiltin) { { deletingSkill = skill } } else null,
                )
            }
            if (visibleSkills.isEmpty()) {
                item {
                    Text(
                        text = "No Skills matching \"${skillQuery.trim()}\"",
                        style = RuntimeTheme.typography.bodyMedium,
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // ---- 模块 4.5：ClawHub 技能生态市场 ----
            item {
                SectionHeader(
                    title = "ClawHub Skill marketplace",
                    subtitle = if (isMarketOfflinePreset) {
                        "Offline curated mode: the following are built-in curated packages (remote marketplace not yet connected); the local engine still runs static security and compatibility checks before install"
                    } else {
                        "Curated community-standard Skill packages; the local engine runs static security and compatibility checks before download"
                    },
                )
            }

            if (isMarketLoading && marketSkills.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            } else {
                items(marketSkills, key = { "clawhub_" + it.id }) { marketItem ->
                    ClawHubMarketSkillCard(
                        item = marketItem,
                        isPreparing = preparingSkillId == marketItem.id,
                        onInstall = { viewModel?.prepareInstallMarketSkill(marketItem.id) },
                    )
                }
            }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    pendingSkillInspection?.let { inspection ->
        SkillSecurityAuditDialog(
            inspection = inspection,
            isCommitting = isCommittingInstallation,
            onConfirmInstall = { viewModel?.confirmSkillInstallation() },
            onDismiss = { viewModel?.dismissSkillInspection() },
        )
    }

    skillArchiveMessage?.let { message ->
        RuntimeAlertDialog(
            onDismissRequest = { viewModel?.clearSkillArchiveMessage() },
            title = { Text(if (!skillArchiveMessageIsError) "Skill import complete" else "Skill import failed", fontWeight = FontWeight.Medium) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { viewModel?.clearSkillArchiveMessage() }) { Text("Got it") } },
        )
    }

    // 查看 Skill 完整提示词弹窗
    viewingSkillPrompt?.let { skill ->
        RuntimeAlertDialog(
            onDismissRequest = { viewingSkillPrompt = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(skill.name, fontWeight = FontWeight.Medium)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(skill.description, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)
                    Text("Guidance prompt injected into the system (System Prompt):", style = RuntimeTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    Surface(
                        color = RuntimeTheme.colorScheme.surfaceContainerHigh,
                        shape = RuntimeTheme.shapes.chip,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            skill.systemPrompt,
                            modifier = Modifier.padding(10.dp),
                            style = RuntimeTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingSkillPrompt = null }) {
                    Text("Close")
                }
            },
        )
    }

    // 新增自定义 Skill 弹窗
    if (showAddSkillDialog) {
        AddSkillDialog(
            onDismiss = { showAddSkillDialog = false },
            onConfirm = { name, desc, prompt, cmd ->
                viewModel?.addCustomSkill(name, desc, prompt, cmd)
                showAddSkillDialog = false
            },
        )
    }

    if (showSubagentDialog) {
        SubagentEditorDialog(
            profile = editingSubagent,
            models = models,
            existingIds = subagents.mapTo(mutableSetOf()) { it.id },
            onDismiss = {
                showSubagentDialog = false
                editingSubagent = null
            },
            onConfirm = { roleId, name, description, prompt, defaultModelId, defaultModelVariant ->
                viewModel?.saveSubagent(
                    editingSubagent,
                    roleId,
                    name,
                    description,
                    prompt,
                    defaultModelId,
                    defaultModelVariant,
                )
                showSubagentDialog = false
                editingSubagent = null
            },
        )
    }

    deletingSkill?.let { skill ->
        RuntimeAlertDialog(
            onDismissRequest = { deletingSkill = null },
            title = { Text("Delete Skill", fontWeight = FontWeight.Medium) },
            text = { Text("Delete \"${skill.name}\"? Its script resource directory will also be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel?.deleteCustomSkill(skill.id)
                        deletingSkill = null
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSkill = null }) { Text("Cancel") }
            },
        )
    }

    deletingSubagent?.let { profile ->
        RuntimeAlertDialog(
            onDismissRequest = { deletingSubagent = null },
            title = { Text("Delete sub-agent", fontWeight = FontWeight.Medium) },
            text = { Text("Delete \"${profile.name}\"? This role will no longer take part in Task delegation.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel?.deleteSubagent(profile.id)
                        deletingSubagent = null
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSubagent = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AutoContinuationSliderRow(
    currentValue: Int,
    roundsPerSegment: Int,
    onValueChange: (Int) -> Unit,
) {
    var sliderVal by remember(currentValue) { mutableFloatStateOf(currentValue.toFloat()) }
    val continuations = sliderVal.toInt()
    val summary = if (continuations == 0) {
        "Stop and wait for user confirmation when rounds run out; suitable when you want to review each segment"
    } else {
        "When rounds run out, the Model first wraps up and records progress, then continues automatically without the user tapping Continue; total budget cap ${roundsPerSegment * (continuations + 1)} rounds"
    }
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderVal,
        onValueChange = { sliderVal = it },
        modifier = Modifier.fillMaxWidth(),
        title = "Auto-continue after rounds run out",
        summary = summary,
        valueText = if (continuations == 0) "Close" else "$continuations times",
        valueRange = 0f..10f,
        steps = 9,
        onValueChangeFinished = { onValueChange(sliderVal.toInt()) },
    )
}

@Composable
private fun ContextBudgetSliderRow(
    currentValue: Int,
    declaredTokens: Int?,
    onValueChange: (Int) -> Unit,
) {
    var sliderVal by remember(currentValue) { mutableFloatStateOf(currentValue.toFloat()) }
    val summary = if (declaredTokens != null) {
        "The active Model's context limit of ${declaredTokens / 1000}K is in use (explicitly configured or auto-detected), so this slider has no effect; it only serves as a fallback budget when the Model can't be identified and contextTokens isn't configured."
    } else {
        "The active Model's context limit wasn't detected, so this value is the effective budget; long Session history beyond the budget will have early content folded automatically."
    }
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderVal,
        onValueChange = { sliderVal = it },
        modifier = Modifier.fillMaxWidth(),
        title = "Context Token budget cap",
        summary = summary,
        valueText = "${sliderVal.toInt()} tok",
        valueRange = 8000f..2000000f,
        steps = 49,
        onValueChangeFinished = { onValueChange(sliderVal.toInt()) },
    )
}

/**
 * 「历史折叠线比例」滑块。
 *
 * 让历史在预算的一部分处就开始折叠，而不是等到预算减预留的硬线才动手——
 * 长会话可借此显著降低单次请求的 input token 量（省费用、降首字延迟）。
 */
@Composable
private fun ContextFoldingRatioSliderRow(
    currentValue: Int,
    budget: Int,
    declaredTokens: Int?,
    onValueChange: (Int) -> Unit,
) {
    var sliderVal by remember(currentValue) { mutableFloatStateOf(currentValue.toFloat()) }
    // 实时预览：按当前比例算出的折叠线，让用户直观看到「拖到多少就按多少折叠」。
    // 关键：budget 必须是**实际生效预算**（模型档案 contextTokens 优先，再钳到 MAX_CONTEXT_BUDGET），
    // 并且扣减引擎同款 system/输出/工具 schema 预留，否则设置页会高于真实折叠触发线。
    val previewSystemTokens = ContextWindowPolicy.estimateReservedPromptTokens(
        pureChat = false,
        toolDisabled = false,
    )
    val previewLimit = remember(sliderVal, budget, previewSystemTokens) {
        ContextWindowPolicy.foldingLimitFor(
            budget = budget,
            ratioPercent = sliderVal.toInt(),
            systemTokens = previewSystemTokens,
        ).coerceAtLeast(0)
    }
    val budgetHint = if (declaredTokens != null) {
        "Calculated using the current effective Model window of ${budget / 1000}K (explicitly configured or auto-adapted)" +
            (if (declaredTokens > ContextWindowPolicy.MAX_CONTEXT_BUDGET) {
                ", engine clamps to ${ContextWindowPolicy.MAX_CONTEXT_BUDGET / 1000}K"
            } else {
                ""
            }) +
            ". Preview already deducts system prompt/output/tool schema reserves."
    } else {
        "Calculated using the \"Context budget cap\" slider above (the Model's context limit is not currently detected). Preview already deducts system prompt/output/tool schema reserves."
    }
    val summary =
        "History starts folding at \"budget × ratio\"; default 100%. Lowering the ratio moves history into the summary earlier, saving input tokens." +
            "With current settings, the fold line is about ${previewLimit / 1000}K tok." + budgetHint
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderVal,
        onValueChange = { sliderVal = it },
        modifier = Modifier.fillMaxWidth(),
        title = "History fold line ratio",
        summary = summary,
        valueText = "${sliderVal.toInt()}%",
        valueRange = 10f..100f,
        steps = 8,
        onValueChangeFinished = { onValueChange(sliderVal.toInt()) },
    )
}

@Composable
private fun ToolsPerRoundSliderRow(
    currentValue: Int,
    onValueChange: (Int) -> Unit,
) {
    var sliderVal by remember(currentValue) { mutableFloatStateOf(currentValue.toFloat()) }
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderVal,
        onValueChange = { sliderVal = it },
        modifier = Modifier.fillMaxWidth(),
        title = "Max tool calls per turn",
        summary = "Prevents the model from bursting many tool calls at once, exhausting context or looping out of control",
        valueText = "${sliderVal.toInt()} calls",
        valueRange = 1f..30f,
        steps = 29,
        onValueChangeFinished = { onValueChange(sliderVal.toInt()) },
    )
}

@Composable
private fun ConsecutiveFailuresSliderRow(
    currentValue: Int,
    onValueChange: (Int) -> Unit,
) {
    var sliderVal by remember(currentValue) { mutableFloatStateOf(currentValue.toFloat()) }
    top.wkbin.taixu.ui.components.RuntimeSliderPreference(
        value = sliderVal,
        onValueChange = { sliderVal = it },
        modifier = Modifier.fillMaxWidth(),
        title = "Consecutive failure circuit-breaker threshold",
        summary = "Stop proactively when all tool calls fail for several consecutive turns, to avoid spinning in an endless loop",
        valueText = "${sliderVal.toInt()} rounds",
        valueRange = 2f..30f,
        steps = 28,
        onValueChangeFinished = { onValueChange(sliderVal.toInt()) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillCard(
    skill: AgentSkill,
    onToggle: (Boolean) -> Unit,
    onViewPrompt: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    RuntimeCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        borderColor = if (skill.isEnabled) RuntimeTheme.colorScheme.primary else Color.Transparent,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    skill.name,
                    style = RuntimeTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    color = RuntimeTheme.colorScheme.surfaceContainerHighest,
                    shape = RuntimeTheme.shapes.tiny,
                ) {
                    Text(
                        skill.category,
                        style = RuntimeTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val cmd = skill.triggerCommand
                if (cmd != null) {
                    Surface(
                        color = RuntimeTheme.colorScheme.primary.copy(alpha = 0.12f),
                        shape = RuntimeTheme.shapes.tiny,
                    ) {
                        Text(
                            cmd,
                            style = RuntimeTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            color = RuntimeTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Text(skill.description, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onViewPrompt, contentPadding = PaddingValues(0.dp)) {
                    Text("View guidance (Prompt)", style = RuntimeTheme.typography.labelMedium)
                }
                Spacer(Modifier.weight(1f))
                if (skill.isImmutable) {
                    Surface(
                        color = RuntimeTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = RuntimeTheme.shapes.tiny,
                    ) {
                        Text(
                            "System core, always loaded",
                            style = RuntimeTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = RuntimeTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                } else {
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp),
                            contentDescription = "Delete Skill",
                        ) {
                            RuntimeIcon(RuntimeIconName.Trash, Modifier.size(16.dp), RuntimeTheme.colorScheme.error)
                        }
                    }
                    Switch(
                        checked = skill.isEnabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = RuntimeTheme.colorScheme.onPrimary,
                            checkedTrackColor = RuntimeTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClawHubMarketSkillCard(
    item: ClawHubMarketItem,
    isPreparing: Boolean,
    onInstall: () -> Unit,
) {
    RuntimeCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = RuntimeTheme.colorScheme.surfaceContainerLow,
        borderColor = Color.Transparent,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    item.name,
                    style = RuntimeTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    color = RuntimeTheme.colorScheme.surfaceContainerHighest,
                    shape = RuntimeTheme.shapes.tiny,
                ) {
                    Text(
                        item.category,
                        style = RuntimeTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    color = RuntimeTheme.colorScheme.primary.copy(alpha = 0.1f),
                    shape = RuntimeTheme.shapes.tiny,
                ) {
                    Text(
                        "v${item.version}",
                        style = RuntimeTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        color = RuntimeTheme.colorScheme.primary,
                    )
                }
            }
            Text(item.description, style = RuntimeTheme.typography.bodySmall, color = RuntimeTheme.colorScheme.onSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Author: ${item.author} · ★ ${item.stars}",
                    style = RuntimeTheme.typography.labelSmall,
                    color = RuntimeTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    isPreparing -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            shape = RuntimeTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                                Text("Reviewing…", style = RuntimeTheme.typography.labelSmall)
                            }
                        }
                    }
                    item.isInstalled -> {
                        OutlinedButton(
                            onClick = {},
                            enabled = false,
                            shape = RuntimeTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("Installed", style = RuntimeTheme.typography.labelSmall)
                        }
                    }
                    else -> {
                        Button(
                            onClick = onInstall,
                            enabled = !isPreparing,
                            shape = RuntimeTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(containerColor = RuntimeTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                RuntimeIcon(name = RuntimeIconName.Shield, modifier = Modifier.size(14.dp))
                                Text("Review & install", style = RuntimeTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
