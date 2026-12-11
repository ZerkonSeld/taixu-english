package top.wkbin.taixu.harness.skill

import top.wkbin.taixu.harness.effects.safeTake
import top.wkbin.taixu.runtime.gui.GuiTaskJournalStore

/**
 * 衔接 [PhoneAgentPilot] 与 [PhoneSkillStore] 的协调器：
 * - 任务前检索匹配的可确定性回放脚本（[findReplayableSkill]）与提示索引；
 * - 持有 [scriptReplay] 与文件持久化 [defaultTaskJournal]；
 * - 任务无人工接管/取消且至少 3 步成功完成时，自动起草 5 节技能草稿并将完整轨迹编译为确定性脚本；
 * - 任务结束时按实际结果回写匹配技能的 `OK` / `MISS` / `VOID` 状态。
 */
class PhoneSkillCoordinator(
    private val store: PhoneSkillStore,
    private val versionResolver: PhoneAppVersionResolver? = null,
) {
    private fun activeVersionResolver(): PhoneAppVersionResolver? =
        versionResolver ?: PhoneAppVersionResolverRegistry.defaultResolver

    val scriptReplay: PhoneSkillScriptReplay = PhoneSkillScriptReplay(store, versionResolver)

    data class ReplayMatch(
        val skill: PhoneSkillRecord,
        val script: PhoneSkillScript,
        val params: Map<String, String>,
        val matchedBy: String,
    )

    internal val defaultTaskJournal: GuiTaskJournalStore by lazy {
        GuiTaskJournalStore(store.journalFile())
    }

    fun findPromptHints(goal: String, packageName: String): Pair<List<PhoneSkillRecord>, String?> {
        val matched = store.matchForTask(goal, packageName, limit = MAX_HINT_SKILLS)
        if (matched.isEmpty()) return emptyList<PhoneSkillRecord>() to null
        val text = buildString {
            appendLine("[Index of existing phone Skills for reference]")
            matched.forEachIndexed { idx, skill ->
                val badge = if (skill.state == PhoneSkillState.TRIAL) "[Trial]" else "[Frequent]"
                appendLine("${idx + 1}. $badge ${skill.displayName} (${skill.name}): ${skill.description}")
            }
        }.trimEnd()
        return matched to text
    }

    /**
     * 查找可直接按确定性脚本回放的已启用技能，并从 [goal] 与 [params] 自动提取并校验脚本参数。
     */
    fun findReplayableMatch(
        goal: String,
        packageName: String,
        params: Map<String, String> = emptyMap(),
    ): ReplayMatch? {
        val pkg = packageName.trim().lowercase()
        val candidates = store.matchForTask(goal, packageName, limit = MAX_HINT_SKILLS)
        for (skill in candidates) {
            if (pkg.isNotBlank() && skill.apps.isNotEmpty() && skill.apps.none { it.equals(pkg, ignoreCase = true) }) {
                continue
            }
            val script = store.readScript(skill.name) ?: continue
            val extraction = PhoneSkillParamExtractor.extract(skill, script, goal, params) ?: continue
            return ReplayMatch(
                skill = skill,
                script = script,
                params = extraction.params,
                matchedBy = extraction.matchedBy,
            )
        }
        return null
    }

    /**
     * 兼容旧签名的回放匹配方法。
     */
    fun findReplayableSkill(
        goal: String,
        packageName: String,
        params: Map<String, String> = emptyMap(),
    ): Pair<PhoneSkillRecord, PhoneSkillScript>? =
        findReplayableMatch(goal, packageName, params)?.let { it.skill to it.script }

    fun onTaskFinished(
        session: String,
        goal: String,
        packageName: String,
        notes: List<String>,
        success: Boolean,
        cleanRun: Boolean,
        matchedSkills: List<PhoneSkillRecord>,
        modelOrNetworkFailure: Boolean = false,
    ): PhoneSkillRecord? = onTaskFinishedWithTrace(
        session = session,
        goal = goal,
        packageName = packageName,
        notes = notes,
        success = success,
        cleanRun = cleanRun,
        matchedSkills = matchedSkills,
        modelOrNetworkFailure = modelOrNetworkFailure,
        recordedSteps = emptyList(),
    )

    internal fun onTaskFinishedWithTrace(
        session: String,
        goal: String,
        packageName: String,
        notes: List<String>,
        success: Boolean,
        cleanRun: Boolean,
        matchedSkills: List<PhoneSkillRecord>,
        modelOrNetworkFailure: Boolean = false,
        recordedSteps: List<PhoneSkillScriptCompiler.RecordedSkillStep> = emptyList(),
    ): PhoneSkillRecord? {
        val outcome = when {
            modelOrNetworkFailure -> PhoneSkillOutcome.VOID
            success -> PhoneSkillOutcome.OK
            else -> PhoneSkillOutcome.MISS
        }
        matchedSkills.forEach { store.recordOutcome(it.name, outcome) }
        if (!success || !cleanRun || notes.size < MIN_LEARNABLE_STEPS) return null

        val slug = buildSlug(packageName, goal)
        val apps = packageName.trim().takeIf { it.contains('.') }?.let { listOf(it) } ?: emptyList()
        val body = buildString {
            appendLine("## 入口")
            appendLine(if (apps.isNotEmpty()) "Open the target app ${apps.first()} and confirm it is in its initial or home state." else "Enter the flow from the home screen or the target app's home page.")
            appendLine("## 步骤")
            notes.take(10).forEach { stepLine -> appendLine("- $stepLine") }
            appendLine("## 容易出错的地方")
            appendLine("- If the page has not fully loaded, wait for the screen to settle before tapping.")
            appendLine("## 怎样算办成")
            appendLine("The goal \"$goal\" shows clear completion feedback on screen.")
            appendLine("## 什么时候停下交给你")
            appendLine("Hand back to the human immediately when encountering credential input, payment confirmation or high-risk system authorization dialogs.")
        }
        val record = PhoneSkillRecord(
            name = slug,
            displayName = goal.trim().safeTake(24).ifEmpty { "Phone operation Skill" },
            description = "Phone steps to complete \"${goal.trim().safeTake(48)}\"",
            whenToUse = goal.trim().safeTake(80),
            apps = apps,
            state = PhoneSkillState.DRAFT,
            learnedFrom = session,
        )
        val saved = store.saveDraft(record, body).getOrNull() ?: return null
        if (recordedSteps.isNotEmpty()) {
            when (val compiled = PhoneSkillScriptCompiler.compile(recordedSteps, cleanRun = cleanRun, appPackages = apps)) {
                is PhoneSkillScriptCompiler.CompileResult.Ready -> {
                    val resolver = activeVersionResolver()
                    val enriched = compiled.script.copy(
                        apps = compiled.script.apps.map { fp ->
                            fp.copy(versionCode = fp.versionCode ?: resolver?.resolveVersionCode(fp.packageName))
                        },
                    )
                    store.saveScript(saved.name, enriched)
                }
                is PhoneSkillScriptCompiler.CompileResult.Rejected -> Unit
            }
        }
        return saved
    }

    private fun buildSlug(packageName: String, goal: String): String {
        val appPart = packageName.substringAfterLast('.').lowercase().replace(Regex("[^a-z0-9]+"), "-")
            .trim('-').take(16).ifEmpty { "task" }
        val hash = Integer.toHexString((packageName + ":" + goal).hashCode()).lowercase()
        return "phone-$appPart-$hash".take(58)
    }

    companion object {
        private const val MAX_HINT_SKILLS = 8
        private const val MIN_LEARNABLE_STEPS = 3
    }
}
