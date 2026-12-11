package top.wkbin.taixu.harness.bot

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonPrimitive
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.harness.HarnessTool
import top.wkbin.taixu.harness.ToolCall

/**
 * 隐私 Bot（Private Bot）隔离策略与工作区路径归一化。
 *
 * 借鉴 DS-Bot 隐私边界：
 * - 隐私 Bot 拥有独立工作目录（默认 `/workspace/private-<id前8位>`），其他 Bot 不可读写该目录、不可读其记忆或向其发消息；
 * - 隐私 Bot 不能设为主控 Bot，也不能加入任何群聊；
 * - 隐私 Bot 仅允许在自身工作目录内执行文件写入工具。
 */
object BotPrivacyPolicy {
    const val PRIVATE_DIR_PREFIX = "/workspace/private-"

    fun defaultPrivateWorkspace(botId: String): String = "$PRIVATE_DIR_PREFIX${botId.take(8).lowercase()}"

    fun normalizeWorkspace(raw: String?, botId: String, isPrivate: Boolean): String? {
        val trimmed = raw?.trim()?.replace('\\', '/')?.trimEnd('/').orEmpty()
        if (trimmed.isEmpty()) {
            return if (isPrivate) defaultPrivateWorkspace(botId) else null
        }
        val segments = trimmed.split('/').filter { it.isNotEmpty() }
        require(segments.none { it == "." || it == ".." }) { "Workspace path may not contain . or .." }
        val normalized = if (trimmed.startsWith("/workspace/")) {
            "/" + segments.joinToString("/")
        } else if (!trimmed.startsWith("/")) {
            "/workspace/" + segments.joinToString("/")
        } else {
            throw IllegalArgumentException("Bot working directory must be under /workspace")
        }
        require(normalized != "/workspace") { "Specify a concrete subdirectory under /workspace, or leave empty to use the default Workspace" }
        if (isPrivate) {
            val expectedPrefix = defaultPrivateWorkspace(botId)
            if (normalized != expectedPrefix && !normalized.startsWith("$expectedPrefix/")) {
                // 允许用户显式指定独立子目录，但不能借用其他隐私 Bot 的默认前缀
                if (normalized.startsWith(PRIVATE_DIR_PREFIX)) {
                    throw IllegalArgumentException("Private directory prefix conflict; leave empty to auto-assign a dedicated private directory")
                }
            }
        }
        return normalized
    }

    fun validateConstraints(isPrivate: Boolean, isMainBot: Boolean, hasGroupMembership: Boolean) {
        if (!isPrivate) return
        require(!isMainBot) { "A private Bot cannot serve as the main Bot" }
        require(!hasGroupMembership) { "A private Bot cannot join group chats; remove it from all group chats before enabling privacy isolation" }
    }

    suspend fun checkToolAccess(sessionId: String, call: ToolCall, bots: PersonaBotRepository, workspace: String = ""): String? {
        val pathArg = extractTargetPath(call) ?: return null
        val allBots = bots.listBots()
        val caller = bots.getBotBySessionId(sessionId)
        val base = workspace.ifBlank { caller?.workspacePath.orEmpty().ifBlank {
            if (caller?.isPrivate == true) defaultPrivateWorkspace(caller.id) else "/workspace"
        } }
        val normalized = normalizeToolPath(pathArg, base) ?: return "Privacy isolation: file path contains an invalid directory segment"

        val privateOwners = allBots.filter { it.isPrivate }.mapNotNull { bot ->
            val folder = bot.workspacePath?.takeIf { it.isNotBlank() } ?: defaultPrivateWorkspace(bot.id)
            if (normalized == folder || normalized.startsWith("$folder/")) bot else null
        }
        val foreignOwner = privateOwners.firstOrNull { it.id != caller?.id }
        if (foreignOwner != null) {
            return "Privacy isolation: access to the dedicated working directory of private Bot \"${foreignOwner.name}\" is forbidden"
        }

        if (caller?.isPrivate == true && call.tool in WRITE_FILE_TOOLS) {
            val ownFolder = caller.workspacePath?.takeIf { it.isNotBlank() } ?: defaultPrivateWorkspace(caller.id)
            if (normalized != ownFolder && !normalized.startsWith("$ownFolder/")) {
                return "Privacy isolation: a private Bot may only write to its own dedicated working directory ($ownFolder)"
            }
        }
        return null
    }

    fun filterVisiblePeers(caller: Bot, candidates: List<Bot>): List<Bot> =
        candidates.filter { !it.isPrivate || it.id == caller.id }

    private fun extractTargetPath(call: ToolCall): String? {
        if (call.tool !in FILE_TOOLS) return null
        val keys = if (call.tool == HarnessTool.DOWNLOAD) listOf("destination") else listOf("path", "file_path", "target_path", "directory")
        for (key in keys) {
            val value = (call.args[key] as? JsonPrimitive)?.content?.trim()
            if (!value.isNullOrEmpty()) return value
        }
        return null
    }

    private fun normalizeToolPath(raw: String, workspace: String): String? {
        val clean = raw.replace('\\', '/').trimEnd('/')
        if (clean.isEmpty()) return null
        val base = if (workspace.startsWith('/')) workspace else "/workspace/$workspace"
        val absolute = if (clean.startsWith('/')) clean else "$base/$clean"
        val segments = absolute.split('/').filter { it.isNotEmpty() && it != "." }
        if (".." in segments) return null
        return segments.joinToString("/", prefix = "/")
    }

    private val FILE_TOOLS = setOf(HarnessTool.READ, HarnessTool.WRITE, HarnessTool.EDIT, HarnessTool.DOWNLOAD)
    private val WRITE_FILE_TOOLS = setOf(HarnessTool.WRITE, HarnessTool.EDIT, HarnessTool.DOWNLOAD)
}

/** 防止同伴 `message-bot` 互相无限唤醒风暴的硬上限守卫（滑动窗口 + 冷却）。 */
class BotPeerLoopGuard(
    private val windowMs: Long = 5 * 60_000L,
    private val maxMessagesPerPairInWindow: Int = 6,
) {
    private val history = ConcurrentHashMap<String, MutableList<Long>>()

    fun tryAcquire(fromBotId: String, toBotId: String, now: Long = System.currentTimeMillis()): String? {
        val pairKey = listOf(fromBotId, toBotId).sorted().joinToString("<->")
        val timestamps = history.computeIfAbsent(pairKey) { mutableListOf() }
        synchronized(timestamps) {
            timestamps.removeAll { now - it > windowMs }
            if (timestamps.size >= maxMessagesPerPairInWindow) {
                return "Loop guard: back-and-forth messages between peers within 5 minutes reached the limit ($maxMessagesPerPairInWindow); report interim conclusions to the user first"
            }
            timestamps += now
        }
        return null
    }
}
