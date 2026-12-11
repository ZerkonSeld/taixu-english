package top.wkbin.taixu.core.database

import androidx.room.*
import top.wkbin.taixu.core.model.bot.BotTeamDefinition
import top.wkbin.taixu.core.model.bot.GroupGovernance

@Dao
interface GroupTemplateDao : GroupGovernanceDao, TeamDefinitionDao {
    @Query("SELECT * FROM group_chats WHERE id = :id LIMIT 1")
    suspend fun templateGroup(id: String): GroupChatEntity?
    @Upsert suspend fun publishTemplateGroup(group: GroupChatEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertTemplateMember(member: GroupMemberEntity)

    @Transaction suspend fun saveChatConfiguration(group: GroupChatEntity) {
        val current = templateGroup(group.id)
        if (current?.teamGroupId != null) publishTemplateGroup(group.copy(adminBotId = current.adminBotId, teamGroupId = current.teamGroupId, teamVersion = current.teamVersion))
        else {
            require(group.teamGroupId == null) { "Please create the group via the team group reference entry" }
            publishTemplateGroup(group)
        }
    }

    /** 群管理员移交：不允许留无管理员的群，也不允许移交给非成员。 */
    @Transaction suspend fun transferAdmin(groupId: String, newAdminBotId: String) {
        val current = requireNotNull(templateGroup(groupId)) { "Group chat does not exist" }
        require(current.teamGroupId == null) { "A team group's admin is defined by the team and cannot be transferred separately" }
        require(current.adminBotId != newAdminBotId) { "This member is already the group admin" }
        require(teamMembers(groupId).any { it.botId == newAdminBotId }) { "The new admin must be a member of this group" }
        publishTemplateGroup(current.copy(adminBotId = newAdminBotId))
    }

    @Transaction suspend fun createReferencedGroup(group: GroupChatEntity, teamId: String) {
        require(templateGroup(group.id) == null) { "Group chat already exists" }
        publishTemplateGroup(group.copy(teamGroupId = null, teamVersion = null))
        syncDefinitionToChat(group.id, teamId)
    }

    @Transaction
    suspend fun installTeamTemplate(group: GroupChatEntity, members: List<String>, supervisors: Map<String, String>,
        policy: GroupGovernance, createNew: Boolean) {
        val existing = templateGroup(group.id)
        require(if (createNew) existing == null else existing?.adminBotId == group.adminBotId) { "Group chat state has changed" }
        if (createNew) publishTemplateGroup(group)
        val oldMembers = teamMembers(group.id)
        members.forEachIndexed { index, id -> insertTemplateMember(GroupMemberEntity(group.id, id, oldMembers.size + index, System.currentTimeMillis())) }
        val previous = effectiveTeam(group.id)
        val definition = BotTeamDefinition(group.adminBotId, previous.supervisors + supervisors,
            GroupGovernance(governance(group.id).rules + policy.rules))
        val teamId = linkedTeamId(group.id) ?: java.util.UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        saveDefinition(BotMemberGroupEntity(teamId, definitionGroup(teamId)?.name ?: group.name, now,
            kotlinx.serialization.json.Json.encodeToString(definition), draftRevision = definitionGroup(teamId)?.draftRevision ?: 0), teamMembers(group.id).map {
                BotMemberGroupMemberEntity(teamId, it.botId, it.displayOrder, it.joinedAt)
            })
        publishDefinition(teamId, requireNotNull(definitionGroup(teamId)).draftRevision, emptySet())
        syncDefinitionToChat(group.id, teamId)
    }
}
