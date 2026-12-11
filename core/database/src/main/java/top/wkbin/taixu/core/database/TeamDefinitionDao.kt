package top.wkbin.taixu.core.database

import androidx.room.*
import kotlinx.serialization.json.Json
import top.wkbin.taixu.core.model.bot.BotTeamDefinition

/** Draft authoring, immutable publication and explicit room upgrades. */
@Dao
interface TeamDefinitionDao : TeamVersionDao {
    @Transaction suspend fun installIndependentDefinition(group: BotMemberGroupEntity, members: List<BotMemberGroupMemberEntity>) {
        require(definitionGroup(group.id) == null) { "Team group already exists" }
        saveDefinition(group, members)
        publishDefinition(group.id, requireNotNull(definitionGroup(group.id)).draftRevision, emptySet())
    }
    @Query("SELECT * FROM bot_member_groups WHERE id = :id")
    suspend fun definitionGroup(id: String): BotMemberGroupEntity?
    @Query("SELECT * FROM bot_member_group_members WHERE memberGroupId = :id ORDER BY displayOrder")
    suspend fun definitionMembers(id: String): List<BotMemberGroupMemberEntity>
    @Query("SELECT id FROM group_chats WHERE teamGroupId = :id")
    suspend fun linkedChats(id: String): List<String>
    @Upsert suspend fun writeDefinitionGroup(group: BotMemberGroupEntity)
    @Query("DELETE FROM bot_member_group_members WHERE memberGroupId = :id")
    suspend fun clearDefinitionMembers(id: String)
    @Insert suspend fun insertDefinitionMember(member: BotMemberGroupMemberEntity)
    @Upsert suspend fun syncChatMember(member: GroupMemberEntity)
    @Query("DELETE FROM group_members WHERE groupId = :groupId AND botId = :botId")
    suspend fun deleteLinkedMember(groupId: String, botId: String)
    @Query("UPDATE group_chats SET adminBotId = :admin, teamGroupId = :teamId, teamVersion = :version WHERE id = :groupId")
    suspend fun setChatTeam(groupId: String, teamId: String, admin: String, version: Int)
    @Query("UPDATE group_deliveries SET status = 'cancelled' WHERE groupId = :groupId AND botId = :botId AND status IN ('pending','submitting','admitted')")
    suspend fun closeRemovedMemberDeliveries(groupId: String, botId: String)

    @Transaction suspend fun saveDefinition(group: BotMemberGroupEntity, members: List<BotMemberGroupMemberEntity>) {
        require(group.name.isNotBlank() && members.map { it.botId }.distinct().size == members.size)
        val definition = group.definitionJson?.let { Json.decodeFromString<BotTeamDefinition>(it) }
        definition?.validate(members.map { it.botId })
        require(definition != null || linkedChats(group.id).isEmpty()) { "A team group referenced by group chats must keep its organization definition" }
        val current = definitionGroup(group.id)
        require(current == null || current.draftRevision == group.draftRevision) { "The team draft has been modified; reopen it before editing" }
        writeDefinitionGroup(group.copy(publishedVersion = current?.publishedVersion ?: 0, draftRevision = (current?.draftRevision ?: 0) + 1))
        clearDefinitionMembers(group.id)
        members.forEach { insertDefinitionMember(it.copy(memberGroupId = group.id)) }
    }

    @Transaction suspend fun publishDefinition(teamId: String, expectedRevision: Int, upgradeGroups: Set<String>): Int {
        val group = requireNotNull(definitionGroup(teamId)) { "Team group does not exist" }
        require(group.draftRevision == expectedRevision) { "The team draft has changed; refresh the publish preview" }
        require(upgradeGroups.all { it in linkedChats(teamId) }) { "Group chat references have changed; refresh the publish preview" }
        val definition = Json.decodeFromString<BotTeamDefinition>(requireNotNull(group.definitionJson) { "Please save the complete team draft first" })
        val members = definitionMembers(teamId).map { it.botId }
        definition.validate(members)
        val latest = teamVersion(teamId, group.publishedVersion)?.model()
        if (latest != null && latest.name == group.name && latest.memberIds == members && latest.definition == definition) {
            upgradeGroups.forEach { syncVersionToChat(it, teamId, latest.version) }
            return latest.version
        }
        val next = group.publishedVersion + 1
        insertTeamVersion(TeamVersionEntity(teamId, next, group.name, Json.encodeToString(members),
            Json.encodeToString(definition), System.currentTimeMillis()))
        setPublishedVersion(teamId, next)
        upgradeGroups.forEach { syncVersionToChat(it, teamId, next) }
        return next
    }

    @Transaction suspend fun upgradeTeamGroups(teamId: String, version: Int, groups: Set<String>) {
        requireNotNull(teamVersion(teamId, version)) { "Published version does not exist" }
        require(groups.all { linkedTeamId(it) == teamId }) { "Group chat references have changed, please refresh" }
        groups.forEach { syncVersionToChat(it, teamId, version) }
    }

    @Transaction suspend fun syncDefinitionToChat(groupId: String, teamId: String) {
        val group = requireNotNull(definitionGroup(teamId)) { "Team group does not exist" }
        require(group.publishedVersion > 0) { "Please publish a version in the team group first" }
        syncVersionToChat(groupId, teamId, group.publishedVersion)
    }

    @Transaction suspend fun syncVersionToChat(groupId: String, teamId: String, version: Int) {
        requireNotNull(teamAdmin(groupId)) { "Group chat does not exist" }
        val snapshot = requireNotNull(teamVersion(teamId, version)) { "Team published version does not exist" }.model()
        if (linkedTeamId(groupId) == teamId && linkedVersion(groupId) == version) return
        require(unfinishedTeamTasks(groupId) == 0 && pendingTeamWork(groupId) == 0) {
            "The group chat has unfinished Tasks or pending messages; complete, verify or cancel them before upgrading the team version"
        }
        snapshot.definition.validate(snapshot.memberIds)
        val ids = snapshot.memberIds.toSet()
        teamMembers(groupId).filter { it.botId !in ids }.forEach {
            closeRemovedMemberDeliveries(groupId, it.botId)
            deleteLinkedMember(groupId, it.botId)
        }
        setChatTeam(groupId, teamId, snapshot.definition.adminBotId, version)
        snapshot.memberIds.forEachIndexed { index, id -> syncChatMember(GroupMemberEntity(groupId, id, index, snapshot.publishedAt)) }
    }
}
