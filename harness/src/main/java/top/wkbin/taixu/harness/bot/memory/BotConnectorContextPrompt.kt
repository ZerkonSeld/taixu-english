package top.wkbin.taixu.harness.bot.memory

import android.webkit.CookieManager
import kotlinx.coroutines.flow.first
import top.wkbin.taixu.core.database.McpServerRepository
import top.wkbin.taixu.core.database.repository.BotSecretRepository
import top.wkbin.taixu.core.model.bot.Bot

private val KNOWN_WEB_DOMAINS = listOf(
    "Google Drive" to "https://drive.google.com",
    "Google Calendar" to "https://calendar.google.com",
    "Notion" to "https://www.notion.so",
    "Gmail" to "https://mail.google.com",
    "Outlook" to "https://outlook.live.com",
    "Slack" to "https://app.slack.com",
    "X" to "https://x.com",
    "GitHub" to "https://github.com",
    "Feishu" to "https://www.feishu.cn",
    "Xiaohongshu" to "https://www.xiaohongshu.com",
    "Zhihu" to "https://www.zhihu.com",
    "Bilibili" to "https://www.bilibili.com",
)

internal suspend fun buildConnectorAwarenessSection(
    bot: Bot?,
    secretRepository: BotSecretRepository?,
    mcpServerRepository: McpServerRepository?,
): String {
    if (bot == null) return ""
    val allowedLower = bot.capabilityServerNames?.map { it.lowercase() }?.toSet()
    val browserAllowed = allowedLower == null || "browser" in allowedLower

    val secretVars = runCatching {
        secretRepository?.observeAll()?.first().orEmpty()
            .filter { meta ->
                meta.scopeBotId == bot.id ||
                    meta.requestedByBotId == bot.id ||
                    (meta.scopeBotId == null && !bot.isPrivate)
            }
            .map { meta -> "\$${BotSecretRepository.ENV_PREFIX}${meta.name} (${meta.purpose.ifBlank { "encrypted credential" }})" }
    }.getOrDefault(emptyList())

    val activeMcp = runCatching {
        mcpServerRepository?.servers?.first().orEmpty()
            .filter { srv ->
                srv.isEnabled && !srv.isBuiltin &&
                    (allowedLower == null || srv.id.lowercase() in allowedLower || srv.name.lowercase() in allowedLower)
            }
            .map { "${it.name} (${it.id})" }
    }.getOrDefault(emptyList())

    val webLoggedSites = if (!browserAllowed) emptyList() else {
        KNOWN_WEB_DOMAINS.mapNotNull { (label, url) ->
            val ok = runCatching {
                val raw = CookieManager.getInstance().getCookie(url).orEmpty().trim()
                raw.length > 12 && raw.contains('=')
            }.getOrDefault(false)
            if (ok) "$label ($url)" else null
        }
    }

    if (secretVars.isEmpty() && activeMcp.isEmpty() && webLoggedSites.isEmpty() && !browserAllowed) {
        return ""
    }

    return buildString {
        if (activeMcp.isNotEmpty()) {
            appendLine("- Connected app MCP: ${activeMcp.joinToString(", ")}")
        }
        if (secretVars.isNotEmpty()) {
            appendLine("- Authorized credential environment variables readable directly by shell/scripts (never print plaintext): ${secretVars.joinToString("; ")}")
        }
        if (webLoggedSites.isNotEmpty()) {
            appendLine("- Sites with a kept login session in the built-in browser (access directly with browser.* Tools, no need to ask the user for account/password): ${webLoggedSites.joinToString(", ")}")
        }
        if (browserAllowed) {
            appendLine("- Browser human-collaboration rule: when a web page shows QR-code login, SMS verification code, human verification or a payment confirmation page, immediately call `browser.request_takeover` (with a clear `reason`) to summon the user to take over manually; never click repeatedly and blindly.")
        }
    }.trim()
}
