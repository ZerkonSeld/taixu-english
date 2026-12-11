package top.wkbin.taixu.harness.skill

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.AgentSkillRepository
import top.wkbin.taixu.core.database.HarnessSessionRepository
import top.wkbin.taixu.core.datastore.AgentPreferences
import top.wkbin.taixu.core.model.AgentSkill
import top.wkbin.taixu.harness.ModelConfig
import top.wkbin.taixu.harness.ToolCallMode
import top.wkbin.taixu.harness.ApiMessage
import top.wkbin.taixu.harness.AssistantText
import top.wkbin.taixu.harness.HarnessMessage
import top.wkbin.taixu.harness.ProviderClient
import top.wkbin.taixu.harness.effects.safeTake
import top.wkbin.taixu.harness.SkillSuggestion
import top.wkbin.taixu.harness.ToolCall
import top.wkbin.taixu.harness.ToolResult
import top.wkbin.taixu.harness.UserMessage
import top.wkbin.taixu.harness.projection.SessionMessageProjector
import java.util.UUID
import kotlinx.coroutines.CancellationException
/**
 * 技能进化顾问（交互形态借鉴千问/QwenWork 的「对话结束后建议沉淀或修复技能」）。
 *
 * 一轮有效工作（RunResult.Completed 且包含足够工具调用）结束后，用当前会话模型
 * 对刚结束的对话做一次轻量分析：
 * - 工作流可复用且现有技能覆盖不了 → 建议「创建新技能」；
 * - 会话暴露了某个既有技能指导规则的缺陷 → 建议「更新该技能」；
 * - 普通问答 / 一次性任务 → 不打扰（action=none）。
 *
 * 产出以 [SkillSuggestion] 消息进入会话转写，UI 展示可操作卡片；
 * 分析失败、开关关闭、冷却期内一律静默跳过，绝不影响主对话。
 */
class SkillEvolutionAdvisor(
    private val providerClient: ProviderClient,
    private val skillRepository: AgentSkillRepository,
    private val settingsDataStore: AgentPreferences,
    private val sessionDao: HarnessSessionRepository,
    private val projector: SessionMessageProjector,
    private val logger: AppLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val lastSuggestionAt = HashMap<String, Long>()

    /** 只在成功 run 结束后由 HarnessLoop 调用；内部全量容错，绝不向调用方抛异常。 */
    fun maybeSuggest(sessId: String) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                analyzeAndEmit(sessId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (t: Throwable) {
                logger.w("SkillEvolution: analyze failed for $sessId", t)
            }
        }
        if (jobs.putIfAbsent(sessId, job) != null) { job.cancel(); return }
        job.invokeOnCompletion { jobs.remove(sessId, job) }
        job.start()
    }

    suspend fun cancelForSession(sessId: String) { jobs[sessId]?.cancelAndJoin() }

    private suspend fun analyzeAndEmit(sessId: String) {
        if (!settingsDataStore.skillEvolutionSuggestions.first()) return

        // 必须先取快照再判门槛：早退路径不应占用冷却窗口（否则一次空跑会让真正有价值的
        // 下一轮在 30 分钟内被静默吞掉）。
        val messages = projector.messagesFlow(sessId).value
        val digest = buildConversationDigest(messages) ?: return

        // 工具调用门槛：仅当本轮有足够多的工具调用（= 确实做了步骤化工作）才值得花一次
        // LLM 调用做分析。此前 MIN_TOOL_CALLS 是死常量（定义了从不使用），导致寒暄式的
        // 单轮对话也会触发分析，既烧 token 又产出噪声建议。
        if (countRecentToolCalls(messages) < MIN_TOOL_CALLS) return

        val now = System.currentTimeMillis()
        synchronized(lastSuggestionAt) {
            val last = lastSuggestionAt[sessId] ?: 0L
            if (now - last < COOLDOWN_MS) return
            lastSuggestionAt[sessId] = now
            lastSuggestionAt.pruneIfStale(now)
        }

        val skills = skillRepository.allSkills.first()
        val model = resolveModel(sessId) ?: return

        val analysisModel = model.copy(
            pureChatMode = true,
            toolCallMode = ToolCallMode.DISABLED,
            // 建议是一次性短输出：不透传主对话可能配置的极小 maxTokens
            maxTokens = minOf(model.maxTokens ?: DEFAULT_MAX_TOKENS, DEFAULT_MAX_TOKENS),
        )
        val result = providerClient.chat(
            analysisModel,
            listOf(
                ApiMessage(role = "system", content = ADVISOR_SYSTEM_PROMPT),
                ApiMessage(role = "user", content = buildAdvisorUserPrompt(digest, skills)),
            ),
            sessionKey = sessId,
        )
        val proposal = parseAdvisorResponse(result.content.orEmpty()) ?: return
        val normalized = normalizeProposal(proposal, skills) ?: return
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (sessionDao.findById(sessId) == null) return
        projector.append(sessId, normalized.toMessage(UUID.randomUUID().toString(), System.currentTimeMillis()))
    }

    private suspend fun resolveModel(sessId: String): ModelConfig? =
        runCatching {
            val binding = sessionDao.findById(sessId)
            providerClient.resolveConfigured(binding?.modelId, binding?.modelVariant)
        }.getOrNull()

    private fun SkillSuggestionDbo.toMessage(id: String, createdAt: Long) = SkillSuggestion(
        id = id,
        createdAt = createdAt,
        action = action,
        skillName = name,
        description = description,
        systemPrompt = systemPrompt,
        triggerCommand = trigger?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("/")) it else "/$it" },
        targetSkillId = target_skill_id?.takeIf { action == "update" },
        reason = reason,
    )

    companion object {
        private const val COOLDOWN_MS = 30L * 60L * 1000L
        private const val MIN_TOOL_CALLS = 3
        private const val DEFAULT_MAX_TOKENS = 2000
        private const val MAX_DIGEST_CHARS = 9000

        /** 统计最近一轮（自最后一条用户消息起）的工具调用次数，用于技能进化门槛判定。 */
        internal fun countRecentToolCalls(messages: List<HarnessMessage>): Int {
            val lastUserIndex = messages.indexOfLast { it is UserMessage }
            if (lastUserIndex < 0) return 0
            return messages.drop(lastUserIndex).count { it is ToolCall }
        }

        /**
         * 清理冷却表的过期条目：lastSuggestionAt 以 sessId 为键且只在单例内增长，
         * 长跑设备上会话数无上限，不清理会缓慢泄漏内存。冷却窗口外的键可直接移除。
         */
        private fun HashMap<String, Long>.pruneIfStale(now: Long) {
            val iterator = entries.iterator()
            while (iterator.hasNext()) {
                if (now - iterator.next().value >= COOLDOWN_MS) iterator.remove()
            }
        }

        internal fun buildConversationDigest(messages: List<HarnessMessage>): String? {            val lastUserIndex = messages.indexOfLast { it is UserMessage }
            if (lastUserIndex < 0) return null
            val sb = StringBuilder()
            messages.drop(lastUserIndex).forEach { msg ->
                when (msg) {
                    is UserMessage -> sb.append("[User request]\n").append(msg.text.safeTake(2000)).append('\n')
                    is ToolCall -> sb.append("[Tool call] ")
                        .append(msg.tool.name)
                        .append(' ')
                        .append(msg.args.toString().safeTake(200))
                        .append('\n')
                    is ToolResult -> sb.append("[Tool result] success=")
                        .append(msg.success)
                        .append(" Output excerpt: ")
                        .append(msg.output.safeTake(300).replace('\n', ' '))
                        .append('\n')
                    is AssistantText -> sb.append("[Assistant conclusion]\n").append(msg.text.safeTake(1500)).append('\n')
                    else -> {}
                }
            }
            return sb.toString().takeIf { it.isNotBlank() }?.safeTake(MAX_DIGEST_CHARS)
        }

        internal fun buildAdvisorUserPrompt(digest: String, skills: List<AgentSkill>): String = buildString {
            append("## Session content just ended\n")
            append(digest)
            append("\n\n## Currently enabled Skills\n")
            if (skills.isEmpty()) {
                append("(none)\n")
            } else {
                skills.forEach { skill ->
                    append("- ").append(skill.name).append(" (id=").append(skill.id).append("): ")
                        .append(skill.description.safeTake(80)).append('\n')
                }
            }
            append("\nOutput only one JSON object, following the rules in the system prompt.")
        }

        internal val ADVISOR_SYSTEM_PROMPT = """
            You are the Skill evolution advisor for an AI Agent system. The user has just finished an agent Session. Decide whether this work is worth capturing as a reusable Skill (create), fixing the guidance of an existing Skill (update), or producing no suggestion (none).

            Criteria:
            - create: the Session contains a clear, step-by-step workflow that is reusable in the future (multiple Tool calls with a clear process), and the existing Skill list does not cover this domain;
            - update: the Session actually executed an existing Skill (or its domain) and exposed flaws in that Skill's instructions (missing steps, wrong parameters, mismatched output format); in that case give the complete revised system_prompt and fill in target_skill_id;
            - none: one-off tasks, simple Q&A, nothing worth capturing (this is the default answer; better none than a poor one).

            Output requirements: output only one JSON object, with no explanation or code fences:
            {"action":"none|create|update","name":"Skill name (≤20 chars)","description":"One-sentence use case (≤80 chars)","trigger":"Trigger command (optional, ≤20 chars, lowercase letters, digits and hyphens only)","system_prompt":"Complete Skill guidance (second person, covering goal/execution steps/specific Tools used/output format/constraints; 300-800 words for create)","target_skill_id":"Only for update","reason":"One-sentence rationale for this suggestion"}
        """.trimIndent()

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** 宽容解析：剥代码围栏、截取首个 JSON 对象；失败返回 null（静默跳过）。 */
        internal fun parseAdvisorResponse(text: String): SkillSuggestionDbo? {
            var cleaned = text.trim()
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.removePrefix("```json").removePrefix("```")
                cleaned = cleaned.removeSuffix("```").trim()
            }
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return runCatching {
                json.decodeFromString<SkillSuggestionDbo>(cleaned.substring(start, end + 1))
            }.getOrNull()?.let { proposal ->
                // 内容上限护栏：异常模型输出不至于撑爆转写与上下文
                proposal.copy(
                    name = proposal.name.safeTake(20),
                    description = proposal.description.safeTake(80),
                    trigger = proposal.trigger?.safeTake(20),
                    system_prompt = proposal.systemPrompt.safeTake(8000),
                    reason = proposal.reason.safeTake(200),
                )
            }
        }

        /**
         * 依据现有技能归一化提案：update 目标必须真实存在且非内置（内置技能由
         * 代码定义，upsert 覆盖会在下次 seed 时被抹平）；目标失效时降级为 create，
         * 与既有技能同名的 create 视为重复并放弃（返回 null）。
         */
        internal fun normalizeProposal(
            proposal: SkillSuggestionDbo,
            skills: List<AgentSkill>,
        ): SkillSuggestionDbo? {
            if (proposal.systemPrompt.isBlank() || proposal.name.isBlank()) return null
            return when (proposal.action) {
                "update" -> {
                    val target = skills.firstOrNull { it.id == proposal.target_skill_id }
                    when {
                        target == null -> {
                            val byName = skills.firstOrNull { it.name.equals(proposal.name, ignoreCase = true) }
                            if (byName != null && !byName.isBuiltin) {
                                proposal.copy(target_skill_id = byName.id)
                            } else {
                                proposal.copy(action = "create", target_skill_id = null)
                            }
                        }
                        target.isBuiltin -> proposal.copy(action = "create", target_skill_id = null, name = "${proposal.name}-evolved")
                        else -> proposal
                    }
                }
                "create" -> {
                    val duplicated = skills.any { it.name.equals(proposal.name, ignoreCase = true) }
                    if (duplicated) null else proposal
                }
                else -> null
            }
        }
    }
}

/** 顾问 JSON 输出的中间表示（字段名与提示词中的 JSON key 一致）。 */
@Serializable
internal data class SkillSuggestionDbo(
    val action: String = "none",
    val name: String = "",
    val description: String = "",
    val trigger: String? = null,
    val system_prompt: String = "",
    val target_skill_id: String? = null,
    val reason: String = "",
) {
    val systemPrompt: String get() = system_prompt
}
