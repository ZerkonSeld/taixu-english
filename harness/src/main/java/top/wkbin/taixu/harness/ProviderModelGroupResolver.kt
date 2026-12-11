package top.wkbin.taixu.harness

import top.wkbin.taixu.core.database.AiModelEntity
import top.wkbin.taixu.core.database.AiModelRepository
import top.wkbin.taixu.core.database.repository.ModelGroupRepository
import top.wkbin.taixu.core.model.ModelGroup
import top.wkbin.taixu.core.model.ModelGroupIds
import top.wkbin.taixu.harness.routing.ModelFailoverTracker

/**
 * 模型组候选链解析辅助：把 [ModelGroup] 展开为经健康冷却排序的 [ModelConfig] 链（首项附带 `fallbackCandidates`）。
 */
internal suspend fun resolveModelGroupConfig(
    group: ModelGroup,
    modelDao: AiModelRepository,
    failoverTracker: ModelFailoverTracker,
    buildMemberConfig: suspend (AiModelEntity, String?) -> ModelConfig,
): ModelConfig {
    val enabledMembers = group.members.filter { it.enabled }
    check(enabledMembers.isNotEmpty()) {
        "Model group \"${group.name}\" has no enabled members; add and enable models in \"Settings → Model profiles → Failover groups\""
    }
    val resolvedCandidates = buildList {
        for (member in enabledMembers) {
            val profile = modelDao.findById(member.modelId) ?: continue
            val canonicalVariant = member.modelVariant?.trim()?.takeIf(String::isNotEmpty)?.let { variant ->
                profile.model.split(',').map(String::trim).firstOrNull { it.equals(variant, ignoreCase = true) } ?: variant
            }
            val config = buildMemberConfig(profile, canonicalVariant)
            add(
                config.copy(
                    routeCandidateKey = "${profile.id}::${config.model}",
                    modelGroupId = group.id,
                    modelGroupName = group.name,
                    fallbackPolicy = group.fallbackPolicy,
                ),
            )
        }
    }.distinctBy { it.routeCandidateKey }

    check(resolvedCandidates.isNotEmpty()) {
        "All Model profiles linked to model group \"${group.name}\" have been deleted; please edit the model group again"
    }
    val ordered = failoverTracker.orderCandidates(resolvedCandidates)
    val primary = ordered.first()
    return primary.copy(
        fallbackCandidates = ordered.drop(1).map { it.copy(fallbackCandidates = emptyList()) },
    )
}

internal suspend fun findRequestedGroup(
    groupRepository: ModelGroupRepository?,
    selection: String,
): ModelGroup? {
    val repo = groupRepository ?: return null
    val explicitGroupId = ModelGroupIds.decode(selection)
    if (explicitGroupId != null) {
        return repo.findGroup(explicitGroupId)
            ?: throw IllegalArgumentException("The bound model group \"$explicitGroupId\" no longer exists; please select a Model again")
    }
    val trimmed = selection.trim()
    return repo.listGroups().firstOrNull {
        it.id.equals(trimmed, ignoreCase = true) || it.name.equals(trimmed, ignoreCase = true)
    }
}
