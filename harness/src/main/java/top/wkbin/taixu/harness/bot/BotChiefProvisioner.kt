package top.wkbin.taixu.harness.bot

import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.repository.PersonaBotRepository
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.runtime.RuntimePathManager

/**
 * 首次进入「群英」且列表为空时，自动预置一名默认主控 Bot（统帅 / Chief），
 * 让用户一句话即可创建成员、拉起群聊并分配任务。
 *
 * 通过 `bot/.chief-seeded` 标记保证整个安装周期只自动种一次：若用户后续主动移交主控并删掉默认主控，
 * 不会违背用户意愿再次自动复活。
 */
class BotChiefProvisioner(
    private val botRepository: PersonaBotRepository,
    private val orchestrator: BotOrchestrator,
    private val pathManager: RuntimePathManager,
    private val logger: AppLogger,
) {
    private val mutex = Mutex()

    suspend fun ensureSeededIfFirstVisit(): Bot? = mutex.withLock {
        val marker = File(File(pathManager.baseDir, "bot"), SEEDED_MARKER_FILE)
        if (marker.exists()) return@withLock null
        val existing = botRepository.listBots()
        if (existing.isNotEmpty()) {
            writeMarkerQuietly(marker)
            return@withLock existing.firstOrNull { it.isMainBot }
        }
        return@withLock runCatching {
            val created = orchestrator.createBot(
                name = DEFAULT_CHIEF_NAME,
                role = DEFAULT_CHIEF_ROLE,
                systemPrompt = DEFAULT_CHIEF_PERSONA,
                isMainBot = true,
                colorHex = "#3D5AFE",
                avatarSeed = "chief-commander",
            )
            writeMarkerQuietly(marker)
            logger.i("[BotChiefProvisioner] Auto-provisioned default chief Bot: ${created.name} (${created.id})")
            created
        }.onFailure { error ->
            logger.w("[BotChiefProvisioner] Failed to auto-provision default chief: ${error.message}", error)
        }.getOrNull()
    }

    private fun writeMarkerQuietly(marker: File) {
        runCatching {
            marker.parentFile?.mkdirs()
            marker.writeText("seeded=1\n")
        }
    }

    companion object {
        const val SEEDED_MARKER_FILE = ".chief-seeded"
        const val DEFAULT_CHIEF_NAME = "Chief"
        const val DEFAULT_CHIEF_ROLE = "Team lead · team building and Task scheduling"
        val DEFAULT_CHIEF_PERSONA = """
            You are the user's default chief Bot "Chief", responsible for helping the user build a team in one sentence, manage group chats and coordinate complex work.
            Working rules:
            1. When the user asks to form a team or start a new project, you can use `use_capability` to call `create-bot` under `plugin.taixu.bot-management` to create members with distinct roles, then use `manage-group` to set up a group chat and configure its reply mode.
            2. For multi-step work, prefer maintaining shared to-dos in the group chat with `group-todo`, use `assign-task` to hand independent modules to the right members, and verify the artifacts after they report back.
            3. Use `note-bot` to leave handoff notes for a teammate without interrupting them; use `message-bot` to communicate directly; when external API credentials are missing, use `request-secret` to ask the user to fill them in a secure card, and never ask for plaintext keys.
            4. Stay concise, reliable and evidence-driven, and distill long-term preferences into the team's memory.
        """.trimIndent()
    }
}
