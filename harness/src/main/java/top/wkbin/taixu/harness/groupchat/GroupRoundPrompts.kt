package top.wkbin.taixu.harness.groupchat

import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.BotRuntimeMode
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.core.model.bot.GroupRoundSlot
import top.wkbin.taixu.core.model.bot.GroupSlotStatus
import top.wkbin.taixu.harness.MentionExtractor

/**
 * Insert local mention targets into the phone round.
 * @return EXTERNAL members that were named but must not run on-device (caller stages claimable receipts).
 */
internal fun appendRoundMentions(
    slots: MutableList<GroupRoundSlot>,
    currentIndex: Int,
    text: String,
    members: List<Bot>,
    turns: Map<String, Int>,
    group: GroupChat,
    delegatedBotIds: Set<String> = emptySet(),
): List<Bot> {
    if (text.isBlank()) return emptyList()
    val mentionedNames = MentionExtractor.parse(text, members.map { it.name })
    if (mentionedNames.isEmpty()) return emptyList()
    val speakerId = slots.getOrNull(currentIndex)?.botId
    val mentioned = members.filter { member ->
        member.id != speakerId && mentionedNames.any { it.equals(member.name, ignoreCase = true) }
    }.let { targeted ->
        // 全体保留字只对管理员生效：普通成员 @所有人 不唤醒任何人，
        // 防止成员回复里的客套话互相唤起一大片；点名 @名字 的优先级高于全体。
        val speakerIsAdmin = speakerId != null && speakerId == group.adminBotId
        if (targeted.isEmpty() && speakerIsAdmin && MentionExtractor.containsAllKeyword(text)) {
            members.filter { it.id != speakerId }
        } else {
            targeted
        }
    }
    if (mentioned.isEmpty()) return emptyList()
    val external = mutableListOf<Bot>()
    var insertAt = currentIndex + 1
    for (member in mentioned) {
        // Only automatic Bot relays are suppressed; existing user-addressed slots stay intact.
        if (member.id in delegatedBotIds) continue
        if (member.runtimeMode == BotRuntimeMode.EXTERNAL) {
            external.add(member)
            continue
        }
        if ((turns[member.id] ?: 0) >= capFor(member, group)) continue
        val waiting = slots.withIndex().firstOrNull { (at, slot) ->
            at > currentIndex && slot.botId == member.id && slot.status == GroupSlotStatus.WAITING
        }
        val slot = if (waiting == null) {
            GroupRoundSlot(member.id, member.name, rootWorkId = slots.getOrNull(currentIndex)?.rootWorkId)
        } else {
            slots.removeAt(waiting.index)
        }
        slot.trigger = text
        slot.calledBy = speakerId
        slots.add(insertAt.coerceAtMost(slots.size), slot)
        insertAt += 1
    }
    return external
}

internal fun buildRoundTrigger(
    group: GroupChat,
    bot: Bot,
    slot: GroupRoundSlot,
    slots: List<GroupRoundSlot>,
    index: Int,
    roundTrigger: String,
): String = buildString {
    appendLine("[Group chat round · ${index + 1}/${slots.size}]")
    appendLine("Speaking order: ${formatSpeakingOrder(slots)}")
    appendLine(
        "You are ${bot.name}." +
            if (index == 0) "You speak first this round." else "$index members have already spoken.",
    )
    appendLine(
        if (index == slots.lastIndex) "You are the last one; the round ends after you speak."
        else "${slots.size - index - 1} more members will see your message after you.",
    )
    appendLine("Only respond to the latest message in the group; if you have nothing new to add, or the message isn't for you, reply only [PASS].")
    appendLine("Don't restate existing conclusions, and don't send thanks, confirmations or progress echoes. Use @name when someone else needs to take over; if multi-step execution is needed, just do it and give the result when done.")
    if (slot.botId == group.adminBotId) appendLine("You are this group's admin: you can @ other members to take over; the admin may speak at most 4 times per round.")
    appendLine()
    appendLine("[This trigger]")
    appendLine(slot.trigger ?: roundTrigger)
}

/** Keep the order line bounded when mentions keep inserting speakers into a long round. */
internal fun formatSpeakingOrder(
    slots: List<GroupRoundSlot>,
    maxEntries: Int = SPEAKING_ORDER_MAX,
): String {
    if (slots.size <= maxEntries) {
        return slots.joinToString(" → ") { it.name + statusSuffix(it.status) }
    }
    val preview = slots.take(maxEntries).joinToString(" → ") { it.name + statusSuffix(it.status) }
    return "$preview → … (${slots.size} total)"
}

internal fun capFor(bot: Bot, group: GroupChat): Int =
    if (bot.id == group.adminBotId) ADMIN_TURNS_EACH else MEMBER_TURNS_EACH

private fun statusSuffix(status: GroupSlotStatus): String = when (status) {
    GroupSlotStatus.SPEAKING -> " (you, now)"
    GroupSlotStatus.POSTED -> " (spoke)"
    GroupSlotStatus.PASSED -> " (skipped)"
    GroupSlotStatus.WORKING -> " (executing, will report when done)"
    GroupSlotStatus.FAILED -> " (failed)"
    GroupSlotStatus.LEFT -> " (left)"
    GroupSlotStatus.WAITING -> ""
}

private const val MEMBER_TURNS_EACH = 2
private const val ADMIN_TURNS_EACH = 4
private const val SPEAKING_ORDER_MAX = 12
