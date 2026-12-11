package top.wkbin.taixu.harness

import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import top.wkbin.taixu.core.database.AgentSkillRepository
import top.wkbin.taixu.harness.core.ToolBackend
import top.wkbin.taixu.harness.prompt.PromptRouter
import top.wkbin.taixu.harness.skill.SkillResourceReader

data class PromptAssetRequest(
    val tool: HarnessTool,       // LOAD_SKILL / LOAD_RULE
    val args: JsonObject,
)

/**
 * Agent 工具后端：按需加载提示资产（load_skill / load_rule）。
 *
 * 技能目录（元数据）常驻系统提示，命中后由模型主动拉取完整正文与子资源；
 * 规则块由 [PromptRouter] 按名加载。避免全部正文常驻撑爆上下文。
 */
class PromptAssetToolBackend(
    private val skillRepository: AgentSkillRepository? = null,
    private val promptRouter: PromptRouter? = null,
) : ToolBackend<PromptAssetRequest, Pair<Boolean, String>> {

    override suspend fun execute(request: PromptAssetRequest): Pair<Boolean, String> = when (request.tool) {
        HarnessTool.LOAD_SKILL -> loadSkill(request.args)
        HarnessTool.LOAD_RULE -> loadRule(request.args)
        else -> throw IllegalArgumentException("Unsupported tool: ${request.tool}")
    }

    private suspend fun loadSkill(args: JsonObject): Pair<Boolean, String> {
        // 按需技能加载：目录（元数据）常驻系统提示，命中后由模型主动拉取
        // 完整指导规则，避免全部正文常驻撑爆上下文。
        val query = JsonArgs.requireString(args, "name").trim().trimStart('/')
        val skills = skillRepository?.activeSkills?.first().orEmpty()
        if (skills.isEmpty()) {
            return false to "No Skills are currently enabled. Ask the user to enable Skills in \"Settings → Agents\" and retry."
        }
        val queryLower = query.lowercase()
        // 精确匹配（name / id / 去斜杠 triggerCommand）：大小写无关。
        val exact = skills.filter { skill ->
            val candidates = setOf(
                skill.name.lowercase(),
                skill.id.lowercase(),
                skill.triggerCommand?.removePrefix("/")?.lowercase().orEmpty(),
            )
            queryLower in candidates
        }
        // 模糊匹配仅作兜底，且必须唯一命中——若命中多条还静默取第一条，
        // 会出现「load_skill("Git") 却加载了 Git 敏捷工作流」这类选错技能的问题。
        val fuzzy = if (exact.isEmpty()) {
            skills.filter { skill ->
                skill.name.lowercase().contains(queryLower) ||
                    (skill.triggerCommand?.removePrefix("/")?.lowercase()?.contains(queryLower) == true)
            }
        } else {
            emptyList()
        }
        val pool = if (exact.isNotEmpty()) exact else fuzzy
        return when {
            pool.isEmpty() -> false to "No matching Skill found: $query. Available Skills:" +
                skills.joinToString(", ") { it.name }
            pool.size > 1 -> false to "Skill name $query matches multiple Skills:" +
                pool.joinToString(", ") { it.name } + ". Please retry with the full Skill name or id."
            else -> {
                val matched = pool.first()
                val subPath = JsonArgs.optionalString(args, "path")?.trim()
                if (subPath.isNullOrEmpty()) {
                    true to "[Skill loaded: ${matched.name}] (category=${matched.category})\n" +
                        SkillResourceReader.stripFrontmatter(matched.systemPrompt).trim()
                } else {
                    val resourceDir = matched.resourcePath?.takeIf { it.isNotBlank() }
                    if (resourceDir == null) {
                        false to "Skill \"${matched.name}\" has no readable resource directory (resourcePath is empty); cannot read $subPath." +
                            "Re-import this Skill as a directory containing SKILL.md before reading sub-resources."
                    } else {
                        val content = SkillResourceReader.readSubResource(File(resourceDir), subPath)
                        if (content == null) {
                            false to "Skill resource does not exist or path is out of bounds: $subPath." +
                                "The path must be relative to the Skill directory (e.g. references/foo.md / scripts/bar.sh)."
                        } else {
                            true to "[Skill resource: ${matched.name}/$subPath]\n$content"
                        }
                    }
                }
            }
        }
    }

    private fun loadRule(args: JsonObject): Pair<Boolean, String> {
        val rule = JsonArgs.requireString(args, "rule")
        val content = promptRouter?.loadRule(rule)
        return if (content != null) {
            true to "[Rule block: $rule]\n$content"
        } else {
            // 名单从 PromptRouter 动态生成：硬编码清单会随规则块增删漂移（曾漏 image-delivery/browser-reverse）。
            val available = promptRouter?.availableRuleNames()
                ?: "workflow / code-navigation / security / memory / environment-proot / tools"
            false to "Unknown rule block: $rule. Available: $available"
        }
    }
}