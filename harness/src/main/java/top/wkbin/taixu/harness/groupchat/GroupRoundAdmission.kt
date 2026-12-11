package top.wkbin.taixu.harness.groupchat

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.model.bot.BotRuntimeMode
import top.wkbin.taixu.core.model.bot.GroupAttachment
import top.wkbin.taixu.core.model.bot.GroupMessage
import top.wkbin.taixu.core.model.bot.GroupSenderType
import top.wkbin.taixu.harness.MentionExtractor

/** Only fully prepared input can become a recoverable round; serialize admission per group. */
internal class GroupRoundAdmission(
    private val groups: GroupChatRepository,
    private val rounds: GroupRoundCoordinator,
    private val prepare: suspend (List<GroupAttachment>) -> PreparedGroupAttachments,
    private val notify: suspend (String, String) -> Unit,
) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun send(groupId: String, text: String, files: List<GroupAttachment>) {
        locks.getOrPut(groupId) { Mutex() }.withLock {
            val group = groups.getGroup(groupId) ?: return@withLock
            val members = groups.getMembers(groupId)
            val mentions = MentionExtractor.parse(text, members.map { it.name })
            val responders = openingResponders(members, mentions, group.adminBotId, group.replyMode)
            val external = responders.filter { it.runtimeMode == BotRuntimeMode.EXTERNAL }
            val local = responders.filter { it.runtimeMode != BotRuntimeMode.EXTERNAL }
            val message = GroupMessage(
                UUID.randomUUID().toString(), groupId, "user_me", "Me", GroupSenderType.USER,
                text, System.currentTimeMillis(), attachments = files,
            )
            if (responders.isEmpty()) {
                groups.stageMessage(message, emptyList())
                notify(groupId, "⚠️ This group chat has no Bot members able to respond")
                return@withLock
            }
            // EXTERNAL 成员落可 claim 收件；本地成员仍走手机轮次，避免两边同时发言。
            groups.stageMessage(message, external.map { it.id })
            if (local.isEmpty()) return@withLock
            val prepared = try {
                if (files.isEmpty()) PreparedGroupAttachments()
                else prepare(files)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                notify(groupId, "Failed to read attachment: ${failure.message}")
                return@withLock
            }
            val trigger = buildString {
                if (text.isNotBlank()) appendLine(text)
                if (prepared.description.isNotBlank()) appendLine("[Attachments]\n${prepared.description}")
            }.ifBlank { "(The user sent attachments, please review and handle them)" }.trimEnd()
            val round = rounds.newRound(group, local, trigger, prepared.imageUrls) ?: return@withLock
            groups.insertRound(round)
            rounds.resetLateRounds(groupId)
            rounds.launchPrepared(round)
        }
    }
}
